package com.lcw.daissue.home

import android.content.Context
import android.content.res.ColorStateList
import com.google.android.material.chip.Chip
import com.lcw.daissue.R
import com.lcw.daissue.paletteColor

internal fun newsCategoryChip(context: Context, label: String, solidSelection: Boolean = true): Chip =
    Chip(context).apply {
        val density = resources.displayMetrics.density
        text = label
        isCheckable = true
        isCheckedIconVisible = false
        shapeAppearanceModel = shapeAppearanceModel.toBuilder().setAllCornerSizes(24 * density).build()
        chipStrokeWidth = density
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        val selected = context.paletteColor(if (solidSelection) R.color.brand_primary else R.color.app_accent_soft)
        chipBackgroundColor = ColorStateList(states, intArrayOf(selected, context.getColor(R.color.app_surface)))
        chipStrokeColor = ColorStateList(states, intArrayOf(
            context.paletteColor(if (solidSelection) R.color.brand_primary else R.color.app_accent_text),
            context.getColor(R.color.app_border)))
        setTextColor(ColorStateList(states, intArrayOf(
            context.paletteColor(if (solidSelection) R.color.brand_on_primary else R.color.app_accent_text),
            context.getColor(R.color.app_title))))
    }

