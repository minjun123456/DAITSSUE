package com.lcw.daissue

import androidx.core.view.ViewCompat
import android.content.Context
import android.content.res.ColorStateList
import android.os.LocaleList
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatDialog
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import org.json.JSONArray
import java.util.Locale

internal class SearchPanel(context: Context, title: String, queryHint: String, preferences: String) {
    private val ui = DaitssueSurface(context)
    private val prefs = context.getSharedPreferences(preferences, Context.MODE_PRIVATE)
    private val history = runCatching { JSONArray(prefs.getString("terms", "[]")) }.getOrElse { JSONArray() }
        .let { array -> (0 until array.length()).map(array::optString).filter(String::isNotBlank).take(8).toMutableList() }
    val hasRecentQueries get() = history.isNotEmpty()
    val dialog = AppCompatDialog(context)
    val page = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(14))
    }
    val query = EditText(context).apply {
        hint = queryHint
        setSingleLine(true)
        inputType = InputType.TYPE_CLASS_TEXT
        imeOptions = EditorInfo.IME_ACTION_SEARCH
        imeHintLocales = LocaleList(Locale.KOREAN, Locale.ENGLISH)
        textSize = 16f
        setTextColor(context.paletteColor(R.color.app_title))
        setHintTextColor(context.paletteColor(R.color.app_muted))
        background = null
        setPaddingRelative(ui.dp(14), 0, 0, 0)
        val search = context.getDrawable(R.drawable.feed_search)?.mutate()?.apply {
            setTint(context.paletteColor(R.color.app_accent_text))
            setBounds(0, 0, ui.dp(20), ui.dp(20))
        }
        setCompoundDrawablesRelative(search, null, null, null)
        compoundDrawablePadding = ui.dp(10)
    }
    private val suggestions = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val clear = ImageButton(context, null, android.R.attr.borderlessButtonStyle).apply {
        setImageResource(R.drawable.activity_close)
        imageTintList = ColorStateList.valueOf(context.paletteColor(R.color.app_accent_text))
        contentDescription = "검색어 지우기"
        visibility = View.INVISIBLE
        setOnClickListener { query.text.clear() }
    }

    init {
        page.addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(ImageButton(context, null, android.R.attr.borderlessButtonStyle).apply {
                setImageResource(R.drawable.daitssue_back)
                imageTintList = ColorStateList.valueOf(context.paletteColor(R.color.app_title))
                contentDescription = "뒤로"
                setOnClickListener { dialog.dismiss() }
            }, LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)))
            addView(ui.label(title, 21f, R.color.app_title, true).apply { ViewCompat.setAccessibilityHeading(this, true) },
                LinearLayout.LayoutParams(0, -2, 1f))
            addView(Button(context, null, android.R.attr.borderlessButtonStyle).apply {
                text = "닫기"
                setTextColor(context.paletteColor(R.color.app_accent_text))
                setOnClickListener { dialog.dismiss() }
            })
        })
        page.addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = ui.background(R.color.app_accent_soft, 28, border = true)
            addView(query, LinearLayout.LayoutParams(0, -1, 1f))
            addView(clear, LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)))
        }, LinearLayout.LayoutParams(-1, ui.dp(52)).apply {
            topMargin = ui.dp(8)
            bottomMargin = ui.dp(12)
        })
        page.addView(suggestions)
        query.doAfterTextChanged { refreshHistory() }
        query.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_SEARCH) return@setOnEditorActionListener false
            rememberQuery()
            context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(query.windowToken, 0)
            true
        }
        refreshHistory()
    }

    private fun saveHistory() = prefs.edit().putString("terms", JSONArray(history).toString()).apply()

    fun rememberQuery() {
        val term = query.text.toString().trim().take(120)
        if (term.isBlank()) return
        history.removeAll { it.equals(term, ignoreCase = true) }
        history.add(0, term)
        if (history.size > 8) history.removeAt(8)
        saveHistory()
    }

    private fun refreshHistory() {
        val empty = query.text.isNullOrBlank()
        clear.visibility = if (query.text.isNullOrEmpty()) View.INVISIBLE else View.VISIBLE
        suggestions.visibility = if (empty && history.isNotEmpty()) View.VISIBLE else View.GONE
        if (!empty) return
        val context = page.context
        suggestions.removeAllViews()
        if (history.isEmpty()) return
        suggestions.addView(ui.label("최근 검색어", 16f, R.color.app_title, true))
        suggestions.addView(ChipGroup(context).apply {
            chipSpacingHorizontal = ui.dp(6)
            for (term in history) addView(Chip(context).apply {
                text = term
                shapeAppearanceModel = shapeAppearanceModel.toBuilder().setAllCornerSizes(ui.dp(18).toFloat()).build()
                chipBackgroundColor = ColorStateList.valueOf(context.paletteColor(R.color.app_accent_soft))
                chipStrokeColor = ColorStateList.valueOf(context.getColor(R.color.app_border))
                chipStrokeWidth = ui.dp(1).toFloat()
                setTextColor(context.paletteColor(R.color.app_title))
                closeIconTint = ColorStateList.valueOf(context.paletteColor(R.color.app_muted))
                isCloseIconVisible = true
                closeIconContentDescription = "$term 삭제"
                setOnClickListener { query.setText(term); query.setSelection(query.length()) }
                setOnCloseIconClickListener { history.remove(term); saveHistory(); refreshHistory() }
            })
        })
    }

    @Suppress("DEPRECATION")
    fun show(owner: LifecycleOwner, onDismiss: () -> Unit = {}) {
        val observer = object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) { dialog.dismiss() }
        }
        owner.lifecycle.addObserver(observer)
        dialog.setOnDismissListener { owner.lifecycle.removeObserver(observer); onDismiss() }
        dialog.supportRequestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setRoundedPanelContent(page)
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        query.requestFocus()
        dialog.show()
        dialog.window?.setLayout(-1, -1)
    }
}
