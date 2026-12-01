package com.lcw.daissue.notifications

import com.lcw.daissue.MyApplication
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.lcw.daissue.R
import com.lcw.daissue.home.HomeActivity
import com.lcw.daissue.social.SocialStore
import java.util.concurrent.TimeUnit

object NewsNotifications {
    const val EXTRA_UID = "newsAlertUid"
    const val EXTRA_ALERT = "newsAlertId"
    internal const val CHANNEL = "news_updates"
    private fun ref(uid: String) = MyApplication.db.collection("news_user_settings").document(uid)
    private fun deliveryPreferences(context: Context) =
        context.getSharedPreferences("news_notification_delivery", Context.MODE_PRIVATE)
    private fun muted(context: Context, uid: String) = deliveryPreferences(context).getBoolean(uid, false)

    fun enabled(context: Context, uid: String, done: (Boolean) -> Unit) {
        if (muted(context, uid)) { done(false); return }
        ref(uid).get().addOnCompleteListener {
            done(!muted(context, uid) && it.isSuccessful && it.result.getBoolean("notify") == true)
        }
    }

    fun update(context: Context, enable: Boolean, done: (Boolean) -> Unit) {
        val uid = SocialStore.uid() ?: run { done(false); return }
        val prefs = deliveryPreferences(context)
        if (!enable) {
            prefs.edit().putBoolean(uid, true).apply()
            cancelVisible(context, uid)
            ref(uid).set(mapOf("notify" to false, "token" to ""), SetOptions.merge())
                .addOnCompleteListener { done(it.isSuccessful) }
            return
        }
        storeToken(uid, { SocialStore.uid() == uid }) { ok ->
            if (ok) prefs.edit().remove(uid).apply()
            done(ok)
        }
    }

    private fun storeToken(uid: String, allowed: () -> Boolean, done: (Boolean) -> Unit) {
        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            if (!task.isSuccessful || !allowed()) { done(false); return@addOnCompleteListener }
            ref(uid).set(mapOf("notify" to true, "token" to task.result), SetOptions.merge())
                .addOnCompleteListener { done(it.isSuccessful) }
        }
    }

    fun refresh(context: Context) {
        val uid = SocialStore.uid() ?: return
        fun allowed() = SocialStore.uid() == uid && !muted(context, uid)
        if (!allowed()) return
        ref(uid).get(Source.SERVER).addOnSuccessListener {
            if (it.getBoolean("notify") == true && allowed()) storeToken(uid, ::allowed) {}
        }
    }

    fun detach(context: Context, done: () -> Unit) {
        val uid = SocialStore.uid() ?: run { done(); return }
        cancelVisible(context, uid)
        ref(uid).set(mapOf("token" to ""), SetOptions.merge())
        done()
    }

    private fun cancelVisible(context: Context, uid: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.activeNotifications.filter { it.tag == uid && it.notification.channelId == CHANNEL }
            .forEach { manager.cancel(it.tag, it.id) }
    }

    internal fun mayDisplay(context: Context, uid: String) = SocialStore.uid() == uid && !muted(context, uid)

    internal fun clearDisplayed(context: Context, uid: String, id: String) {
        context.getSystemService(NotificationManager::class.java).cancel(uid, id.hashCode())
    }

    internal fun receive(context: Context, data: Map<String, String>, messageId: String?, now: Long): NewsAlert? {
        val uid = SocialStore.uid() ?: return null
        if (data["uid"] != uid || muted(context, uid)) return null
        val alert = NewsAlertInbox.fromPayload(data["eventId"] ?: messageId.orEmpty(), data, now) ?: return null
        val enabled = runCatching { Tasks.await(ref(uid).get(Source.SERVER), 5, TimeUnit.SECONDS).getBoolean("notify") == true }
            .getOrDefault(false)
        if (!enabled || SocialStore.uid() != uid || muted(context, uid)) return null
        return alert.takeIf { NewsAlertInbox.add(context, uid, it) }
    }
}

class NewsMessaging : FirebaseMessagingService() {
    override fun onNewToken(token: String) { NewsNotifications.refresh(applicationContext) }

    override fun onMessageReceived(message: RemoteMessage) {
        val alert = NewsNotifications.receive(this, message.data, message.messageId, System.currentTimeMillis()) ?: return
        val uid = message.data["uid"] ?: return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(NewsNotifications.CHANNEL, "DAITSSUE 중요 알림", NotificationManager.IMPORTANCE_DEFAULT))
        val route = Uri.Builder().scheme("daitssue").authority("alert").appendPath(alert.id).build()
        val intent = Intent(this, HomeActivity::class.java)
            .setData(route)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(NewsNotifications.EXTRA_UID, uid)
            .putExtra(NewsNotifications.EXTRA_ALERT, alert.id)
        val pending = PendingIntent.getActivity(this, alert.id.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, NewsNotifications.CHANNEL)
            .setSmallIcon(R.drawable.settings_bell)
            .setContentTitle(alert.title)
            .setContentText(alert.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(alert.body))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        if (NewsNotifications.mayDisplay(this, uid)) manager.notify(uid, alert.id.hashCode(), notification)
    }
}

