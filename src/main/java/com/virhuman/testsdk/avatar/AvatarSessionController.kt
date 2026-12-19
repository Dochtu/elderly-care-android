package com.virhuman.testsdk.avatar

import android.app.Activity
import android.media.AudioFormat
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import com.iflytek.avalibrary.AvatarPlatform
import com.iflytek.avalibrary.AvatarPlayController
import com.iflytek.avalibrary.IAvatarListener
import com.iflytek.avalibrary.constant.AvatarError
import com.iflytek.avalibrary.params.AudioParams
import com.iflytek.avalibrary.params.AvatarParams
import com.iflytek.avalibrary.params.TextParams
import com.iflytek.avalibrary.videoplayer.rt.interfaces.IStreamPlayer
import com.iflytek.ys.core.recorder.AudioRecorder
import com.virhuman.testsdk.config.AvatarConfig
import com.virhuman.testsdk.utils.AvatarUtils
import com.virhuman.testsdk.utils.PermissionUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.charset.StandardCharsets

/**
 * 虚拟人实时音视频会话控制器：
 * - 统一收口讯飞 Avatar SDK / XRTC 生命周期与线程切换；
 * - 配置 16 kHz 单声道 16-bit PCM 采集，并将 audioSessionId 注入流播放器协同硬件 AEC；
 * - 基于 AvatarSessionState (sealed interface) 驱动状态流转；
 * - 内置 60s 首帧 Watchdog、ASR/NLP 主线程回显与特定错误码（700003/700004/11203/10170）有限重试。
 */
class AvatarSessionController @JvmOverloads constructor(
    private val listener: Listener,
    private val mainHandler: Handler = Handler(Looper.getMainLooper())
) {

    interface Listener {
        fun onStateChanged(state: AvatarSessionState)
        fun onStatusMessage(message: String)
        fun onToastMessage(message: String)
        fun onFirstFrameRendered()
    }

    private val _state = MutableStateFlow<AvatarSessionState>(AvatarSessionState.Idle)
    val state: StateFlow<AvatarSessionState> = _state.asStateFlow()

    private var player: IStreamPlayer? = null
    private var recorder: AudioRecorder? = null
    private var avatarListener: IAvatarListener? = null
    private var sdkInitialized: Boolean = false
    private var retryCount: Int = 0
    private var pendingRecordOnReady: Boolean = false
    private var activeAnchorId: String = DEFAULT_ANCHOR_ID
    private var activeVcn: String = DEFAULT_VCN

    private var firstFrameWatchdog: Runnable? = null
    private var nlpSlowHintRunnable: Runnable? = null

    fun getCurrentState(): AvatarSessionState = _state.value

    /**
     * 启动或唤醒虚拟人会话（幂等：连接中或已就绪时不会重复发起）。
     */
    fun startSession(
        activity: Activity,
        renderContainer: ViewGroup,
        anchorId: String?,
        vcn: String?
    ) {
        val current = _state.value
        if (current.isSessionReady || current.isConnectingOrInitializing) {
            return
        }
        if (retryCount >= AvatarRetryPolicy.MAX_RETRY_COUNT && current is AvatarSessionState.Error) {
            val msg = "虚拟人启动已达最大重试次数(${AvatarRetryPolicy.MAX_RETRY_COUNT})，请检查网络和讯飞控制台配置"
            transitionTo(AvatarSessionState.Error(current.errorCode, msg, recoverable = false))
            listener.onToastMessage(msg)
            return
        }
        if (!PermissionUtils.hasRequiredPermissions(activity)) {
            transitionTo(AvatarSessionState.Unconfigured("请授予麦克风/存储等权限后再开始交互"))
            PermissionUtils.requestRequiredPermissions(activity)
            return
        }

        val appId = AvatarConfig.DEFAULT_APP_ID
        val apiKey = AvatarConfig.DEFAULT_API_KEY
        val apiSecret = AvatarConfig.DEFAULT_API_SECRET
        if (appId.isNullOrBlank() || apiKey.isNullOrBlank() || apiSecret.isNullOrBlank()) {
            val msg = "请先在 local.properties 配置 avatar.appId / avatar.apiKey / avatar.apiSecret"
            transitionTo(AvatarSessionState.Unconfigured(msg))
            listener.onToastMessage("请先配置 SDK 参数")
            return
        }

        activeAnchorId = anchorId?.takeIf { it.isNotBlank() } ?: DEFAULT_ANCHOR_ID
        activeVcn = vcn?.takeIf { it.isNotBlank() } ?: DEFAULT_VCN

        if (sdkInitialized && AvatarUtils.isSDKInitialized() && AvatarUtils.getControllerSafely() != null) {
            createPlayerAndConnect(activity, renderContainer)
            return
        }

        transitionTo(AvatarSessionState.InitializingSdk)
        val started = AvatarUtils.initializeSDK(activity, appId, apiKey, apiSecret) { code, desc ->
            mainHandler.post {
                if (activity.isFinishing || activity.isDestroyed) return@post
                if (AvatarError.SUCCESS.errorCode == code) {
                    val controller = AvatarUtils.getControllerSafely()
                    if (controller == null) {
                        transitionTo(
                            AvatarSessionState.Error(code, "SDK初始化成功，但控制器不可用")
                        )
                        return@post
                    }
                    sdkInitialized = true
                    createPlayerAndConnect(activity, renderContainer)
                } else {
                    sdkInitialized = false
                    transitionTo(
                        AvatarSessionState.Error(code, "SDK初始化失败: $desc (code: $code)")
                    )
                }
            }
        }

        if (!started) {
            transitionTo(AvatarSessionState.Error(null, "SDK初始化启动失败，请检查配置参数"))
        }
    }

    /**
     * 切换形象/发音人后重启会话。
     */
    fun restartSession(
        activity: Activity,
        renderContainer: ViewGroup,
        anchorId: String?,
        vcn: String?
    ) {
        stopInternal(resetRetryBudget = true)
        transitionTo(AvatarSessionState.ConnectingStream(attempt = 1, statusText = "正在切换虚拟人..."))
        mainHandler.postDelayed({
            if (!activity.isFinishing && !activity.isDestroyed) {
                transitionTo(AvatarSessionState.Idle)
                startSession(activity, renderContainer, anchorId, vcn)
            }
        }, 300L)
    }

    /**
     * 发送文本交互指令（自动启用 NLP 并在异常时降级至纯 TTS 驱动模式）。
     */
    fun sendText(
        activity: Activity,
        renderContainer: ViewGroup,
        rawText: String,
        vcn: String?
    ): Boolean {
        val text = rawText.trim()
        if (text.isEmpty()) {
            listener.onToastMessage("请输入要发送的文字")
            return false
        }
        val current = _state.value
        if (!current.isSessionReady) {
            if (retryCount >= AvatarRetryPolicy.MAX_RETRY_COUNT) {
                val msg = "虚拟人启动已达最大重试次数，请检查网络和服务器配置"
                listener.onToastMessage(msg)
                listener.onStatusMessage(msg)
                return false
            }
            listener.onToastMessage("虚拟人尚未就绪，正在唤醒...")
            if (!current.isConnectingOrInitializing) {
                startSession(activity, renderContainer, activeAnchorId, vcn ?: activeVcn)
            }
            return false
        }

        val controller = AvatarUtils.getControllerSafely()
        if (controller == null) {
            sdkInitialized = false
            transitionTo(AvatarSessionState.Error("600001", "控制器未初始化 (错误码600001)"))
            listener.onToastMessage("控制器未初始化 (错误码600001)")
            return false
        }

        val resolvedVcn = vcn?.takeIf { it.isNotBlank() } ?: activeVcn
        return try {
            val textParams = AvatarUtils.buildTextParams(text, true, resolvedVcn, true)
                ?: TextParams().apply { setNlp(false) }
            controller.writeText(text, textParams)
            listener.onStatusMessage("已发送：$text")
            scheduleNlpSlowHint()
            true
        } catch (e: Exception) {
            Log.e(TAG, "NLP 发送文字失败，尝试纯驱动模式降级", e)
            runCatching {
                controller.writeText(text)
                listener.onStatusMessage("已发送(驱动模式)：$text")
                true
            }.getOrElse {
                listener.onToastMessage("发送失败: ${e.message}")
                false
            }
        }
    }

    /**
     * 确保 16 kHz 单声道 16-bit PCM 录音器已创建并与播放器共享 audioSessionId（协同硬件 AEC）。
     */
    fun ensureRecorderConfigured(activity: Activity): Boolean {
        if (!PermissionUtils.hasRequiredPermissions(activity)) {
            pendingRecordOnReady = true
            PermissionUtils.requestRequiredPermissions(activity)
            listener.onToastMessage("请先授予麦克风权限")
            return false
        }
        if (recorder != null) return true
        if (!sdkInitialized) return false

        return try {
            val audioRecorder = AudioRecorder(
                MediaRecorder.AudioSource.MIC,
                AvatarConfig.SAMPLE_RATE,       // 16000 Hz (16 kHz)
                AudioFormat.ENCODING_PCM_16BIT, // 16-bit PCM
                AudioFormat.CHANNEL_IN_MONO     // 单声道采集
            )
            recorder = audioRecorder

            // 将采集端 audioSessionId 注入流播放器，协同底层硬件回声消除（AEC）
            player?.let { streamPlayer ->
                runCatching {
                    val playerParams = streamPlayer.playerParams
                    if (playerParams != null) {
                        playerParams.audioSessionId = audioRecorder.audioSessionId
                        streamPlayer.playerParams = playerParams
                    }
                }
            }

            val audioParams = AudioParams().apply {
                runCatching { setNlp(true) }
                runCatching {
                    val asr = AvatarParams.ASR()
                    asr.setFullDuplex(0)
                    setASR(asr)
                }
            }

            AvatarPlatform.getController()?.setAudioRecorder(audioRecorder, audioParams)
            true
        } catch (t: Throwable) {
            Log.e(TAG, "创建 16kHz PCM 录音器失败", t)
            false
        }
    }

    fun startRecording(activity: Activity): Boolean {
        val current = _state.value
        if (!current.isSessionReady || current is AvatarSessionState.Recording) {
            return false
        }
        if (!ensureRecorderConfigured(activity)) {
            return false
        }
        return try {
            val controller = AvatarUtils.getControllerSafely() ?: return false
            val sdkRecorder = controller.recorder ?: return false
            runCatching { controller.interrupt() }
            val started = sdkRecorder.startRecord()
            if (started) {
                transitionTo(AvatarSessionState.Recording)
            } else {
                listener.onToastMessage("录音开启失败：请检查权限或麦克风")
            }
            started
        } catch (e: Exception) {
            Log.e(TAG, "开启语音采集失败", e)
            false
        }
    }

    fun stopRecording() {
        if (_state.value !is AvatarSessionState.Recording) return
        try {
            AvatarUtils.getControllerSafely()?.recorder?.stopRecord()
        } catch (e: Exception) {
            Log.e(TAG, "停止语音采集失败", e)
        } finally {
            transitionTo(AvatarSessionState.Ready("录音已停止，等待识别结果..."))
        }
    }

    /**
     * 页面不可见时取消定时回调。
     */
    fun onPause() {
        cancelNlpSlowHint()
    }

    /**
     * Fragment 视图销毁时彻底释放音视频资源、Watchdog 与重连定时器。
     */
    fun release() {
        stopInternal(resetRetryBudget = false)
        mainHandler.removeCallbacksAndMessages(null)
        transitionTo(AvatarSessionState.Idle)
    }

    private fun createPlayerAndConnect(activity: Activity, renderContainer: ViewGroup) {
        transitionTo(
            AvatarSessionState.ConnectingStream(
                attempt = retryCount + 1,
                statusText = "正在创建播放器..."
            )
        )
        if (!renderContainer.isAttachedToWindow) {
            mainHandler.postDelayed({
                if (!activity.isFinishing && !activity.isDestroyed) {
                    createPlayerAndConnect(activity, renderContainer)
                }
            }, 300L)
            return
        }

        val playerListener = object : IAvatarListener {
            override fun onResult(dataType: String?, data: ByteArray?, extra: String?) = Unit

            override fun onEvent(eventType: String?, extra: String?) {
                mainHandler.post {
                    if ("first_frame" == eventType) {
                        cancelFirstFrameWatchdog()
                        retryCount = 0
                        transitionTo(AvatarSessionState.Ready("虚拟人已就绪"))
                        listener.onFirstFrameRendered()
                    }
                }
            }

            override fun onError(errorCode: String?, errorDesc: String?, extra: String?) {
                mainHandler.post {
                    handleSdkOrPlayerError(activity, renderContainer, errorCode, errorDesc)
                }
            }
        }

        try {
            renderContainer.requestLayout()
            val streamPlayer = AvatarUtils.createStreamPlayer(activity, renderContainer, playerListener)
            if (streamPlayer == null) {
                transitionTo(AvatarSessionState.Error(null, "播放器创建失败"))
                return
            }
            player = streamPlayer
            startFirstFrameWatchdog()
            renderContainer.post {
                if (!activity.isFinishing && !activity.isDestroyed) {
                    bindControllerAndStart(activity, renderContainer)
                }
            }
        } catch (e: Exception) {
            transitionTo(AvatarSessionState.Error(null, "播放器创建异常: ${e.message}"))
        }
    }

    private fun bindControllerAndStart(activity: Activity, renderContainer: ViewGroup) {
        val controller: AvatarPlayController = AvatarUtils.getControllerSafely() ?: run {
            sdkInitialized = false
            transitionTo(AvatarSessionState.Error(null, "获取控制器失败"))
            return
        }
        val currentPlayer = player ?: run {
            transitionTo(AvatarSessionState.Error(null, "播放器未创建"))
            return
        }

        try {
            val params = AvatarUtils.buildDefaultParams(activeAnchorId, activeVcn)
            runCatching {
                val avatarCfg = params?.avatar
                val vw = if (renderContainer.width > 0) renderContainer.width else renderContainer.measuredWidth
                val vh = if (renderContainer.height > 0) renderContainer.height else renderContainer.measuredHeight
                if (avatarCfg != null && vw > 0 && vh > 0) {
                    avatarCfg.width = vw
                    avatarCfg.height = vh
                }
            }
            if (params == null) {
                transitionTo(AvatarSessionState.Error(null, "参数构建失败"))
                return
            }

            controller.setGlobalParams(params)
            try {
                controller.setStreamPlayer(currentPlayer)
            } catch (t: Throwable) {
                cancelFirstFrameWatchdog()
                transitionTo(AvatarSessionState.Error(null, "虚拟人核心引擎挂载失败(请检查so库配置或混淆)"))
                return
            }

            avatarListener?.let { previous ->
                runCatching { controller.removeAvatarListener(previous) }
            }
            val sdkListener = object : IAvatarListener {
                override fun onResult(dataType: String?, data: ByteArray?, extra: String?) {
                    if (data == null || data.isEmpty()) return
                    val text = String(data, StandardCharsets.UTF_8)
                    mainHandler.post {
                        when (dataType) {
                            "asr" -> listener.onStatusMessage("你说：$text")
                            "nlp" -> {
                                cancelNlpSlowHint()
                                listener.onStatusMessage("虚拟人回复：$text")
                            }
                        }
                    }
                }

                override fun onEvent(eventType: String?, extra: String?) {
                    mainHandler.post {
                        when (eventType) {
                            "frame_start" -> {
                                cancelNlpSlowHint()
                                transitionTo(AvatarSessionState.Speaking("虚拟人正在回复..."))
                            }
                            "frame_end" -> {
                                transitionTo(AvatarSessionState.Ready("可以继续和我聊天啦～"))
                            }
                        }
                    }
                }

                override fun onError(errorCode: String?, errorDesc: String?, extra: String?) {
                    mainHandler.post {
                        if ("10170" == errorCode) {
                            Log.e(TAG, "会话失效(10170), SID=$extra")
                        }
                        handleSdkOrPlayerError(activity, renderContainer, errorCode, errorDesc)
                    }
                }
            }
            avatarListener = sdkListener
            controller.addAvatarListener(sdkListener)

            controller.start()
            if (PermissionUtils.hasRequiredPermissions(activity)) {
                ensureRecorderConfigured(activity)
                pendingRecordOnReady = false
            }
            transitionTo(
                AvatarSessionState.ConnectingStream(
                    attempt = retryCount + 1,
                    statusText = "正在拉取虚拟人首帧画面..."
                )
            )
        } catch (e: Exception) {
            cancelFirstFrameWatchdog()
            transitionTo(AvatarSessionState.Error(null, "启动失败: ${e.message}"))
        }
    }

    private fun handleSdkOrPlayerError(
        activity: Activity,
        renderContainer: ViewGroup,
        errorCode: String?,
        errorDesc: String?
    ) {
        val nextState = AvatarRetryPolicy.resolveErrorTransition(retryCount, errorCode, errorDesc)
        if (nextState is AvatarSessionState.Retrying) {
            retryCount = nextState.attempt
            stopInternal(resetRetryBudget = false)
            transitionTo(nextState)
            if (AvatarRetryPolicy.isPlayerRetryable(errorCode)) {
                listener.onToastMessage("播放器异常，正在自动重试...")
            }
            val delayMs = AvatarRetryPolicy.computeBackoffMs(nextState.attempt)
            mainHandler.postDelayed({
                if (!activity.isFinishing && !activity.isDestroyed && _state.value is AvatarSessionState.Retrying) {
                    transitionTo(AvatarSessionState.Idle)
                    startSession(activity, renderContainer, activeAnchorId, activeVcn)
                }
            }, delayMs)
        } else {
            stopInternal(resetRetryBudget = false)
            transitionTo(nextState)
        }
    }

    private fun startFirstFrameWatchdog() {
        cancelFirstFrameWatchdog()
        val runnable = Runnable {
            val current = _state.value
            if (current.isConnectingOrInitializing) {
                val timeoutMsg = "加载超时：60s 内未收到首帧（请检查网络后重试）"
                listener.onStatusMessage(timeoutMsg)
                listener.onToastMessage("虚拟人加载超时，请检查网络后重试")
            }
        }
        firstFrameWatchdog = runnable
        mainHandler.postDelayed(runnable, AvatarRetryPolicy.FIRST_FRAME_TIMEOUT_MS)
    }

    private fun cancelFirstFrameWatchdog() {
        firstFrameWatchdog?.let { mainHandler.removeCallbacks(it) }
        firstFrameWatchdog = null
    }

    private fun scheduleNlpSlowHint() {
        cancelNlpSlowHint()
        val runnable = Runnable {
            if (_state.value.isSessionReady && _state.value !is AvatarSessionState.Speaking) {
                listener.onStatusMessage("回复有点慢，请耐心等待...")
            }
        }
        nlpSlowHintRunnable = runnable
        mainHandler.postDelayed(runnable, AvatarRetryPolicy.NLP_SLOW_HINT_TIMEOUT_MS)
    }

    private fun cancelNlpSlowHint() {
        nlpSlowHintRunnable?.let { mainHandler.removeCallbacks(it) }
        nlpSlowHintRunnable = null
    }

    private fun stopInternal(resetRetryBudget: Boolean) {
        cancelFirstFrameWatchdog()
        cancelNlpSlowHint()
        if (resetRetryBudget) {
            retryCount = 0
        }

        recorder?.let { rec ->
            if (_state.value is AvatarSessionState.Recording) {
                runCatching { rec.stopRecord() }
            }
        }
        recorder = null

        avatarListener?.let { registered ->
            runCatching { AvatarUtils.getControllerSafely()?.removeAvatarListener(registered) }
        }
        avatarListener = null

        runCatching { AvatarUtils.safeStopController() }

        player?.let { p ->
            runCatching { p.stopPlay(false) }
        }
        player = null
    }

    private fun transitionTo(newState: AvatarSessionState) {
        _state.value = newState
        listener.onStateChanged(newState)
        listener.onStatusMessage(newState.statusText)
    }

    companion object {
        private const val TAG = "AvatarSessionCtrl"
        private const val DEFAULT_ANCHOR_ID = "110026013"
        private const val DEFAULT_VCN = "x4_mingge"
    }
}
