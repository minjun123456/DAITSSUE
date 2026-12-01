package com.lcw.daissue.social

import com.lcw.daissue.MyApplication
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.DocumentReference
import com.google.android.gms.tasks.Task

object SocialStore {
    val db get() = MyApplication.db
    fun uid() = MyApplication.auth.currentUser?.takeIf { it.isEmailVerified }?.uid
    fun likes(issue: String) = db.collection("issue_likes").whereEqualTo("issueId",issue)
    fun comments(issue: String) = db.collection("issue_comments").whereEqualTo("issueId",issue)
    fun commentLikes(issue: String) = db.collection("comment_likes").whereEqualTo("issueId",issue)
    fun scrapRef(user: String, issue: String) = db.collection("users").document(user).collection("scraps").document(issue)
    internal fun likeRef(issue: String, user: String) = db.collection("issue_likes").document("${issue}_$user")

    fun toggleLike(issue: String, user: String): Task<Boolean> = toggleActivity(
        likeRef(issue, user), mapOf("issueId" to issue, "uid" to user)
    )

    fun toggleScrap(issue: String, user: String, title: String): Task<Boolean> = toggleActivity(
        scrapRef(user, issue), mapOf("issueId" to issue, "title" to title.take(300))
    )

    internal fun toggleCommunityLike(issue: String, user: String, title: String, url: String): Task<Boolean> =
        toggleActivity(likeRef(issue, user), mapOf("issueId" to issue, "uid" to user,
            "title" to title.take(300), "communityUrl" to url))

    internal fun toggleCommunityScrap(issue: String, user: String, title: String, url: String): Task<Boolean> =
        toggleActivity(scrapRef(user, issue), mapOf("issueId" to issue,
            "title" to title.take(300), "communityUrl" to url))

    private fun toggleActivity(ref: DocumentReference, data: Map<String, Any>): Task<Boolean> =
        db.runTransaction { tx ->
            if (tx.get(ref).exists()) {
                tx.delete(ref)
                false
            } else {
                tx.set(ref, data + ("createdAt" to FieldValue.serverTimestamp()))
                true
            }
        }

    fun toggleCommentLike(issue: String,comment: String,user: String): Task<Boolean> {
        val ref=db.collection("comment_likes").document("${comment}_$user")
        return db.runTransaction { tx ->
            if(tx.get(ref).exists()){ tx.delete(ref); false }
            else { tx.set(ref,mapOf("issueId" to issue,"commentId" to comment,"uid" to user,"createdAt" to FieldValue.serverTimestamp())); true }
        }
    }
    fun addComment(issue: String,user: String,body: String,parent: String): Task<*> {
        return db.collection("users").document(user).get().continueWithTask { result ->
            val name=result.result.getString("name")?.takeIf { it.isNotBlank() } ?: "회원"
            db.collection("issue_comments").add(mapOf("issueId" to issue,"uid" to user,"name" to name,"body" to body,"parentId" to parent,"deleted" to false,"createdAt" to FieldValue.serverTimestamp()))
        }
    }
    fun editComment(doc: DocumentSnapshot, body: String): Task<Void> =
        doc.reference.update("body", body.trim())

    private val deletedComment = mapOf("body" to "", "deleted" to true)

    fun deleteComment(doc: DocumentSnapshot): Task<Void> = doc.reference.update(deletedComment)

    internal fun clearActivityGroup(user: String, docs: List<DocumentReference>, comments: Boolean): Task<Unit> =
        db.runTransaction { transaction ->
            check(uid() == user) { "The activity account changed" }
            val existing = docs.map(transaction::get).filter { doc ->
                doc.exists() && (!comments || doc.getBoolean("deleted") != true)
            }
            existing.forEach { doc ->
                if (comments) transaction.update(doc.reference, deletedComment)
                else transaction.delete(doc.reference)
            }
        }
}
