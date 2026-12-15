package com.virhuman.testsdk.community.ui

import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.bumptech.glide.Glide
import com.virhuman.testsdk.R

/**
 * 社区模块弹窗与大图预览辅助组件（解耦 Fragment 视图代码，并在视图销毁时支持统一回收）。
 */
object CommunityDialogs {

    fun showCommentInputDialog(
        context: Context,
        onSubmit: (String) -> Unit
    ): AlertDialog {
        val density = context.resources.displayMetrics.density
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                (24 * density).toInt(),
                (16 * density).toInt(),
                (24 * density).toInt(),
                0
            )
        }
        val editText = EditText(context).apply {
            hint = "输入评论内容..."
            maxLines = 4
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minHeight = (80 * density).toInt()
        }
        container.addView(editText)

        val dialog = AlertDialog.Builder(context)
            .setTitle("发表评论")
            .setView(container)
            .setPositiveButton("发送", null)
            .setNegativeButton("取消", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
                val text = editText.text?.toString()?.trim().orEmpty()
                onSubmit(text)
                if (text.isNotEmpty()) {
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
        return dialog
    }

    fun showDeleteConfirmDialog(
        context: Context,
        title: String,
        message: String,
        onConfirm: () -> Unit
    ): AlertDialog {
        return AlertDialog.Builder(context)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("删除") { _, _ -> onConfirm() }
            .setNegativeButton("取消", null)
            .show()
    }

    fun showImageViewerDialog(
        context: Context,
        urls: List<String>,
        startIndex: Int
    ): Dialog {
        val safeStart = startIndex.coerceIn(0, (urls.size - 1).coerceAtLeast(0))
        val density = context.resources.displayMetrics.density
        val dialog = Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF000000.toInt())
            gravity = Gravity.CENTER
        }
        val imageFrame = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val viewPager = ViewPager2(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            adapter = FullscreenImageAdapter(urls)
        }
        imageFrame.addView(viewPager)

        val closeBtn = ImageButton(context).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setBackgroundColor(0x80000000.toInt())
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            layoutParams = FrameLayout.LayoutParams(
                (48 * density).toInt(),
                (48 * density).toInt()
            ).apply {
                gravity = Gravity.TOP or Gravity.END
                topMargin = (40 * density).toInt()
                marginEnd = (16 * density).toInt()
            }
            setOnClickListener { dialog.dismiss() }
        }
        imageFrame.addView(closeBtn)

        val indicator = TextView(context).apply {
            text = "${safeStart + 1} / ${urls.size}"
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, (8 * density).toInt(), 0, (16 * density).toInt())
        }

        root.addView(imageFrame)
        if (urls.size > 1) {
            root.addView(indicator)
        }
        dialog.setContentView(root)

        viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                indicator.text = "${position + 1} / ${urls.size}"
            }
        })
        viewPager.setCurrentItem(safeStart, false)
        dialog.show()
        return dialog
    }

    private class FullscreenImageAdapter(
        private val urls: List<String>
    ) : RecyclerView.Adapter<FullscreenImageAdapter.Holder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val iv = ImageView(parent.context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            return Holder(iv)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            Glide.with(holder.imageView.context)
                .load(urls[position])
                .placeholder(R.drawable.laoren1)
                .error(R.drawable.laoren1)
                .fitCenter()
                .into(holder.imageView)
        }

        override fun getItemCount(): Int = urls.size

        class Holder(val imageView: ImageView) : RecyclerView.ViewHolder(imageView)
    }
}
