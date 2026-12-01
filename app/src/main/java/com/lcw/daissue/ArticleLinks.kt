package com.lcw.daissue

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

object ArticleLinks {
    fun open(c: Context, url: String): Boolean {
        if (!url.startsWith("https://") && !url.startsWith("http://")) return false
        return try {
            c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            true
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(c, "링크를 열 앱이 없어요.", Toast.LENGTH_SHORT).show()
            false
        }
    }
    fun share(c: Context, title: String, url: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, listOf(title,url).filter { it.isNotBlank() }.joinToString("\n"))
        c.startActivity(Intent.createChooser(send, "공유"))
    }
}
