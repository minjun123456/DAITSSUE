package com.lcw.daissue

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class MyApplication : Application() {

    companion object {
        lateinit var auth: FirebaseAuth 
        lateinit var db: FirebaseFirestore 
    }

    override fun onCreate() {
        super.onCreate()
        auth = FirebaseAuth.getInstance()
        auth.useAppLanguage() 
        db = FirebaseFirestore.getInstance()
        auth.addAuthStateListener { com.lcw.daissue.notifications.NewsNotifications.refresh(this) }

        val prefs = getSharedPreferences("login", MODE_PRIVATE)
        AppCompatDelegate.setDefaultNightMode(
            if (prefs.getInt("theme", AppCompatDelegate.MODE_NIGHT_NO) == AppCompatDelegate.MODE_NIGHT_YES) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        )
    }
}