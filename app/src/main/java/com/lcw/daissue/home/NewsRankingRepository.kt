package com.lcw.daissue.home

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import java.util.Date

internal class NewsRankingRepository(
    private val db: FirebaseFirestore,
    private val issueParser: RankedIssueParser
) {
    data class Change(
        val render: Boolean = true,
        val force: Boolean = false,
        val manual: Boolean = false,
        val error: String? = null
    )

    var onChange: ((Change) -> Unit)? = null
    var issues: List<Issue> = emptyList()
        private set
    var previousIssues: List<Issue>? = null
        private set
    var isLoaded = false
        private set
    var usesFallback = false
        private set
    var refreshing = false
        private set

    private val board = db.collection("news_rankings").document("current")
    private var rankingListener: ListenerRegistration? = null
    private var listenerGeneration = 0
    private var requestGeneration = 0
    private var lastBoard: Timestamp? = null

    fun start() {
        if (rankingListener != null) return
        val registration = ++listenerGeneration
        rankingListener = board.addSnapshotListener(MetadataChanges.INCLUDE) { doc, error ->
            if (onChange == null || registration != listenerGeneration) return@addSnapshotListener
            if (error != null) {
                if (!isLoaded) finishFailure("최신 뉴스 목록을 가져오지 못했어요.")
            } else if (doc != null) {
                if (doc.metadata.isFromCache) {
                    if (!isLoaded) {
                        val cached = (doc.get("issues") as? List<*>)?.mapNotNull(issueParser::parse).orEmpty()
                        if (cached.isNotEmpty()) acceptIssues(cached, false, false)
                    }
                } else if (!refreshing && (!isLoaded || lastBoard == null || doc.getTimestamp("updated_at") != lastBoard)) {
                    processBoard(doc, false, ++requestGeneration)
                }
            }
        }
    }

    fun stop() {
        listenerGeneration++
        rankingListener?.remove()
        rankingListener = null
    }

    fun detach() {
        stop()
        requestGeneration++
        refreshing = false
        onChange = null
    }

    fun refresh() {
        if (onChange == null || refreshing) return
        val generation = ++requestGeneration
        refreshing = true
        onChange?.invoke(Change(render = false))
        board.get(Source.SERVER).addOnCompleteListener { task ->
            if (onChange == null || generation != requestGeneration) return@addOnCompleteListener
            if (task.isSuccessful) processBoard(task.result, true, generation)
            else finishFailure("최신 뉴스 목록을 가져오지 못했어요.")
        }
    }

    private fun processBoard(doc: DocumentSnapshot, manual: Boolean, generation: Int) {
        val incoming = (doc.get("issues") as? List<*>)?.mapNotNull(issueParser::parse).orEmpty()
        val updated = doc.getTimestamp("updated_at")
        if (!doc.exists() || (incoming.isEmpty() && doc.getLong("quality_version") == null)) {
            refreshing = true
            fetchLegacy(manual, generation)
            return
        }
        val changed = updated != lastBoard
        lastBoard = updated
        acceptIssues(incoming, manual, false)
        if (!changed || updated == null) return
        val cutoff = Timestamp(Date(updated.toDate().time - 600_000L))
        db.collection("news_rank_history").whereLessThanOrEqualTo("updated_at", cutoff)
            .orderBy("updated_at", Query.Direction.DESCENDING).limit(1).get(Source.SERVER)
            .addOnCompleteListener { task ->
                if (onChange == null || usesFallback || updated != lastBoard) return@addOnCompleteListener
                val snap = if (task.isSuccessful) task.result.documents.firstOrNull() else null
                val stamp = snap?.getTimestamp("updated_at")
                previousIssues = if (stamp != null && cutoff.toDate().time - stamp.toDate().time <= 180_000L) {
                    (snap.get("issues") as? List<*>)?.mapNotNull(issueParser::parse)
                } else null
                onChange?.invoke(Change())
            }
    }

    private fun fetchLegacy(manual: Boolean, generation: Int) {
        db.collection("issues").whereEqualTo("live_active", true).limit(300).get()
            .addOnSuccessListener { snapshot ->
                if (onChange == null || generation != requestGeneration) return@addOnSuccessListener
                val incoming = snapshot.documents.mapNotNull { doc ->
                    val data = doc.data ?: return@mapNotNull null
                    val raw = data.toMutableMap()
                    raw["id"] = doc.id
                    val articles = (data["articles"] as? List<*>)?.mapNotNull { it as? Map<*, *> }.orEmpty()
                    raw["publishers"] = articles.mapNotNull { it["publisher"]?.toString() }.distinct()
                    raw["source_counts"] = mapOf(
                        "naver" to articles.count { it["source"]?.toString()?.lowercase() == "naver" },
                        "google" to articles.count { it["source"]?.toString()?.lowercase() == "google" }
                    )
                    raw["article_count"] = data["article_count"] ?: articles.size
                    raw["description"] = data["description"]?.toString()?.takeIf { it.isNotBlank() }
                        ?: data["body"]?.toString().orEmpty()
                    issueParser.parse(raw)
                }
                if (incoming.isEmpty() && isLoaded && issues.isNotEmpty()) {
                    finishFailure("최신 데이터가 아직 없어 기존 목록을 유지합니다.")
                } else {
                    acceptIssues(incoming, manual, true)
                }
            }
            .addOnFailureListener { error ->
                if (onChange == null || generation != requestGeneration) return@addOnFailureListener
                finishFailure("뉴스 연결 실패: ${error.localizedMessage ?: "인터넷과 Firestore 권한을 확인하세요."}")
            }
    }

    private fun acceptIssues(incoming: List<Issue>, manual: Boolean, legacy: Boolean) {
        refreshing = false
        val modeChanged = usesFallback != legacy
        usesFallback = legacy
        if (legacy) previousIssues = null
        isLoaded = true
        issues = incoming
        onChange?.invoke(Change(force = modeChanged, manual = manual))
    }

    private fun finishFailure(message: String) {
        refreshing = false
        onChange?.invoke(Change(error = message))
    }
}
