package com.lcw.daissue.settings

import com.lcw.daissue.paletteColor

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import com.google.android.material.color.MaterialColors
import android.view.ViewGroup
import android.widget.ImageView
import androidx.core.view.ViewCompat
import androidx.core.view.children
import androidx.core.view.descendants
import com.google.android.material.button.MaterialButton
import com.lcw.daissue.DaitssueSurface
import com.lcw.daissue.R
import com.lcw.daissue.databinding.FragmentSettingsBinding

internal class SettingsAppearance(private val binding: FragmentSettingsBinding) {
    fun apply() {
        val context = binding.root.context
        val ui = DaitssueSurface(context)
        val accent = context.paletteColor(R.color.app_accent_text)
        val soft = context.paletteColor(R.color.app_accent_soft)
        fun profileColor(attr: Int, fallback: Int) = MaterialColors.getColor(context, attr, context.getColor(fallback))
        val profileButton = profileColor(R.attr.daitssueProfileButton, R.color.brand_tint)
        val onProfileButton = profileColor(R.attr.daitssueOnProfileButton, R.color.navy_on_tint)
        val profileText = profileColor(R.attr.daitssueProfileText, R.color.navy_on_gradient)
        val profileHint = profileColor(R.attr.daitssueProfileHint, R.color.brand_tint)
        val profileStart = profileColor(R.attr.daitssueProfileStart, R.color.navy_gradient_start)
        val profileEnd = profileColor(R.attr.daitssueProfileEnd, R.color.navy_gradient_end)
        val onPrimary = context.paletteColor(R.color.brand_on_primary)
        fun tint(color: Int) = ColorStateList.valueOf(color)

        binding.profileCard.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(profileStart, profileEnd)
        ).apply { cornerRadius = ui.dp(24).toFloat() }
        binding.tvAvatar.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(profileButton)
        }
        binding.tvAvatar.setTextColor(onProfileButton)
        binding.tvName.setTextColor(profileText)
        binding.tvEmail.setTextColor(profileText)
        binding.tvVerified.setTextColor(profileHint)
        binding.btnChangeName.setTextColor(profileText)
        binding.btnChangeName.strokeColor = tint(profileHint)
        binding.btnAuthAction.backgroundTintList = tint(profileButton)
        binding.btnAuthAction.strokeColor = tint(Color.TRANSPARENT)
        binding.btnAuthAction.setTextColor(onProfileButton)
        binding.profilePhoto.clipToOutline = true
        (binding.root as ViewGroup).descendants.forEach { view ->
            when (view.tag) {
                "settingsSection" -> view.clipToOutline = true
                "settingsHeading" -> ViewCompat.setAccessibilityHeading(view, true)
                "settingsAccentIcon" -> (view as? ImageView)?.imageTintList = tint(accent)
            }
        }
        (binding.activitySection.children + binding.memberActivitySection.children)
            .filterIsInstance<MaterialButton>().forEach { it.iconTint = tint(accent) }

        val checked = intArrayOf(android.R.attr.state_checked)
        val disabled = intArrayOf(-android.R.attr.state_enabled)
        val states = arrayOf(checked, intArrayOf())
        val border = context.getColor(R.color.app_border)
        val muted = context.getColor(R.color.app_muted)
        for (button in listOf(binding.btnThemeLight, binding.btnThemeDark)) {
            button.backgroundTintList = ColorStateList(states, intArrayOf(soft, Color.TRANSPARENT))
            button.strokeColor = ColorStateList(states, intArrayOf(accent, border))
            button.setTextColor(ColorStateList(states, intArrayOf(accent, muted)))
        }
        for (toggle in listOf(binding.switchAutoLogin, binding.switchNotify)) {
            toggle.trackTintList = ColorStateList(arrayOf(disabled, checked, intArrayOf()),
                intArrayOf(border, accent, soft))
            toggle.thumbTintList = ColorStateList(arrayOf(disabled, checked, intArrayOf()),
                intArrayOf(muted, onPrimary, muted))
        }
    }
}

