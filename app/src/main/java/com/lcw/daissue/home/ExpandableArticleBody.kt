package com.lcw.daissue.home

import android.view.View
import com.lcw.daissue.databinding.FragmentDetailBinding

internal fun bindExpandableBody(binding: FragmentDetailBinding, isActive: () -> Boolean) {
    val bodyText = binding.tvDetailBody
    val more = binding.tvMore
    val fullText = bodyText.text.toString()
    val previewLength = 1400
    bodyText.maxLines = Int.MAX_VALUE
    bodyText.ellipsize = null
    if (fullText.length <= previewLength) {
        more.visibility = View.GONE
        more.setOnClickListener(null)
        return
    }
    val paragraph = fullText.lastIndexOf('\n', previewLength)
    val boundary = if (paragraph >= previewLength / 2) paragraph else
        fullText.lastIndexOf(' ', previewLength).takeIf { it >= previewLength / 2 } ?: previewLength
    val preview = fullText.take(boundary).trimEnd() + "…"
    var expanded = false
    bodyText.text = preview
    more.visibility = View.VISIBLE
    more.text = "본문 더보기  ⌄"
    more.setOnClickListener {
        expanded = !expanded
        bodyText.text = if (expanded) fullText else preview
        more.text = if (expanded) "본문 접기  ⌃" else "본문 더보기  ⌄"
        if (!expanded) bodyText.post {
            if (!isActive()) return@post
            val scroll = binding.detailScroll
            val bounds = android.graphics.Rect(0, 0, more.width, more.height)
            scroll.offsetDescendantRectToMyCoords(more, bounds)
            if (bounds.top < scroll.scrollY) scroll.smoothScrollTo(0, bounds.top - scroll.height / 2)
        }
    }
}
