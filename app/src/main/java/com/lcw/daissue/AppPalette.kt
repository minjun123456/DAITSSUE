package com.lcw.daissue

import android.content.Context
import androidx.annotation.ColorRes
import com.google.android.material.color.MaterialColors

internal fun Context.paletteColor(@ColorRes resource: Int): Int {
    val attribute = when (resource) {
        R.color.brand_primary -> R.attr.daitssuePrimary
        R.color.brand_deep -> R.attr.daitssueSecondary
        R.color.brand_on_primary -> R.attr.daitssueOnPrimary
        R.color.brand_tint -> R.attr.daitssueTint
        R.color.app_accent_soft -> R.attr.daitssueAccentSoft
        R.color.app_accent_text -> R.attr.daitssueAccentText
        R.color.navy_gradient_start -> R.attr.daitssueGradientStart
        R.color.navy_gradient_mid -> R.attr.daitssueGradientMid
        R.color.navy_gradient_end -> R.attr.daitssueGradientEnd
        else -> return getColor(resource)
    }
    return MaterialColors.getColor(this, attribute, getColor(resource))
}

