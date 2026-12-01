package com.lcw.daissue.notifications

import com.lcw.daissue.relativeTime

import android.app.Dialog
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.lcw.daissue.DaitssueSurface
import com.lcw.daissue.R
import com.lcw.daissue.setRoundedPanelContent
import com.lcw.daissue.paletteColor
import com.lcw.daissue.home.NewsPhoto

internal class NewsAlertDialog(
    private val context: Context,
    private val uid: String?,
    private val open: (NewsAlert) -> Unit
) : Dialog(context) {
    private val ui = DaitssueSurface(context)
    private fun dp(value: Int) = ui.dp(value)
    private val list = RecyclerView(context).apply {
        layoutManager = LinearLayoutManager(context)
        setPadding(dp(16), dp(8), dp(16), dp(12))
        clipToPadding = false
    }
    private val empty = ui.label("", 15f, R.color.app_muted).apply {
        gravity = Gravity.CENTER
        setPadding(dp(24), dp(16), dp(24), dp(16))
    }
    private var alerts = emptyList<NewsAlert>()
    private val rows = object : RecyclerView.Adapter<AlertRow>() {
        override fun getItemCount() = alerts.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = AlertRow()
        override fun onBindViewHolder(holder: AlertRow, position: Int) = holder.bind(alerts[position])
        override fun onViewRecycled(holder: AlertRow) = NewsPhoto.clearThumbnail(holder.photo)
    }

    init {
        requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(18), dp(5), dp(9), dp(5))
                setBackgroundColor(context.getColor(R.color.app_surface))
                addView(ImageButton(context, null, android.R.attr.borderlessButtonStyle).apply {
                    setImageResource(R.drawable.daitssue_back)
                    setColorFilter(context.paletteColor(R.color.app_title))
                    contentDescription = "알림 닫기"
                    setOnClickListener { dismiss() }
                }, LinearLayout.LayoutParams(dp(48), dp(48)))
                addView(ui.label("알림", 21f, R.color.app_title, true).apply { ViewCompat.setAccessibilityHeading(this, true) },
                    LinearLayout.LayoutParams(0, -2, 1f))
            })
            addView(FrameLayout(context).apply {
                addView(list, FrameLayout.LayoutParams(-1, -1))
                addView(empty, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
            }, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        ViewCompat.setOnApplyWindowInsetsListener(body) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        setRoundedPanelContent(body)
        list.adapter = rows
        refresh()
    }

    override fun onStart() {
        super.onStart()
        window?.setLayout(-1, -1)
    }

    fun refresh() {
        val latest = uid?.let { NewsAlertInbox.list(context, it) }.orEmpty()
        if (alerts != latest) {
            alerts = latest
            rows.notifyDataSetChanged()
        }
        list.visibility = if (alerts.isEmpty()) View.GONE else View.VISIBLE
        empty.visibility = if (alerts.isEmpty()) View.VISIBLE else View.GONE
        empty.text = if (uid == null) "로그인하고 MY · 설정에서 중요 이슈 알림을 켜면\n받은 알림을 여기서 확인할 수 있어요."
        else "아직 받은 알림이 없어요.\n중요 이슈 알림은 MY · 설정에서 관리할 수 있어요."
    }

    private inner class AlertRow : RecyclerView.ViewHolder(LinearLayout(context)) {
        private val root = itemView as LinearLayout
        val photo = ImageView(context)
        private val title = ui.label("", 16f, R.color.app_title, true)
        private val message = ui.label("", 14f, R.color.app_text)
        private val time = ui.label("", 12f, R.color.app_muted)

        init {
            root.layoutParams = RecyclerView.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
            root.gravity = Gravity.CENTER_VERTICAL
            root.setPadding(dp(12), dp(11), dp(12), dp(11))
            root.addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(title)
                addView(message, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
                addView(time, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(7) })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            root.addView(photo, LinearLayout.LayoutParams(dp(67), dp(52)).apply { marginStart = dp(10) })
        }

        fun bind(alert: NewsAlert) {
            root.background = ui.background(if (alert.read) R.color.app_surface else R.color.app_accent_soft, 16,
                border = true, clickable = true)
            title.text = alert.title
            message.text = alert.body
            message.visibility = if (alert.body.isEmpty()) View.GONE else View.VISIBLE
            val state = if (alert.read) "읽음" else "읽지 않음"
            time.text = "$state  ·  ${relativeTime(alert.receivedAt)}"
            root.setOnClickListener {
                val user = uid ?: return@setOnClickListener
                if (user != com.lcw.daissue.social.SocialStore.uid()) { dismiss(); return@setOnClickListener }
                NewsAlertInbox.markRead(context, user, alert.id)
                NewsNotifications.clearDisplayed(context, user, alert.id)
                if (alert.issueId != null) {
                    dismiss()
                    open(alert)
                } else refresh()
            }
            NewsPhoto.showArticlePhoto(photo, listOfNotNull(alert.imageUrl))
            photo.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    }
}

