package com.lcw.daissue

import android.content.Context
import android.content.DialogInterface
import android.content.res.ColorStateList
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder

internal object ActivityClearAction {
    fun button(context: Context) = MaterialButton(context).apply {
        val ui = DaitssueSurface(context)
        val states = arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf())
        val foreground = ColorStateList(states, intArrayOf(
            context.getColor(R.color.app_muted), context.paletteColor(R.color.app_accent_text)
        ))
        text = "전체 삭제"
        isAllCaps = false
        textSize = 13f
        minHeight = ui.dp(48)
        cornerRadius = ui.dp(22)
        setPaddingRelative(ui.dp(11), 0, ui.dp(11), 0)
        insetTop = ui.dp(5)
        insetBottom = ui.dp(5)
        setIconResource(R.drawable.activity_trash)
        iconSize = ui.dp(16)
        iconPadding = ui.dp(5)
        iconTint = foreground
        setTextColor(foreground)
        backgroundTintList = ColorStateList(states, intArrayOf(
            context.getColor(R.color.app_bg), context.paletteColor(R.color.app_accent_soft)
        ))
        rippleColor = ColorStateList.valueOf(context.paletteColor(R.color.brand_tint))
    }

    fun confirm(context: Context, message: String, onDelete: () -> Unit) {
        val ui = DaitssueSurface(context)
        val dialog = MaterialAlertDialogBuilder(context)
            .setBackground(ui.background(R.color.app_surface, radius = 26))
            .setTitle("전체 삭제")
            .setMessage(message)
            .setNegativeButton("취소", null)
            .setPositiveButton("삭제") { _, _ -> onDelete() }
            .show()
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).apply {
            minimumHeight = ui.dp(48)
            setPadding(ui.dp(18), 0, ui.dp(18), 0)
            backgroundTintList = null
            background = ui.background(R.color.brand_primary, radius = 24, clickable = true)
            setTextColor(context.paletteColor(R.color.brand_on_primary))
        }
    }
}
