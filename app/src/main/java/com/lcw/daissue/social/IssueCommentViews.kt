package com.lcw.daissue.social

import android.content.Context
import android.content.res.ColorStateList
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.AppCompatImageButton
import androidx.appcompat.widget.ListPopupWindow
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.widget.BaseAdapter
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.color.MaterialColors
import com.google.firebase.firestore.DocumentSnapshot
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.lcw.daissue.DaitssueSurface
import com.lcw.daissue.R
import com.lcw.daissue.paletteColor

internal class IssueCommentViews(private val context: Context) {
    private val ui = DaitssueSurface(context)
    private val errorColor get() = MaterialColors.getColor(
        context, com.google.android.material.R.attr.colorError, context.paletteColor(R.color.app_title)
    )

    fun sort(label: String) = Button(context, null, android.R.attr.borderlessButtonStyle).apply {
        text = label
        minWidth = 0
        minimumWidth = 0
        isAllCaps = false
        setTextColor(context.paletteColor(R.color.app_accent_text))
    }

    fun selectSort(button: Button, selected: Boolean, interactive: Boolean = true) {
        button.isSelected = selected
        button.background = ui.background(
            if (selected) R.color.app_accent_soft else R.color.app_surface, 14, clickable = interactive
        )
    }

    fun icon(resource: Int, label: String) =
        AppCompatImageButton(context, null, android.R.attr.borderlessButtonStyle).apply {
            setImageResource(resource)
            imageTintList = ColorStateList.valueOf(context.paletteColor(R.color.app_accent_text))
            contentDescription = label
            scaleType = ImageView.ScaleType.CENTER
        }

    fun avatar(photo: Bitmap? = null) = ImageView(context).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(context.paletteColor(R.color.app_accent_soft))
        }
        clipToOutline = true
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        bindAvatar(this, photo)
    }

    fun bindAvatar(avatar: ImageView, photo: Bitmap?) {
        val inset = if (photo == null) ui.dp(5) else 0
        avatar.setPadding(inset, inset, inset, inset)
        if (photo == null) {
            avatar.scaleType = ImageView.ScaleType.FIT_CENTER
            avatar.setImageResource(R.drawable.nav_profile)
            avatar.imageTintList = ColorStateList.valueOf(context.paletteColor(R.color.app_accent_text))
        } else {
            avatar.imageTintList = null
            avatar.scaleType = ImageView.ScaleType.CENTER_CROP
            avatar.setImageBitmap(photo)
        }
    }

    fun sortMenu(anchor: View, popular: Boolean, onSelected: (Boolean) -> Unit) =
        options(anchor, listOf("인기순", "최신순"), selected = if (popular) 0 else 1) {
            onSelected(it == 0)
        }

    fun options(anchor: View, labels: List<String>, selected: Int = -1, destructiveIndex: Int = -1, onSelected: (Int) -> Unit) {
        ListPopupWindow(context).apply {
            setAnchorView(anchor)
            setDropDownGravity(Gravity.END)
            setContentWidth(ui.dp(156))
            setVerticalOffset(ui.dp(4))
            setBackgroundDrawable(ui.background(R.color.app_surface, 16, border = true))
            isModal = true
            setAdapter(object : BaseAdapter() {
                override fun getCount() = labels.size
                override fun getItem(position: Int) = labels[position]
                override fun getItemId(position: Int) = position.toLong()
                override fun getView(position: Int, recycled: View?, parent: ViewGroup): View =
                    LinearLayout(context).apply {
                        gravity = Gravity.CENTER_VERTICAL
                        minimumHeight = ui.dp(48)
                        setPadding(ui.dp(14), 0, ui.dp(14), 0)
                        val chosen = position == selected
                        val destructive = position == destructiveIndex
                        if (chosen) background = ui.background(R.color.app_accent_soft, 14)
                        val color = when {
                            chosen -> R.color.app_accent_text
                            else -> R.color.app_title
                        }
                        addView(ui.label(getItem(position), 14f, color, chosen).apply {
                            if (destructive) setTextColor(errorColor)
                        }, LinearLayout.LayoutParams(0, -2, 1f))
                        if (chosen) addView(ui.label("✓", 15f, color, true))
                    }
            })
            setOnItemClickListener { _, _, position, _ ->
                dismiss()
                onSelected(position)
            }
            show()
        }
    }

    private fun dialog() = MaterialAlertDialogBuilder(context)
        .setBackground(ui.background(R.color.app_surface, 24))

    fun ownerMenu(anchor: View, doc: DocumentSnapshot, user: String) {
        options(anchor, listOf("댓글 수정", "댓글 삭제"), destructiveIndex = 1) {
            if (it == 0) edit(doc, user)
            else {
                val confirm = dialog().setTitle("댓글을 삭제할까요?")
                    .setMessage("이 댓글에 달린 답글은 보존돼요.")
                    .setNegativeButton("취소", null)
                    .setPositiveButton("삭제") { _, _ ->
                        if (SocialStore.uid() == user) SocialStore.deleteComment(doc).addOnFailureListener {
                            Toast.makeText(context, "댓글 삭제에 실패했어요.", Toast.LENGTH_SHORT).show()
                        }
                    }.show()
                styleButtons(confirm, destructive = true)
            }
        }
    }

    private fun styleButtons(dialog: AlertDialog, destructive: Boolean = false) {
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
            .setTextColor(context.paletteColor(R.color.app_accent_text))
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).apply {
            setTextColor(if (destructive) errorColor else context.paletteColor(R.color.app_accent_text))
            background = ui.background(R.color.app_accent_soft, 22, clickable = true)
            minimumHeight = ui.dp(48)
        }
    }

    private fun edit(doc: DocumentSnapshot, user: String) {
        val original = doc.getString("body").orEmpty()
        val input = EditText(context).apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
            maxLines = 6
            gravity = Gravity.TOP
            textSize = 16f
            setTextColor(context.paletteColor(R.color.app_title))
            background = ui.background(R.color.app_bg, 16, border = true)
            setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12))
            filters = arrayOf(android.text.InputFilter.LengthFilter(500))
            setText(original)
            setSelection(length())
        }
        val holder = FrameLayout(context).apply {
            setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0)
            addView(input)
        }
        val dialog = dialog().setTitle("댓글 수정")
            .setView(holder).setNegativeButton("취소", null).setPositiveButton("저장", null).create()
        dialog.show()
        styleButtons(dialog)
        val confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        confirm.setOnClickListener {
            val body = input.text.toString().trim()
            when {
                body.isEmpty() -> input.error = "댓글 내용을 입력해 주세요."
                body == original -> dialog.dismiss()
                SocialStore.uid() != user -> input.error = "로그인 계정이 변경됐어요."
                else -> {
                    confirm.isEnabled = false
                    input.isEnabled = false
                    SocialStore.editComment(doc, body).addOnCompleteListener {
                        if (!dialog.isShowing) return@addOnCompleteListener
                        if (it.isSuccessful) dialog.dismiss()
                        else {
                            input.isEnabled = true
                            confirm.isEnabled = true
                            input.error = "댓글을 저장하지 못했어요. 다시 시도해 주세요."
                        }
                    }
                }
            }
        }
    }

    fun card(isReply: Boolean = false, highlighted: Boolean = false) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(ui.dp(14), ui.dp(6), ui.dp(14), ui.dp(4))
        background = ui.background(
            if (highlighted) R.color.app_accent_soft else R.color.app_surface,
            radius = if (isReply) 14 else 18,
            border = true
        )
    }

    fun author(label: String) = ui.label(label, 13f, R.color.app_muted, true)

    fun body(text: String) = ui.label(text, 16f, R.color.app_title).apply {
        setPadding(0, ui.dp(5), 0, ui.dp(3))
        setLineSpacing(ui.dp(5).toFloat(), 1f)
    }
}

