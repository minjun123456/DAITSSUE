package com.lcw.daissue.landing

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import com.lcw.daissue.DaitssueSurface
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import com.lcw.daissue.MyApplication.Companion.auth
import com.lcw.daissue.R
import com.lcw.daissue.databinding.ActivityLandingBinding
import com.lcw.daissue.home.HomeActivity

class LandingActivity : AppCompatActivity() {
    private var onboarding: Onboarding? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        val binding = ActivityLandingBinding.inflate(layoutInflater)
        val ui = DaitssueSurface(this)
        val features = listOf("분야별 TOP 10", "여러 언론사 비교", "이슈 커뮤니티", "관심 태그 설정", "맞춤형 뉴스")
        binding.featuresFlow.referencedIds = features.map { feature ->
            TextView(this).apply {
                id = View.generateViewId()
                text = feature
                textSize = 13f
                setTextColor(getColor(R.color.white))
                setBackgroundResource(R.drawable.bg_landing_pill)
                setPadding(ui.dp(12), ui.dp(7), ui.dp(12), ui.dp(7))
                layoutParams = ConstraintLayout.LayoutParams(-2, -2)
                binding.splashFeatures.addView(this)
            }.id
        }.toIntArray()
        show(binding.root, darkSurface = true)
        binding.root.doOnPreDraw {
            binding.root.post {
                if (isFinishing || isDestroyed) return@post
                val user = auth.currentUser
                if (user != null && (!getSharedPreferences("login", MODE_PRIVATE)
                        .getBoolean("autoLogin", false) || !user.isEmailVerified)) auth.signOut()
                val intro = Onboarding(this, savedInstanceState?.getInt("introPage") ?: 0, ::openHome)
                onboarding = intro
                show(intro.create(), darkSurface = false)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("introPage", onboarding?.currentPage ?: 0)
        super.onSaveInstanceState(outState)
    }

    private fun show(root: View, darkSurface: Boolean) {
        val left = root.paddingLeft
        val right = root.paddingRight
        val top = root.paddingTop
        val bottom = root.paddingBottom
        val night = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val lightBars = !darkSurface && !night
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = lightBars
        controller.isAppearanceLightNavigationBars = lightBars
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(left + bars.left, top + bars.top, right + bars.right, bottom + bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(root)
    }

    private fun openHome() {
        startActivity(Intent(this, HomeActivity::class.java))
        finish()
    }
}
