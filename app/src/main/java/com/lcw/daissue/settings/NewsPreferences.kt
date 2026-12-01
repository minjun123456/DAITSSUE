package com.lcw.daissue.settings

import com.lcw.daissue.MyApplication
import android.content.Context
import com.google.firebase.firestore.SetOptions

object NewsPreferences {
    private const val LEGACY_ONBOARDING_FILTER = "legacy_onboarding_filter"
    fun clearUser(c: Context, uid: String) {
        c.getSharedPreferences("daitssue_news_filters_" + uid, Context.MODE_PRIVATE).edit().clear().apply()
    }
    private fun uid() = MyApplication.auth.currentUser?.takeIf { it.isEmailVerified }?.uid
    private fun prefs(c: Context, user: String? = uid()): android.content.SharedPreferences {
        val target=c.getSharedPreferences("daitssue_news_filters_" + (user ?: "guest"), Context.MODE_PRIVATE)
        val legacy=c.getSharedPreferences("daitssue_news_filters",Context.MODE_PRIVATE)
        if (!legacy.getBoolean("migrated_v5",false)) {
            val edit=target.edit()
            listOf("preferred_categories","selected_news_paths","excluded_categories","blocked_publishers").forEach { key ->
                if (!target.contains(key) && legacy.contains(key)) edit.putStringSet(key,legacy.getStringSet(key,emptySet())?.toSet().orEmpty())
            }
            edit.apply();legacy.edit().putBoolean("migrated_v5",true).apply()
        }
        return target
    }
    private fun get(c: Context, key: String) = prefs(c).getStringSet(key, emptySet())?.toSet().orEmpty()
    private fun put(c: Context, key: String, value: Set<String>) { prefs(c).edit().putStringSet(key, value).apply() }
    fun preferredCategories(c: Context): Set<String> {
        val saved = prefs(c).getStringSet("preferred_categories", null) ?: OnboardingInterests.load(c)
        return saved + legacyAdvancedSelection(c) - excludedCategories(c)
    }
    fun excludedCategories(c: Context) = get(c,"excluded_categories")
    fun blockedPublishers(c: Context) = PublisherNames.supportedSelections(get(c,"blocked_publishers"))
    fun selectedNewsPaths(c: Context): Set<String> {
        val paths = get(c, "selected_news_paths")
        val legacyCopy = prefs(c).getStringSet(LEGACY_ONBOARDING_FILTER, null) ?: OnboardingInterests.load(c)
        return if (paths == legacyCopy) emptySet() else paths
    }

    private fun legacyAdvancedSelection(c: Context): Set<String> =
        selectedNewsPaths(c).takeIf { paths -> paths.size > 1 || paths.any { '/' in it } }.orEmpty()

    fun homeTopic(c: Context) = prefs(c).getString("home_topic", "").orEmpty()
    fun saveHomeTopic(c: Context, path: String) {
        prefs(c).edit().putString("home_topic", path).apply()
    }

    fun rememberLegacyOnboardingFilter(c: Context) {
        val preferences = prefs(c)
        if (!preferences.contains(LEGACY_ONBOARDING_FILTER)) {
            preferences.edit().putStringSet(LEGACY_ONBOARDING_FILTER, OnboardingInterests.load(c)).apply()
        }
    }
    fun includedPublishers(c: Context) = PublisherNames.supportedSelections(get(c,"included_publishers"))
    fun savePreferred(
        c: Context, value: Set<String>, commitLocal: Boolean = false, done: (Boolean) -> Unit = {}
    ): Boolean {
        val user = uid()
        val data = mutableMapOf("preferred_categories" to value.toList())
        if (legacyAdvancedSelection(c).isNotEmpty()) data["selected_news_paths"] = value.toList()
        val exclusions = excludedCategories(c)
        if (exclusions.any { it in value }) data["excluded_categories"] = (exclusions - value).toList()
        val editor = prefs(c, user).edit()
        data.forEach { (key, values) -> editor.putStringSet(key, values.toSet()) }
        if (commitLocal) {
            if (!editor.commit()) return false
        } else editor.apply()
        if (user == null) done(true)
        else MyApplication.db.collection("news_user_settings").document(user)
            .set(data, SetOptions.merge())
            .addOnCompleteListener { done(it.isSuccessful) }
        return true
    }
    fun saveExcluded(c: Context,v: Set<String>) = put(c,"excluded_categories",v)
    fun saveBlocked(c: Context,v: Set<String>) = put(c,"blocked_publishers",v)
    fun saveSelectedNewsPaths(c: Context, paths: Set<String>) {
        prefs(c).edit().putStringSet("selected_news_paths", paths.toSet())
            .putStringSet(LEGACY_ONBOARDING_FILTER, emptySet()).apply()
    }

    fun saveMyIssueFilters(
        c: Context, selected: Set<String>, excluded: Set<String>, included: Set<String>, blocked: Set<String>,
        done: (Boolean) -> Unit
    ) {
        val data = mapOf(
            "preferred_categories" to selected.toList(),
            "selected_news_paths" to selected.toList(),
            "excluded_categories" to excluded.toList(),
            "included_publishers" to included.toList(),
            "blocked_publishers" to blocked.toList()
        )
        val user = uid()
        val editor = prefs(c,user).edit()
        data.forEach { (key,value) -> editor.putStringSet(key,value.toSet()) }
        editor.putStringSet(LEGACY_ONBOARDING_FILTER, emptySet()).apply()
        if (user == null) done(true)
        else MyApplication.db.collection("news_user_settings").document(user)
            .set(data, SetOptions.merge()).addOnCompleteListener { done(it.isSuccessful) }
    }
    fun sync(c: Context, done: ()->Unit) {
        val user=uid() ?: run { done(); return }
        val preferences = prefs(c, user)
        val filterKeys = listOf("selected_news_paths", "excluded_categories", "included_publishers",
            "blocked_publishers", "preferred_categories")
        val valuesAtRequest = filterKeys.associateWith { preferences.getStringSet(it, null)?.toSet() }
        MyApplication.db.collection("news_user_settings").document(user).get().addOnCompleteListener { task ->
            if (task.isSuccessful && uid()==user) {
                val doc=task.result
                val editor=preferences.edit()
                filterKeys.forEach { key ->
                    if (preferences.getStringSet(key, null) != valuesAtRequest[key]) {
                        return@forEach
                    }
                    val values=doc.get(key) as? List<*>
                    if(values!=null) editor.putStringSet(key,values.filterIsInstance<String>().toSet())
                }
                editor.apply()
            }
            done()
        }
    }
}
