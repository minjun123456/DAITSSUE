package com.lcw.daissue

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.widget.TextView

internal class DaitssueSurface(private val context: Context) {
    fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()

    fun background(color: Int, radius: Int = 18, border: Boolean = false, clickable: Boolean = false): android.graphics.drawable.Drawable {
        val shape = GradientDrawable().apply {
            setColor(context.paletteColor(color))
            cornerRadius = dp(radius).toFloat()
            if (border) setStroke(dp(1), context.getColor(R.color.app_border))
        }
        return if (clickable) RippleDrawable(ColorStateList.valueOf(context.paletteColor(R.color.app_accent_soft)), shape, null) else shape
    }

    fun label(value: String, size: Float, color: Int, medium: Boolean = false) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(context.paletteColor(color))
        if (medium) typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
    }
}
