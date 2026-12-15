package com.virhuman.testsdk.avatar

/**
 * 虚拟人实时音视频会话显式状态机：
 * 使用 Kotlin sealed interface 替代原 HomeFragment 中分散的 8 个 volatile boolean 标志位，
 * 消除 SDK 异步回调、首帧超时、错误重试与录音启停之间的状态竞态。
 */
sealed interface AvatarSessionState {

    val statusText: String

    val isSessionReady: Boolean
        get() = this is Ready || this is Recording || this is Speaking

    val isConnectingOrInitializing: Boolean
        get() = this is InitializingSdk || this is ConnectingStream || this is Retrying

    val isRecordingActive: Boolean
        get() = this is Recording

    /** 初始空闲态 */
    data object Idle : AvatarSessionState {
        override val statusText: String = "准备就绪，等待唤醒虚拟人"
    }

    /** 缺少讯飞 SDK 凭据或必要权限 */
    data class Unconfigured(
        override val statusText: String
    ) : AvatarSessionState

    /** 正在初始化 AvatarPlatform SDK */
    data object InitializingSdk : AvatarSessionState {
        override val statusText: String = "正在初始化虚拟人引擎..."
    }

    /** 正在建立 XRTC 流连接并等待首帧渲染 */
    data class ConnectingStream(
        val attempt: Int = 1,
        override val statusText: String = "正在唤醒虚拟人..."
    ) : AvatarSessionState

    /** 首帧到达或引擎已连接就绪，可进行语音/文字交互 */
    data class Ready(
        override val statusText: String = "虚拟人已就绪"
    ) : AvatarSessionState

    /** 16 kHz 单声道 16-bit PCM 采集中 */
    data object Recording : AvatarSessionState {
        override val statusText: String = "正在录音，请说话..."
    }

    /** 虚拟人正在播报 TTS / NLP 回复帧 */
    data class Speaking(
        override val statusText: String = "虚拟人正在回复..."
    ) : AvatarSessionState

    /** 命中可恢复错误码（700003 / 700004 / 11203 / 10170），退避重连中 */
    data class Retrying(
        val errorCode: String,
        val attempt: Int,
        val maxRetries: Int,
        override val statusText: String = "连接波动($errorCode)，正在第 $attempt/$maxRetries 次重试..."
    ) : AvatarSessionState

    /** 不可恢复错误或超出最大重试上限 */
    data class Error(
        val errorCode: String?,
        override val statusText: String,
        val recoverable: Boolean = false
    ) : AvatarSessionState
}

/**
 * 虚拟人错误码重试与超时策略（纯函数，便于独立单元测试验证）。
 */
object AvatarRetryPolicy {
    const val MAX_RETRY_COUNT = 3
    const val FIRST_FRAME_TIMEOUT_MS = 60_000L
    const val NLP_SLOW_HINT_TIMEOUT_MS = 8_000L

    private val PLAYER_RETRYABLE_CODES = setOf("700003", "700004")
    private val SESSION_RETRYABLE_CODES = setOf("11203", "10170")

    @JvmStatic
    fun isPlayerRetryable(errorCode: String?): Boolean =
        errorCode != null && PLAYER_RETRYABLE_CODES.contains(errorCode)

    @JvmStatic
    fun isSessionRetryable(errorCode: String?): Boolean =
        errorCode != null && SESSION_RETRYABLE_CODES.contains(errorCode)

    @JvmStatic
    fun isRetryable(errorCode: String?): Boolean =
        isPlayerRetryable(errorCode) || isSessionRetryable(errorCode)

    @JvmStatic
    fun computeBackoffMs(nextAttempt: Int): Long =
        nextAttempt.coerceIn(1, MAX_RETRY_COUNT) * 1_000L

    @JvmStatic
    fun resolveErrorTransition(
        currentRetryCount: Int,
        errorCode: String?,
        errorDesc: String?
    ): AvatarSessionState {
        val safeDesc = errorDesc?.takeIf { it.isNotBlank() } ?: "未知异常"
        if (isRetryable(errorCode) && currentRetryCount < MAX_RETRY_COUNT) {
            val nextAttempt = currentRetryCount + 1
            return AvatarSessionState.Retrying(
                errorCode = errorCode!!,
                attempt = nextAttempt,
                maxRetries = MAX_RETRY_COUNT
            )
        }
        val terminalMsg = when {
            errorCode == "11203" -> "认证失败(11203)：已达最大重试次数，请检查凭据"
            errorCode == "10170" -> "会话失效(10170)：已达最大重试次数"
            isPlayerRetryable(errorCode) -> "虚拟人连接超时，请检查网络后重新进入页面"
            else -> "虚拟人异常(${errorCode ?: "ERR"}): $safeDesc"
        }
        return AvatarSessionState.Error(
            errorCode = errorCode,
            statusText = terminalMsg,
            recoverable = false
        )
    }
}
