package com.lcw.daissue.community

import android.content.Context
import android.text.TextUtils
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import com.lcw.daissue.DaitssueSurface
import com.lcw.daissue.R
import com.lcw.daissue.paletteColor

internal class CommunityPostAdapter(
    context: Context,
    private val actions: CommunityPostActions,
    private val openPost: (CommunityPost) -> Unit
) : ArrayAdapter<CommunityPost>(context, android.R.layout.simple_list_item_1) {
    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val row = convertView as? PostRow ?: PostRow(parent.context, actions, openPost)
        row.bind(requireNotNull(getItem(position)))
        return row
    }
}

private class PostRow(
    context: Context,
    private val postActions: CommunityPostActions,
    private val showPost: (CommunityPost) -> Unit
) : FrameLayout(context) {
    private val ui = DaitssueSurface(context)
    private fun dp(value: Int) = ui.dp(value)
    private fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    private val icon = ImageView(context)
    private val source = ui.label("", 11f, R.color.app_accent_text, true).apply {
        background = ui.background(R.color.app_accent_soft, 12)
        setPaddingRelative(dp(8), dp(3), dp(8), dp(3))
    }
    private val title = ui.label("", 15f, R.color.app_title, true).apply {
        maxLines = 3
        ellipsize = TextUtils.TruncateAt.END
        setLineSpacing(dp(2).toFloat(), 1f)
    }
    private val actions = com.lcw.daissue.databinding.CommunityPostActionsBinding.inflate(
        LayoutInflater.from(context), this, false
    )
    private val headline = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(56)
        addView(icon, LinearLayout.LayoutParams(dp(29), dp(29)))
        addView(column().apply {
            addView(source, LinearLayout.LayoutParams(-2, -2))
            addView(title, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(3) })
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(10) })
        addView(ImageView(context).apply {
            setImageResource(R.drawable.settings_next)
            setColorFilter(context.paletteColor(R.color.app_accent_text))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginStart = dp(6) })
    }
    init {
        setPadding(0, 0, 0, dp(7))
        addView(column().apply {
            setPaddingRelative(dp(12), dp(8), dp(10), 0)
            background = ui.background(R.color.app_surface, 16, border = true)
            addView(headline, LinearLayout.LayoutParams(-1, -2))
            addView(actions.root, LinearLayout.LayoutParams(-1, -2))
        }, FrameLayout.LayoutParams(-1, -2))
    }

    fun bind(post: CommunityPost) {
        icon.setImageResource(when (post.source.id) {
            "dc" -> R.drawable.source_dc
            "theqoo" -> R.drawable.source_theqoo
            "dogdrip" -> R.drawable.source_dogdrip
            "ruliweb" -> R.drawable.source_ruliweb
            "pann" -> R.drawable.source_pann
            "fmkorea" -> R.drawable.source_fmkorea
            else -> 0
        })
        icon.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        source.text = post.source.label
        title.text = post.title
        headline.setOnClickListener { showPost(post) }
        postActions.bind(actions, post)
    }
}
