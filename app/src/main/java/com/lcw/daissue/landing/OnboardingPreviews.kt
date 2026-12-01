package com.lcw.daissue.landing

import androidx.core.view.ViewCompat
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import android.widget.ImageView
import com.lcw.daissue.DaitssueSurface
import com.lcw.daissue.R
import com.lcw.daissue.databinding.ItemIssueBinding
import com.lcw.daissue.home.newsCategoryChip
import com.lcw.daissue.paletteColor
import com.lcw.daissue.social.IssueCommentViews

internal class OnboardingPreviews(private val activity: AppCompatActivity) {
    private val ui = DaitssueSurface(activity)
    fun news() = panel {
        addView(logo(15f))
        addView(android.widget.HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            isFocusable = false
            addView(LinearLayout(activity).apply {
                for (name in listOf("전체", "정치", "경제", "사회", "IT·과학")) {
                    addView(newsCategoryChip(activity, name).apply {
                        textSize = 11f
                        minHeight = ui.dp(32)
                        setEnsureMinTouchTargetSize(false)
                        chipMinHeight = ui.dp(27).toFloat()
                        chipStartPadding = ui.dp(3).toFloat()
                        chipEndPadding = ui.dp(3).toFloat()
                        isChecked = name == "전체"
                        isClickable = false
                        isFocusable = false
                    }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = ui.dp(5) })
                }
            })
        }, spacing(7))
        addView(ui.label("분야별 TOP 10", 16f, R.color.app_title, true).apply {
            ViewCompat.setAccessibilityHeading(this, true)
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.feed_top_rank, 0, 0, 0)
            compoundDrawablePadding = ui.dp(4)
        }, spacing(7))
        addView(newsExampleRows(), spacing(4))
    }

    fun discussion() = panel {
        val views = IssueCommentViews(activity)
        addView(ui.label("이슈 댓글", 18f, R.color.app_title, true).apply { ViewCompat.setAccessibilityHeading(this, true) })
        addView(LinearLayout(activity).apply {
            for ((label, selected) in listOf("인기순" to false, "최신순" to true)) {
                val sort = views.sort(label)
                views.selectSort(sort, selected, interactive = false)
                sort.isClickable = false
                sort.isFocusable = false
                addView(sort, LinearLayout.LayoutParams(-2, ui.dp(40)).apply { marginEnd = ui.dp(6) })
            }
        }, spacing(5))
        addView(views.card().apply {
            addView(views.author("예시 독자"))
            addView(views.body("기사마다 강조하는 내용이 달라서 비교해 봤어요.").apply { textSize = 14f })
        }, spacing(6))
        addView(ui.label("답글 1개", 12f, R.color.app_accent_text, true).apply {
            setPadding(ui.dp(10), ui.dp(5), 0, 0)
        }, spacing(3))
        addView(views.card(isReply = true).apply {
            addView(views.author("예시 답글"))
            addView(views.body("저도 원문을 함께 보니 이해하기 쉬웠어요.").apply { textSize = 14f })
        }, spacing(5).apply { marginStart = ui.dp(16) })
    }

    fun logo(size: Float) = ui.label("DAITSSUE", size, R.color.app_accent_text, true).apply {
        letterSpacing = .06f
        setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.feed_brand, 0, 0, 0)
        compoundDrawablePadding = ui.dp(6)
    }

    private fun newsExampleRows() = column().also { host ->
        val examples = listOf(
            "정치" to "이번 주 주요 정책 살펴보기",
            "경제" to "생활 물가의 흐름 알아보기",
            "IT·과학" to "우주 탐사의 다음 단계"
        )
        examples.forEachIndexed { index, (category, headline) ->
            val row = ItemIssueBinding.inflate(activity.layoutInflater, host, false)
            row.root.setPadding(0, 0, 0, 0)
            (row.root.layoutParams as ViewGroup.MarginLayoutParams).setMargins(0, 0, 0, 0)
            (row.root.getChildAt(0) as View).apply {
                minimumHeight = ui.dp(49)
                setPadding(0, ui.dp(5), 0, ui.dp(5))
            }
            (row.btnLike.parent as View).visibility = View.GONE
            row.tvRank.text = (index + 1).toString()
            row.tvRank.textSize = 14f
            row.tvRank.background = ui.background(R.color.app_accent_soft, 8)
            row.tvMovement.visibility = View.GONE
            row.tvTitle.text = headline
            row.tvTitle.textSize = 13f
            row.tvTitle.maxLines = 2
            row.tvCategory.textSize = 11f
            row.tvCategory.text = category
            row.photo.layoutParams = row.photo.layoutParams.apply {
                width = ui.dp(56)
                height = ui.dp(42)
            }
            row.photo.apply {
                visibility = View.VISIBLE
                background = ui.background(R.color.app_accent_soft, 10)
                clipToOutline = true
                setImageResource(R.drawable.onboarding_sample_picture)
                setColorFilter(activity.paletteColor(R.color.app_accent_text))
                scaleType = ImageView.ScaleType.CENTER_INSIDE
            }
            row.photo.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            row.rowDivider.visibility = if (index == examples.lastIndex) View.GONE else View.VISIBLE
            host.addView(row.root)
        }
    }

    private fun panel(content: LinearLayout.() -> Unit) = column().apply {
        background = ui.background(R.color.app_accent_soft, 25)
        setPadding(ui.dp(10), ui.dp(9), ui.dp(10), ui.dp(10))
        addView(ui.label("미리보기", 12f, R.color.app_accent_text, true).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = ui.dp(8) })
        addView(column().apply {
            background = ui.background(R.color.app_surface, 19, border = true)
            setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(8))
            content()
        })
    }

    private fun column() = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private fun spacing(top: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(top) }
}

