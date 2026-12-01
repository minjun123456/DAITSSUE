package com.lcw.daissue.settings

import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.WriteBatch
import com.google.firebase.firestore.DocumentSnapshot

internal class AccountRemoval(private val db: FirebaseFirestore) {
    fun clearFirestore(uid: String): Task<Void> {
        val profile = db.collection("users").document(uid)
        fun likes(collection: String) = db.collection(collection).whereEqualTo("uid", uid)
        return removePages(profile.collection("scraps"))
            .onSuccessTask { removePages(likes("issue_likes")) }
            .onSuccessTask { removePages(likes("comment_likes")) }
            .onSuccessTask {
                val comments = db.collection("issue_comments").whereEqualTo("uid", uid)
                    .orderBy(FieldPath.documentId())
                processPages(comments) { batch, doc ->
                    batch.update(doc.reference, mapOf(
                        "name" to "탈퇴한 회원", "body" to "", "deleted" to true, "uid" to FieldValue.delete()
                    ))
                }
            }
            .onSuccessTask {
                db.batch().delete(profile)
                    .delete(db.collection("news_user_settings").document(uid))
                    .delete(db.collection("_news_notification_state").document(uid)).commit()
            }
    }

    private fun removePages(query: Query): Task<Void> =
        processPages(query.orderBy(FieldPath.documentId())) { batch, doc -> batch.delete(doc.reference) }

    private fun processPages(
        query: Query,
        cursor: DocumentSnapshot? = null,
        write: (WriteBatch, DocumentSnapshot) -> Unit
    ): Task<Void> {
        val page = if (cursor == null) query else query.startAfter(cursor)
        return page.limit(100).get(Source.SERVER).onSuccessTask { result ->
            if (result.isEmpty) return@onSuccessTask Tasks.forResult<Void>(null)
            val batch = db.batch()
            result.documents.forEach { write(batch, it) }
            batch.commit().onSuccessTask { processPages(query, result.documents.last(), write) }
        }
    }
}
