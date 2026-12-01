package com.lcw.daissue

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.InsetDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder

internal fun daitssueDialog(context: Context): MaterialAlertDialogBuilder =
    MaterialAlertDialogBuilder(context)
        .setBackground(DaitssueSurface(context).background(R.color.app_surface, radius = 24, border = true))

internal fun Dialog.setRoundedPanelContent(content: View, color: Int = R.color.app_bg) {
    val ui = DaitssueSurface(content.context)
    val panel = FrameLayout(content.context).apply {
        background = ui.background(color, 24, border = true)
        clipToOutline = true
        addView(content, FrameLayout.LayoutParams(-1, -1))
    }
    val host = FrameLayout(content.context).apply {
        val gap = ui.dp(12)
        setPadding(gap, gap, gap, gap)
        addView(panel, FrameLayout.LayoutParams(-1, -1))
    }
    setContentView(host)
    window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
}

internal fun Dialog.roundPanelWindow(color: Int = R.color.app_surface) {
    val ui = DaitssueSurface(context)
    window?.setBackgroundDrawable(InsetDrawable(ui.background(color, 24, border = true), ui.dp(12)))
    window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
}
