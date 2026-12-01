package com.lcw.daissue.settings

import com.lcw.daissue.MyApplication
import android.content.Context

internal object OnboardingInterests {
    private fun prefs(context: Context) = context.getSharedPreferences("reading", Context.MODE_PRIVATE)

    private fun key(base: String): String =
        MyApplication.auth.currentUser?.uid?.let { "${base}_$it" } ?: base

    fun load(context: Context): Set<String> =
        prefs(context).getStringSet(key("interests"), emptySet()).orEmpty().toSet()

    fun firstUse(context: Context): Boolean =
        !prefs(context).getBoolean(key("picked"), false) && load(context).isEmpty()

    fun save(context: Context, interests: Set<String>): Boolean =
        prefs(context).edit().putStringSet(key("interests"), interests.toSet())
            .putBoolean(key("picked"), true).commit()

    fun clear(context: Context, uid: String) {
        prefs(context).edit().remove("interests_$uid").remove("picked_$uid").apply()
    }
}
