package com.lcw.daissue.settings

import com.lcw.daissue.ReadingHistory

import com.lcw.daissue.daitssueDialog
import androidx.navigation.fragment.findNavController
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.fragment.app.Fragment
import com.lcw.daissue.MyApplication.Companion.auth
import com.lcw.daissue.MyApplication.Companion.db
import com.lcw.daissue.R
import com.lcw.daissue.databinding.DialogConfirmBinding
import com.lcw.daissue.databinding.FragmentSettingsBinding
import com.lcw.daissue.login.MainActivity
import com.lcw.daissue.login.User

class SettingsFragment : Fragment() {

    private var settingNotify = false
    private val permission = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) changeNotify(true) else { toast("알림 권한이 필요합니다."); updateNotifyUi() }
    }
    private var _binding: FragmentSettingsBinding? = null
    private val accountDeletion = AccountDeletionDialog(
        onBusyChanged = { busy -> _binding?.btnDeleteAccount?.isEnabled = !busy },
        onDeleted = {
            if (_binding != null) {
                openLogin()
                activity?.finish()
            }
        }
    )
    private var resetInProgress = false
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnAuthAction.setOnClickListener {
            if (auth.currentUser?.isEmailVerified != true) {
                openLogin()
            } else {
                showLogoutDialog()
            }
        }
        binding.btnChangeName.setOnClickListener {
            if (childFragmentManager.findFragmentByTag(EditProfileDialog.TAG) == null) {
                EditProfileDialog().show(childFragmentManager, EditProfileDialog.TAG)
            }
        }
        childFragmentManager.setFragmentResultListener(EditProfileDialog.SAVED, viewLifecycleOwner) { _, _ ->
            com.lcw.daissue.social.SocialStore.uid()?.let(::loadProfile)
        }
        binding.rowPassword.setOnClickListener { sendPasswordReset() }
        binding.btnDeleteAccount.setOnClickListener { accountDeletion.show(requireContext()) }
        binding.rowInquiry.setOnClickListener { openInquiryMail() }

        val prefs = requireContext().getSharedPreferences("login", Context.MODE_PRIVATE)
        binding.switchAutoLogin.isChecked = prefs.getBoolean("autoLogin", false)
        binding.switchAutoLogin.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("autoLogin", checked).apply()
        }

        val currentTheme = prefs.getInt("theme", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        binding.toggleTheme.check(
            when (currentTheme) {
                AppCompatDelegate.MODE_NIGHT_NO -> R.id.btnThemeLight
                AppCompatDelegate.MODE_NIGHT_YES -> R.id.btnThemeDark
                else -> R.id.btnThemeLight
            }
        )
        binding.toggleTheme.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val mode = when (checkedId) {
                R.id.btnThemeLight -> AppCompatDelegate.MODE_NIGHT_NO
                R.id.btnThemeDark -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
            if (mode == prefs.getInt("theme", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)) {
                return@addOnButtonCheckedListener
            }
            prefs.edit().putInt("theme", mode).apply()
            AppCompatDelegate.setDefaultNightMode(mode)
        }

        fun activityButton(title: String, icon: Int, onClick: () -> Unit) =
            com.google.android.material.button.MaterialButton(
                requireContext(), null, com.google.android.material.R.attr.materialButtonOutlinedStyle
            ).apply {
                val dp = com.lcw.daissue.DaitssueSurface(context)::dp
                setIconResource(icon)
                iconSize = dp(22)
                iconPadding = dp(12)
                setTextColor(context.getColor(R.color.app_title))
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
                text = title
                textSize = 15f
                isAllCaps = false
                minHeight = dp(48)
                setInsetTop(0)
                setInsetBottom(0)
                setPaddingRelative(dp(16), dp(6), dp(16), dp(6))
                strokeWidth = 0
                cornerRadius = 0
                val chevron = context.getDrawable(R.drawable.settings_next)?.mutate()
                chevron?.setTint(context.getColor(R.color.app_muted))
                setCompoundDrawablesRelativeWithIntrinsicBounds(this.icon, null, chevron, null)
                setOnClickListener { onClick() }
            }

        com.lcw.daissue.social.MyActivityLists.Kind.entries.forEach { kind ->
            binding.memberActivitySection.addView(activityButton(kind.title, kind.icon) {
                com.lcw.daissue.social.MyActivityLists.show(requireContext(), viewLifecycleOwner, kind, onNews = {
                    (requireActivity() as com.lcw.daissue.home.HomeActivity).openNewsFeed()
                }) { id, commentId ->
                    findNavController().navigate(R.id.detailFragment, androidx.core.os.bundleOf("issueId" to id, "commentId" to commentId))
                }
            })
        }
        binding.activitySection.addView(activityButton("최근 읽은 글", R.drawable.feed_history) {
            ReadingHistory.history(requireContext(), viewLifecycleOwner, onNews = {
                (requireActivity() as com.lcw.daissue.home.HomeActivity).openNewsFeed()
            }) { id ->
                findNavController().navigate(R.id.detailFragment, androidx.core.os.bundleOf("issueId" to id))
            }
        })
        SettingsAppearance(binding).apply()

        binding.switchNotify.setOnCheckedChangeListener { _, checked ->
            if (settingNotify) return@setOnCheckedChangeListener
            if (checked && android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(requireContext(),android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            } else changeNotify(checked)
        }
        updateNotifyUi()
        val info = requireContext().packageManager.getPackageInfo(requireContext().packageName, 0)
        binding.tvVersion.text = info.versionName
        updateAccountUi()
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) { updateAccountUi(); updateNotifyUi() }
    }

    private fun updateNotifyUi() {
        if (_binding == null) return
        val uid=com.lcw.daissue.social.SocialStore.uid()
        binding.switchNotify.isEnabled=false
        settingNotify=true;binding.switchNotify.isChecked=false;settingNotify=false
        if(uid==null)return
        com.lcw.daissue.notifications.NewsNotifications.enabled(requireContext(), uid) { enabled ->
            if(_binding==null || com.lcw.daissue.social.SocialStore.uid()!=uid)return@enabled
            settingNotify=true;binding.switchNotify.isChecked=enabled;settingNotify=false;binding.switchNotify.isEnabled=true
        }
    }
    private fun changeNotify(enable:Boolean) {
        if(_binding==null)return
        binding.switchNotify.isEnabled=false
        com.lcw.daissue.notifications.NewsNotifications.update(requireContext(), enable) { ok ->
            if(_binding!=null){if(!ok)toast("알림 설정 저장 실패");updateNotifyUi()}
        }
    }
    private fun updateAccountUi() {
        if (_binding == null) return
        val user = auth.currentUser
        val loggedIn = user != null && user.isEmailVerified

        binding.btnAuthAction.text = if (loggedIn) "로그아웃" else "로그인하기"
        binding.btnChangeName.visibility = if (loggedIn) View.VISIBLE else View.GONE
        binding.accountSection.visibility = if (loggedIn) View.VISIBLE else View.GONE
        binding.memberActivitySection.visibility = binding.accountSection.visibility
        binding.btnDeleteAccount.visibility = if (loggedIn) View.VISIBLE else View.GONE

        if (!loggedIn) {
            binding.profilePhoto.setImageDrawable(null)
            binding.profilePhoto.visibility = View.GONE
            binding.tvAvatar.text = "D"
            binding.tvName.text = "게스트 사용자"
            binding.tvEmail.text = "로그인 없이도 뉴스를 볼 수 있어요."
            binding.tvVerified.visibility = View.GONE
            return
        }

        val signedInUser = user ?: return
        binding.tvAvatar.text = "회"
        binding.tvName.text = "회원"
        binding.tvEmail.text = signedInUser.email ?: ""
        binding.tvVerified.visibility = View.VISIBLE
        binding.tvVerified.text = "✓ 이메일 인증 완료"
        loadProfile(signedInUser.uid)
    }

    private fun loadProfile(uid: String) {
        db.collection("users").document(uid).get()
            .addOnSuccessListener { snapshot ->
                if (_binding == null || auth.currentUser?.uid != uid) return@addOnSuccessListener
                val name = snapshot.toObject(User::class.java)?.name
                    ?.takeIf { it.isNotBlank() } ?: "회원"
                binding.tvName.text = name
                binding.tvAvatar.text = name.take(1)
                val photo = ProfilePhoto.decode(snapshot.getBlob(ProfilePhoto.FIELD)?.toBytes())
                binding.profilePhoto.setImageBitmap(photo)
                binding.profilePhoto.visibility = if (photo == null) View.GONE else View.VISIBLE
            }
            .addOnFailureListener {
                if (_binding == null || auth.currentUser?.uid != uid) return@addOnFailureListener
                binding.tvName.text = "회원"
                binding.tvAvatar.text = "회"
            }
    }

    private fun openLogin() {
        startActivity(Intent(requireContext(), MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_SHOW_LOGIN_SCREEN, true)
        })
    }

    private fun showLogoutDialog() {
        val dialogBinding = DialogConfirmBinding.inflate(layoutInflater)
        dialogBinding.tvConfirmTitle.text = "로그아웃할까요?"
        dialogBinding.tvConfirmMessage.text =
            "로그아웃해도 게스트로 TOP 10 뉴스와 이슈 상세를 계속 이용할 수 있어요."
        dialogBinding.btnOk.text = "로그아웃"

        val dialog = daitssueDialog(requireContext())
            .setView(dialogBinding.root)
            .create()
        dialogBinding.btnCancel.setOnClickListener { dialog.dismiss() }
        dialogBinding.btnOk.setOnClickListener {
            dialog.dismiss()
            com.lcw.daissue.notifications.NewsNotifications.detach(requireContext()) {
                auth.signOut()
                if (_binding != null) {
                    getLoginPrefs().edit().putBoolean("autoLogin", false).apply()
                    toast("로그아웃되었습니다. 게스트로 계속 이용할 수 있어요.")
                    updateAccountUi(); updateNotifyUi()
                }
            }
        }
        dialog.show()
    }

    private fun sendPasswordReset() {
        if (resetInProgress) return
        val email = auth.currentUser?.email
        if (email.isNullOrBlank()) {
            toast("계정의 이메일 주소를 확인해 주세요.")
            return
        }
        resetInProgress = true
        _binding?.rowPassword?.isEnabled = false
        auth.sendPasswordResetEmail(email).addOnCompleteListener { task ->
            resetInProgress = false
            _binding?.rowPassword?.isEnabled = true
            if (task.isSuccessful) toast("$email 주소로 재설정 메일 발송을 요청했어요.")
            else toast("재설정 메일을 요청하지 못했어요. 연결 상태를 확인하고 다시 시도해 주세요.")
        }
    }

    private fun openInquiryMail() {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(INQUIRY_EMAIL))
            putExtra(Intent.EXTRA_SUBJECT, "[DAITSSUE] 문의")
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            toast("메일 앱이 없습니다.")
        }
    }

    private fun getLoginPrefs() =
        requireContext().getSharedPreferences("login", Context.MODE_PRIVATE)

    private fun toast(message: String) {
        context?.let {
            Toast.makeText(it.applicationContext, message, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val INQUIRY_EMAIL = "multeen1472@naver.com"
    }
}
