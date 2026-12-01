package com.lcw.daissue.home

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.lcw.daissue.R
import com.lcw.daissue.daitssueDialog
import com.lcw.daissue.paletteColor

internal class NewsHomeFooter(
    private val context: Context,
    maximum: () -> Int,
    onMaximum: (Int) -> Unit,
    onMore: () -> Unit
) {
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()

    val view = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        setPadding(dp(16), dp(10), dp(16), dp(12))
    }
    private fun footerIcon(drawable: Int, label: String) =
        ImageButton(context, null, android.R.attr.borderlessButtonStyle).apply {
            setImageResource(drawable)
            contentDescription = label
            imageTintList = ColorStateList.valueOf(context.paletteColor(R.color.app_accent_text))
        }
    val more = footerIcon(R.drawable.feed_down, "뉴스 더보기")
    init {
        val count = footerIcon(R.drawable.feed_display_options, "뉴스 표시 개수 설정").apply {
            setOnClickListener {
                val limits = intArrayOf(10, 20, 30, 50)
                daitssueDialog(context).setTitle("최대 표시 개수")
                    .setSingleChoiceItems(limits.map { "${it}개" }.toTypedArray(), limits.indexOf(maximum())) { dialog, which ->
                        dialog.dismiss()
                        onMaximum(limits[which])
                    }.setNegativeButton("취소", null).show()
            }
        }
        more.setOnClickListener { onMore() }
        view.addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER
            addView(count, LinearLayout.LayoutParams(dp(48), dp(48)))
            addView(more, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(4) })
        }, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL })
        view.addView(TextView(context).apply {
            text = "DAITSSUE"
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(context.paletteColor(R.color.app_accent_text))
            textSize = 16f
            gravity = Gravity.CENTER
            val mark = ContextCompat.getDrawable(context, R.drawable.feed_brand)?.mutate()?.apply {
                setBounds(0, 0, dp(25), dp(25))
            }
            setCompoundDrawablesRelative(mark, null, null, null)
            compoundDrawablePadding = dp(7)
        }, LinearLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(7)
        })
    }
}
