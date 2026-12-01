package com.lcw.daissue.home

import android.view.View
import android.widget.LinearLayout
import com.lcw.daissue.databinding.HomeFeedHeaderBinding

internal const val MY_ISSUES_TAB = "MY 이슈"

internal fun updateNewsHomeCategories(
    header: HomeFeedHeaderBinding,
    catalog: List<NewsCategoryNode>,
    configuredPaths: Set<String>,
    myNews: Boolean,
    activeTopic: String,
    onSelect: (String) -> Unit
) {
    val context = header.root.context
    val margin = (7 * context.resources.displayMetrics.density).toInt()
    if (header.quickTopics.childCount == 0) {
        for (path in listOf(MY_ISSUES_TAB, "") + catalog.map { it.path }) {
            val chip = newsCategoryChip(context, path.ifEmpty { "전체" }).apply {
                tag = path
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = margin }
                setOnClickListener { onSelect(path) }
            }
            header.quickTopics.addView(chip)
        }
    }

    val configuredMajors = configuredPaths.map { it.substringBefore('/') }.toSet()
    val majorCount = catalog.count { it.path in configuredMajors }
    header.myActions.visibility = if (myNews) View.VISIBLE else View.GONE

    for (index in 0 until header.quickTopics.childCount) {
        val chip = header.quickTopics.getChildAt(index) as com.google.android.material.chip.Chip
        val path = chip.tag.toString()
        chip.text = if (path == MY_ISSUES_TAB) "MY 이슈 $majorCount" else path.ifEmpty { "전체" }
        chip.isChecked = path == (if (myNews) MY_ISSUES_TAB else activeTopic)
    }
}
