package com.lcw.daissue

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.lifecycle.LifecycleOwner
import com.lcw.daissue.home.NewsPhoto
import org.json.JSONArray
import org.json.JSONObject

object ReadingHistory {
    private fun prefs(c: Context) = c.getSharedPreferences("reading", Context.MODE_PRIVATE)
    fun clearHistory(c: Context, uid: String) {
        prefs(c).edit().remove("recent_" + uid).apply()
    }
    private fun historyKey() = "recent_" + (MyApplication.auth.currentUser?.uid ?: "guest")
    private fun recent(c: Context, key: String = historyKey()): List<JSONObject> {
        val items = runCatching { JSONArray(prefs(c).getString(key, "[]")) }.getOrElse { JSONArray() }
        return (0 until items.length()).mapNotNull(items::optJSONObject)
    }

    fun remember(c: Context, title: String, source: String, target: String, issue: Boolean = false,
        photo: String = "") {
        val entry = JSONObject().put("title", title).put("source", source).put("target", target)
            .put("issue", issue).put("readAt", System.currentTimeMillis()).put("photo", photo)
        val items = listOf(entry) + recent(c).filter {
            it.optString("target") != target || it.optBoolean("issue") != issue
        }.take(99)
        prefs(c).edit().putString(historyKey(), JSONArray(items).toString()).apply()
    }
    fun history(c: Context, owner: LifecycleOwner, onNews: () -> Unit, onIssue: (String) -> Unit) {
        val ui = DaitssueSurface(c)
        val key = historyKey()
        val clear = ActivityClearAction.button(c)
        val sheet = ActivityListSheet(c, "최근 읽은 글", clear)
        val dialog = sheet.dialog
        val count = ui.label("", 14f, R.color.app_muted).apply {
            setPadding(ui.dp(22), ui.dp(14), ui.dp(22), ui.dp(4))
        }
        val rows = ListView(c).apply {
            divider = null
            selector = ColorDrawable(Color.TRANSPARENT)
            clipToPadding = false
            setPadding(ui.dp(20), 0, ui.dp(20), ui.dp(12))
        }
        val empty = ScrollView(c).apply {
            isFillViewport = true
            addView(LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(ui.dp(24), ui.dp(12), ui.dp(24), ui.dp(12))
                addView(sheet.emptyArt(R.drawable.feed_history), LinearLayout.LayoutParams(ui.dp(150), ui.dp(128)))
                addView(ui.label("최근 읽은 글이 없어요.", 22f, R.color.app_title, true).apply {
                    gravity = Gravity.CENTER
                }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = ui.dp(16) })
                addView(ui.label("뉴스를 읽으면 여기에 기록돼요.", 15f, R.color.app_muted).apply {
                    gravity = Gravity.CENTER
                }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = ui.dp(6) })
                addView(sheet.action("뉴스 보러 가기") {
                    dialog.dismiss()
                    onNews()
                }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = ui.dp(16) })
            })
        }
        sheet.body.addView(count)
        sheet.body.addView(FrameLayout(c).apply {
            addView(rows, FrameLayout.LayoutParams(-1, -1))
            addView(empty, FrameLayout.LayoutParams(-1, -1))
        }, LinearLayout.LayoutParams(-1, 0, 1f))
        fun render() {
            val items = recent(c, key).sortedByDescending { it.optLong("readAt") }
            clear.isEnabled = items.isNotEmpty()
            count.text = "총 ${items.size}개"
            count.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
            rows.visibility = count.visibility
            empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
            val zone = java.time.ZoneId.systemDefault()
            val today = java.time.LocalDate.now(zone)
            val entries = mutableListOf<Pair<String, JSONObject?>>()
            var last = ""
            items.forEach { entry ->
                val time = entry.optLong("readAt")
                val date = java.time.Instant.ofEpochMilli(time).atZone(zone).toLocalDate()
                val group = when {
                    time <= 0 -> "이전 기록"
                    date == today -> "오늘"
                    date == today.minusDays(1) -> "어제"
                    else -> "이전"
                }
                if (last != group) entries.add(group to null)
                entries.add(group to entry)
                last = group
            }
            rows.adapter = object : BaseAdapter() {
                override fun getCount() = entries.size
                override fun getItem(position: Int) = entries[position]
                override fun getItemId(position: Int) = position.toLong()
                override fun isEnabled(position: Int) = entries[position].second != null
                override fun areAllItemsEnabled() = false
                override fun getViewTypeCount() = 2
                override fun getItemViewType(position: Int) = if (isEnabled(position)) 1 else 0
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val (group, item) = entries[position]
                    if (item == null) {
                        return ((convertView as? TextView) ?: ui.label("", 15f, R.color.app_title, true)).apply {
                            text = group
                            ViewCompat.setAccessibilityHeading(this, true)
                            setPadding(ui.dp(2), ui.dp(12), 0, ui.dp(8))
                        }
                    }
                    return ((convertView as? HistoryCard) ?: HistoryCard(c, ui)).apply { bind(item) }
                }
            }
            rows.setOnItemClickListener { _, _, index, _ ->
                val item = entries[index].second ?: return@setOnItemClickListener
                val target = item.optString("target")
                dialog.dismiss()
                if (item.optBoolean("issue")) onIssue(target)
                else if (ArticleLinks.open(c, target)) remember(c, item.optString("title"), item.optString("source"), target)
            }
        }
        clear.setOnClickListener {
            val size = recent(c, key).size
            if (size == 0 || historyKey() != key) return@setOnClickListener
            ActivityClearAction.confirm(c, "읽은 기록 ${size}개를 모두 지울까요?") {
                if (dialog.isShowing && historyKey() == key) {
                    prefs(c).edit().remove(key).apply()
                    render()
                }
            }
        }
        render()
        sheet.show(owner) { rows.adapter = null }
    }

    private class HistoryCard(context: Context, ui: DaitssueSurface) : FrameLayout(context) {
        private val photo = ImageView(context)
        private val category = ui.label("", 11f, R.color.app_accent_text, true).apply {
            background = ui.background(R.color.app_accent_soft, 10)
            setPadding(ui.dp(7), ui.dp(2), ui.dp(7), ui.dp(2))
        }
        private val title = ui.label("", 17f, R.color.app_title, true).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        private val time = ui.label("", 13f, R.color.app_muted)

        init {
            setPadding(0, 0, 0, ui.dp(10))
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                isDuplicateParentStateEnabled = true
                background = ui.background(R.color.app_surface, 22, border = true, clickable = true)
                setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12))
                addView(photo, LinearLayout.LayoutParams(ui.dp(76), ui.dp(76)).apply { marginEnd = ui.dp(12) })
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(category, LinearLayout.LayoutParams(-2, -2))
                    addView(title, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(3) })
                    addView(time, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(4) })
                }, LinearLayout.LayoutParams(0, -2, 1f))
            }, LayoutParams(-1, -2))
        }

        fun bind(item: JSONObject) {
            category.text = item.optString("source").takeUnless { '.' in it }.orEmpty()
            category.visibility = if (category.text.isBlank()) View.GONE else View.VISIBLE
            title.text = item.optString("title")
            time.text = relativeTime(item.optLong("readAt"))
            NewsPhoto.showArticlePhoto(photo, listOfNotNull(item.optString("photo").takeIf { it.startsWith("https://") }))
        }
    }
}
