package com.lcw.daissue.home

import com.lcw.daissue.MyApplication
import android.content.Intent
import android.content.SharedPreferences
import android.view.MenuItem
import androidx.core.os.bundleOf
import com.google.firebase.auth.FirebaseAuth
import com.lcw.daissue.notifications.NewsAlert
import com.lcw.daissue.notifications.NewsAlertDialog
import com.lcw.daissue.notifications.NewsAlertInbox
import com.lcw.daissue.notifications.NewsNotifications
import com.lcw.daissue.social.SocialStore
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.lcw.daissue.paletteColor
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.AppBarConfiguration
import androidx.navigation.ui.NavigationUI
import androidx.navigation.ui.setupWithNavController
import com.lcw.daissue.R
import com.lcw.daissue.databinding.ActivityHomeBinding

class HomeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHomeBinding
    private lateinit var appBarConfiguration: AppBarConfiguration
    private lateinit var navController: NavController
    private lateinit var fields: NewsFieldsPanel
    private var alerts: NewsAlertDialog? = null
    private var alertUser: String? = null
    private val alertChanges = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == SocialStore.uid()) {
            alerts?.refresh()
            invalidateOptionsMenu()
        }
    }
    private val authChanges = FirebaseAuth.AuthStateListener {
        val uid = SocialStore.uid()
        if (alertUser != uid) {
            alerts?.dismiss()
            alertUser = uid
            invalidateOptionsMenu()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)
        val toolbarTop = binding.toolbar.paddingTop
        val toolbarHeight = binding.toolbar.layoutParams.height
        var homeToolbarOffset = 0
        ViewCompat.setOnApplyWindowInsetsListener(binding.toolbar) { view, insets ->
            val top = insets.getInsets(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()).top
            view.setPadding(view.paddingLeft, toolbarTop + top + homeToolbarOffset, view.paddingRight, view.paddingBottom)
            val params = view.layoutParams
            if (params.height != toolbarHeight + top + homeToolbarOffset) {
                params.height = toolbarHeight + top + homeToolbarOffset
                view.layoutParams = params
            }
            insets
        }
        ViewCompat.requestApplyInsets(binding.toolbar)
        setSupportActionBar(binding.toolbar)

        val navHostFragment = supportFragmentManager
            .findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        navController = navHostFragment.navController
        appBarConfiguration = AppBarConfiguration(setOf(R.id.homeFragment, R.id.settingsFragment))
        NavigationUI.setupActionBarWithNavController(this, navController, appBarConfiguration)
        binding.bottomNav.setupWithNavController(navController)
        fun feedFragment() = navHostFragment.childFragmentManager.primaryNavigationFragment
            ?.childFragmentManager?.findFragmentById(R.id.feedContainer)
        fun newsFragment() = feedFragment() as? HomeFragment
        fields = NewsFieldsPanel(this, binding.newsFieldsPanel, onBackPressedDispatcher, this,
            onApplied = { newsFragment()?.reloadFilters() },
            onCommunityApplied = {
                if (navController.currentDestination?.id != R.id.homeFragment) returnToFeed()
                supportFragmentManager.setFragmentResult(
                    com.lcw.daissue.community.CommunityFragment.SOURCES_APPLIED, Bundle()
                )
            })
        binding.bottomNav.menu.findItem(R.id.newsFields).setOnMenuItemClickListener {
            val community = getSharedPreferences("feed_mode", MODE_PRIVATE).getBoolean("community", false)
            fields.toggle(community = community)
            true
        }

        binding.bottomNav.menu.findItem(R.id.switchFeedMode).setOnMenuItemClickListener {
            toggleFeedMode()
            true
        }
        val detailBrand = android.widget.TextView(this).apply {
            text = "DAITSSUE"
            textSize = 19f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(context.paletteColor(R.color.app_accent_text))
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.feed_brand, 0, 0, 0)
            compoundDrawablePadding = (5 * resources.displayMetrics.density).toInt()
            visibility = View.GONE
        }
        binding.toolbar.addView(detailBrand, androidx.appcompat.widget.Toolbar.LayoutParams(
            -2, -2, android.view.Gravity.CENTER
        ))
        navController.addOnDestinationChangedListener { _, destination, _ ->
            fields.closeDrawer()
            binding.bottomNav.visibility =
                if (destination.id == R.id.detailFragment) View.GONE else View.VISIBLE
            detailBrand.visibility = if (destination.id == R.id.detailFragment) View.VISIBLE else View.GONE
            val home = destination.id == R.id.homeFragment
            homeToolbarOffset = if (home) (6 * resources.displayMetrics.density).toInt() else 0
            ViewCompat.requestApplyInsets(binding.toolbar)
            val community = getSharedPreferences("feed_mode", MODE_PRIVATE).getBoolean("community", false)
            updateModeNavigation(community)
            if (binding.toolbar.navigationIcon != null) binding.toolbar.setNavigationIcon(R.drawable.daitssue_back)
            invalidateOptionsMenu()
            binding.toolbar.logo = if (home) getDrawable(R.drawable.feed_brand) else null
            supportActionBar?.title = when (destination.id) {
                R.id.homeFragment -> if (getSharedPreferences("feed_mode", MODE_PRIVATE).getBoolean("community", false)) "DAITSSUE · Community" else "DAITSSUE"
                R.id.settingsFragment -> "MY · 설정"
                else -> ""
            }
        }
        consumeAlertIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        NewsAlertInbox.preferences(this).registerOnSharedPreferenceChangeListener(alertChanges)
        MyApplication.auth.addAuthStateListener(authChanges)
        invalidateOptionsMenu()
    }

    override fun onStop() {
        NewsAlertInbox.preferences(this).unregisterOnSharedPreferenceChangeListener(alertChanges)
        MyApplication.auth.removeAuthStateListener(authChanges)
        super.onStop()
    }

    override fun onDestroy() {
        alerts?.dismiss()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!consumeAlertIntent(intent)) binding.bottomNav.selectedItemId = R.id.homeFragment
    }

    internal fun showCommunityInterests() { fields.toggle(showSelection = true, community = true) }

    fun showMyInterests() { fields.toggle(showSelection = true) }

    fun toggleFeedMode() {
        fields.closeDrawer()
        val preferences = getSharedPreferences("feed_mode", MODE_PRIVATE)
        val community = !preferences.getBoolean("community", false)
        preferences.edit().putBoolean("community", community).apply()
        if (navController.currentDestination?.id == R.id.homeFragment) {
            val host = supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as? NavHostFragment
            (host?.childFragmentManager?.primaryNavigationFragment as? com.lcw.daissue.community.ModeHomeFragment)?.syncFeed()
            updateModeNavigation(community)
            supportActionBar?.title = if (community) "DAITSSUE · Community" else "DAITSSUE"
            invalidateOptionsMenu()
        } else returnToFeed()
    }

    private fun updateModeNavigation(community: Boolean) {
        binding.bottomNav.menu.findItem(R.id.newsFields).apply {
            title = if (community) "커뮤니티 카테고리" else "뉴스 분야 선택"
            contentDescription = title
        }
        val toggle = binding.bottomNav.menu.findItem(R.id.switchFeedMode)
        toggle.setIcon(if (community) R.drawable.ic_news_return else R.drawable.nav_community)
        toggle.title = if (community) "뉴스 홈으로 전환" else "커뮤니티로 전환"
        toggle.contentDescription = toggle.title
    }

    fun returnToFeed() {
        binding.bottomNav.selectedItemId = R.id.homeFragment
    }

    fun openNewsFeed() {
        getSharedPreferences("feed_mode", MODE_PRIVATE).edit().putBoolean("community", false).apply()
        if (!navController.popBackStack(R.id.homeFragment, false) && navController.currentDestination?.id != R.id.homeFragment) {
            navController.navigate(R.id.homeFragment)
        }
    }

    override fun onCreateOptionsMenu(menu: android.view.Menu): Boolean {
        val community = getSharedPreferences("feed_mode", MODE_PRIVATE).getBoolean("community", false)
        if (navController.currentDestination?.id == R.id.homeFragment && !community) {
            val uid = SocialStore.uid()
            val unread = uid?.let { NewsAlertInbox.list(this, it).count { alert -> !alert.read } } ?: 0
            menu.add("알림").setIcon(if (unread == 0) R.drawable.settings_bell else R.drawable.feed_bell_dot).apply {
                contentDescription = if (unread == 0) "알림" else "읽지 않은 알림 ${unread}개"
                setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
                setOnMenuItemClickListener {
                    if (alerts?.isShowing != true) {
                        alerts = NewsAlertDialog(this@HomeActivity, uid, ::openAlert).apply {
                            setOnDismissListener { if (alerts === this) alerts = null }
                            show()
                        }
                    }
                    true
                }
            }
        }
        return true
    }

    private fun openAlert(alert: NewsAlert) {
        val issue = alert.issueId ?: return
        navController.navigate(R.id.detailFragment, bundleOf("issueId" to issue, "commentId" to alert.commentId))
    }

    private fun consumeAlertIntent(intent: Intent): Boolean {
        val id = intent.getStringExtra(NewsNotifications.EXTRA_ALERT) ?: return false
        val uid = intent.getStringExtra(NewsNotifications.EXTRA_UID)
        intent.removeExtra(NewsNotifications.EXTRA_ALERT)
        intent.removeExtra(NewsNotifications.EXTRA_UID)
        if (uid == null || uid != SocialStore.uid()) return true
        val alert = NewsAlertInbox.list(this, uid).firstOrNull { it.id == id } ?: return true
        NewsAlertInbox.markRead(this, uid, id)
        NewsNotifications.clearDisplayed(this, uid, id)
        binding.root.post {
            if (!isDestroyed && uid == SocialStore.uid()) {
                if (alert.issueId == null) {
                    openNewsFeed()
                    alerts?.dismiss()
                    alerts = NewsAlertDialog(this, uid, ::openAlert).apply { show() }
                } else openAlert(alert)
            }
        }
        return true
    }

    override fun onSupportNavigateUp(): Boolean {
        return NavigationUI.navigateUp(navController, appBarConfiguration) || super.onSupportNavigateUp()
    }
}
