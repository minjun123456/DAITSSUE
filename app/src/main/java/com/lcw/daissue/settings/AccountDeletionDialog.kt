package com.lcw.daissue.settings

import android.content.Context
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import com.google.firebase.auth.EmailAuthProvider
import com.lcw.daissue.MyApplication.Companion.auth
import com.lcw.daissue.MyApplication.Companion.db
import com.lcw.daissue.R
import com.lcw.daissue.ReadingHistory
import com.lcw.daissue.daitssueDialog

internal class AccountDeletionDialog(
    private val onBusyChanged: (Boolean) -> Unit,
    private val onDeleted: () -> Unit
) {
    private var deletionInProgress = false

    fun show(ctx: Context) {
        if (deletionInProgress) return
        val user = auth.currentUser ?: return
        fun toast(message: String) = Toast.makeText(ctx.applicationContext, message, Toast.LENGTH_SHORT).show()
        val ui = com.lcw.daissue.DaitssueSurface(ctx)
        val password = EditText(ctx).apply {
            hint = "현재 비밀번호"
            background = ui.background(R.color.app_bg, 18, border = true)
            setPaddingRelative(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10))
            minHeight = ui.dp(48)
            textSize = 16f
            setHintTextColor(ctx.getColor(R.color.app_muted))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val wrap = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val pad = ui.dp(20)
            setPadding(pad, pad / 2, pad, 0)
            addView(password)
        }

        daitssueDialog(ctx)
            .setTitle("회원 탈퇴")
            .setMessage("프로필, 관심 분야, 스크랩, 좋아요, 기기의 읽은 기록과 알림이 삭제됩니다. 작성한 댓글과 답글은 본문을 지우고 답글 연결에 필요한 자리만 남깁니다. 현재 비밀번호를 입력해 주세요.")
            .setView(wrap)
            .setNegativeButton("취소", null)
            .setPositiveButton("탈퇴") { _, _ ->
                val email = user.email
                val pw = password.text.toString()
                if (email.isNullOrBlank() || pw.isBlank()) {
                    toast("비밀번호를 입력해 주세요.")
                    return@setPositiveButton
                }
                val credential = EmailAuthProvider.getCredential(email, pw)
                val app = ctx.applicationContext
                deletionInProgress = true
                onBusyChanged(true)
                fun finishAttempt() {
                    deletionInProgress = false
                    onBusyChanged(false)
                }
                user.reauthenticate(credential).addOnCompleteListener { reauth ->
                    if (!reauth.isSuccessful) {
                        finishAttempt()
                        toast("비밀번호 또는 인터넷 연결을 확인해 주세요.")
                        return@addOnCompleteListener
                    }
                    AccountRemoval(db).clearFirestore(user.uid).onSuccessTask { user.delete() }
                        .addOnCompleteListener removal@{ result ->
                            finishAttempt()
                            if (!result.isSuccessful) {
                                toast("탈퇴를 끝내지 못했어요. 처리된 항목이 있을 수 있으니 다시 시도해 주세요.")
                                return@removal
                            }
                            auth.signOut()
                            ReadingHistory.clearHistory(app, user.uid)
                            OnboardingInterests.clear(app, user.uid)
                            NewsPreferences.clearUser(app, user.uid)
                            com.lcw.daissue.notifications.NewsAlertInbox.list(app, user.uid).forEach {
                                com.lcw.daissue.notifications.NewsNotifications.clearDisplayed(app, user.uid, it.id)
                            }
                            com.lcw.daissue.notifications.NewsAlertInbox.preferences(app).edit().remove(user.uid).apply()
                            app.getSharedPreferences("onboarding_draft_" + user.uid, Context.MODE_PRIVATE)
                                .edit().clear().apply()
                            app.getSharedPreferences("login", Context.MODE_PRIVATE).edit().putBoolean("autoLogin", false).apply()
                            toast("회원 탈퇴가 완료됐어요.")
                            onDeleted()
                        }
                }
            }.show()
    }
}
