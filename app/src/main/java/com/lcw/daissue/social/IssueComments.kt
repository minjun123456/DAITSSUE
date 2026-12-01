package com.lcw.daissue.social

import com.lcw.daissue.MyApplication
import com.lcw.daissue.relativeTime

import android.graphics.Bitmap
import com.lcw.daissue.paletteColor
import com.lcw.daissue.settings.ProfilePhoto
import com.google.firebase.firestore.ListenerRegistration
import android.widget.*
import android.view.View
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.DocumentSnapshot
import com.lcw.daissue.R
import com.lcw.daissue.DaitssueSurface

object IssueComments {
    fun attach(host: LinearLayout, composer: LinearLayout, owner: androidx.lifecycle.LifecycleOwner, issueId: String,
        jumpTo: String? = null, onTargetReady: (View) -> Unit = {}, onCountChanged: (Int) -> Unit) {
        val context = host.context
        val ui = DaitssueSurface(context)
        val dp = ui::dp
        val views = IssueCommentViews(context)
        val root=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL; setPadding(0,dp(12),0,dp(10)) }
        fun action() = views.sort("")
        val sortMenu = views.sort("최신순  ▾").apply {
            background = ui.background(R.color.app_surface, 24, border = true, clickable = true)
            setPadding(dp(14), 0, dp(14), 0)
        }
        val heading = ui.label("댓글", 20f, R.color.app_title, true)
        val list=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL }
        val status = ui.label("댓글을 불러오는 중…", 14f, R.color.app_muted)
        val reply = action().apply {
            visibility = View.GONE
            background = ui.background(R.color.app_accent_soft, 12, clickable = true)
        }
        val input=EditText(context).apply { hint="댓글을 입력하세요 (500자 이내)"; textSize=16f; minLines=1; maxLines=3; filters=arrayOf(android.text.InputFilter.LengthFilter(500)) }
        input.background = ui.background(R.color.app_bg, 22, border = true)
        input.setHintTextColor(context.paletteColor(R.color.app_muted))
        input.setPadding(dp(14), dp(12), dp(14), dp(12))
        input.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
        val send = views.icon(R.drawable.comment_send, "댓글 전송").apply {
            background = ui.background(R.color.app_accent_soft, 24, clickable = true)
        }
        fun updateSend() {
            send.isEnabled = input.isEnabled && !input.text.isNullOrBlank()
            send.alpha = if (send.isEnabled) 1f else 0.45f
        }
        updateSend()
        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                updateSend()
            }
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        root.addView(LinearLayout(context).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
            addView(sortMenu, LinearLayout.LayoutParams(-2, dp(40)))
        })
        root.addView(status)
        root.addView(list)
        composer.visibility = View.VISIBLE
        composer.setPadding(dp(14), 0, dp(14), dp(8))
        composer.addView(View(context).apply {
            setBackgroundColor(context.paletteColor(R.color.app_border))
        }, LinearLayout.LayoutParams(-1, dp(1).coerceAtLeast(1)).apply { bottomMargin = dp(6) })
        val composerAvatar = views.avatar()
        composer.addView(reply)
        composer.addView(LinearLayout(context).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(composerAvatar, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(8) })
            addView(input, LinearLayout.LayoutParams(0, -2, 1f))
            addView(send, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(8) })
        })

        var profileUid: String? = null
        var profilePhoto: Bitmap? = null
        var photoSubscription: ListenerRegistration? = null
        var comments: List<DocumentSnapshot> = emptyList()
        var likes: List<DocumentSnapshot> = emptyList()
        var popular = false
        val expanded = mutableMapOf<String, Int>()
        var rootLimit = 20
        var targetRoot = ""
        var parent=""
        var active=true
        var commentsLoaded=false
        var targetPending = jumpTo != null
        var serverConfirmed = false
        fun toast(s:String)=Toast.makeText(context,s,Toast.LENGTH_SHORT).show()
        fun selectParent(id:String,name:String) { parent=id;reply.visibility=if(id.isEmpty()) View.GONE else View.VISIBLE;reply.text=if(id.isEmpty()) "" else "@$name 에게 답글  ×";input.hint=if(id.isEmpty()) "댓글을 입력하세요" else "답글을 입력하세요";send.contentDescription=if(id.isEmpty()) "댓글 전송" else "답글 전송" }
        fun render() {
            if(!active)return
            list.removeAllViews()
            val user=SocialStore.uid()
            val counts=likes.groupingBy { it.getString("commentId").orEmpty() }.eachCount()
            val myLikes=likes.filter { it.getString("uid")==user }.map { it.getString("commentId") }.toSet()
            val recent = compareByDescending<DocumentSnapshot> {
                it.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }.thenBy { it.id }
            val order = if (popular) compareByDescending<DocumentSnapshot> { counts[it.id] ?: 0 }.then(recent) else recent
            val visibleCount = comments.count { it.getBoolean("deleted") != true }
            if (commentsLoaded) onCountChanged(visibleCount)
            heading.text = if (commentsLoaded) "댓글 $visibleCount" else "댓글"
            status.visibility = if (commentsLoaded) View.GONE else View.VISIBLE
            sortMenu.text = if (popular) "인기순  ▾" else "최신순  ▾"
            val byId = comments.associateBy { it.id }
            fun add(doc:DocumentSnapshot, depth:Int, rootId: String) {
                val deleted=doc.getBoolean("deleted")==true
                val name=doc.getString("name")?:"회원"
                val highlighted = !deleted && doc.id == jumpTo
                val col = views.card(isReply = depth > 0, highlighted = highlighted)
                if (highlighted) col.tag = jumpTo
                if (!deleted) {
                    val created = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0
                    col.addView(LinearLayout(context).apply {
                        gravity = android.view.Gravity.CENTER_VERTICAL
                        val photo = profilePhoto.takeIf { user != null && user == profileUid && doc.getString("uid") == user }
                        addView(views.avatar(photo), LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(8) })
                        addView(views.author("$name  ·  ${relativeTime(created)}"), LinearLayout.LayoutParams(0, -2, 1f))
                        if (user != null && doc.getString("uid") == user) {
                            val more = views.icon(R.drawable.activity_more, "내 댓글 옵션")
                            more.setOnClickListener {
                                if (SocialStore.uid() == user) views.ownerMenu(more, doc, user)
                            }
                            addView(more, LinearLayout.LayoutParams(dp(48), dp(48)))
                        }
                    })
                }
                val target = byId[doc.getString("parentId")]?.getString("name")
                val body = when {
                    deleted -> "삭제된 댓글"
                    depth > 0 && !target.isNullOrBlank() -> "@$target  ${doc.getString("body").orEmpty()}"
                    else -> doc.getString("body").orEmpty()
                }
                col.addView(views.body(body))
                if(!deleted){
                    val actions=LinearLayout(context).apply{orientation=LinearLayout.HORIZONTAL}
                    val like=action().apply{text="${if(doc.id in myLikes) "♥" else "♡"} ${counts[doc.id]?:0}";setOnClickListener { val u=SocialStore.uid();if(u==null){toast("로그인 후 이용하세요.");return@setOnClickListener};isEnabled=false;SocialStore.toggleCommentLike(issueId,doc.id,u).addOnCompleteListener{isEnabled=true;if(!it.isSuccessful)toast("좋아요 저장 실패")}}}
                    actions.addView(like)
                    actions.addView(action().apply{text="답글";setOnClickListener{if(user==null)toast("로그인 후 이용하세요.")else{targetRoot = rootId; selectParent(doc.id,name);input.requestFocus(); context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.showSoftInput(input, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)}}})
                    col.addView(actions)
                }
                list.addView(col, LinearLayout.LayoutParams(-1, -2).apply { marginStart = dp(depth * 20); bottomMargin = dp(8) })
            }
            if (commentsLoaded && visibleCount == 0) list.addView(ui.label("첫 댓글을 남겨보세요.", 15f, R.color.app_muted))
            val threads = comments.groupBy { it.getString("parentId").orEmpty() }
            val roots = threads[""].orEmpty().sortedWith(order)
            val chronological = recent.reversed()
            val target = byId[jumpTo]?.takeUnless { it.getBoolean("deleted") == true }
            val targetThread = if (targetPending && target != null) {
                var ancestor: DocumentSnapshot = target
                val seen = mutableSetOf(target.id)
                while (true) {
                    val parentId = ancestor.getString("parentId").orEmpty()
                    if (parentId.isEmpty() || !seen.add(parentId)) break
                    ancestor = byId[parentId] ?: break
                }
                ancestor.id
            } else null
            val targetIndex = roots.indexOfFirst { it.id == targetThread }
            if (targetIndex >= rootLimit) rootLimit = targetIndex + 1
            fun showMore(label: String, indent: Int = 0, actionClick: () -> Unit) {
                list.addView(action().apply {
                    text = label
                    setOnClickListener { actionClick(); render() }
                }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(indent) })
            }
            roots.take(rootLimit).forEach { top ->
                val replies = ArrayList<DocumentSnapshot>()
                val visited = mutableSetOf(top.id)
                val queue = ArrayDeque(threads[top.id].orEmpty())
                while (queue.isNotEmpty()) {
                    val next = queue.removeFirst()
                    if (!visited.add(next.id)) continue
                    queue.addAll(threads[next.id].orEmpty())
                    if (next.getBoolean("deleted") != true) replies.add(next)
                }
                if (top.getBoolean("deleted") == true && replies.isEmpty()) return@forEach
                add(top, 0, top.id)
                val sortedReplies = replies.sortedWith(chronological)
                if (top.id == targetThread) {
                    val replyIndex = sortedReplies.indexOfFirst { it.id == jumpTo }
                    if (replyIndex >= 0) expanded[top.id] = maxOf(expanded[top.id] ?: 10, replyIndex + 1)
                }
                val limit = expanded[top.id]
                if (replies.isNotEmpty()) {
                    if (limit == null) showMore("답글 ${replies.size}개 보기", 20) { expanded[top.id] = 10 }
                    else {
                        showMore("답글 숨기기", 20) { expanded.remove(top.id) }
                        sortedReplies.take(limit).forEach { add(it, 1, top.id) }
                        if (replies.size > limit) showMore("답글 더 보기", 20) { expanded[top.id] = limit + 10 }
                    }
                }
            }
            if (roots.size > rootLimit) showMore("댓글 더 보기") { rootLimit += 20 }
            if (targetPending && (targetIndex >= 0 || serverConfirmed)) {
                targetPending = false
                onTargetReady(jumpTo?.let { list.findViewWithTag<View>(it) } ?: root)
            }
        }
        sortMenu.setOnClickListener {
            views.sortMenu(sortMenu, popular) { selected ->
                popular = selected
                render()
            }
        }
        reply.setOnClickListener{selectParent("","")}
        send.setOnClickListener{
            val user=SocialStore.uid();val body=input.text.toString().trim()
            if(user==null){toast("로그인 후 이용하세요.");return@setOnClickListener}
            if(body.isBlank()){toast("내용을 입력하세요.");return@setOnClickListener}
            val submittedRoot = targetRoot.takeIf { parent.isNotEmpty() }
            input.isEnabled=false;updateSend()
            SocialStore.addComment(issueId,user,body,parent).addOnCompleteListener{task->
                if (!active) return@addOnCompleteListener
                input.isEnabled=true;updateSend();if(task.isSuccessful){submittedRoot?.let { expanded.putIfAbsent(it, 10) };input.text.clear();selectParent("","");render()}else toast("댓글 등록 실패: ${task.exception?.localizedMessage.orEmpty()}")
            }
        }
        host.addView(root)
        val a = SocialStore.comments(issueId).addSnapshotListener(MetadataChanges.INCLUDE) { value, error ->
            if (error != null) {
                status.visibility = View.VISIBLE
                status.text = "댓글을 불러오지 못했어요. 연결 상태를 확인해 주세요."
                if (targetPending) {
                    targetPending = false
                    onTargetReady(root)
                }
            } else if (value != null) {
                serverConfirmed = !value.metadata.isFromCache
                commentsLoaded = true
                comments = value.documents
                render()
            }
        }
        val b=SocialStore.commentLikes(issueId).addSnapshotListener { value,error -> if(error==null){likes=value?.documents.orEmpty();render()} }
        val auth = MyApplication.auth
        val accountChanges = com.google.firebase.auth.FirebaseAuth.AuthStateListener {
            val uid = SocialStore.uid()
            if (uid != profileUid) {
                photoSubscription?.remove()
                profileUid = uid
                profilePhoto = null
                views.bindAvatar(composerAvatar, null)
                photoSubscription = uid?.let { currentUid ->
                    MyApplication.db
                        .collection("users").document(currentUid).addSnapshotListener { snapshot, error ->
                            if (!active || profileUid != currentUid || error != null) return@addSnapshotListener
                            profilePhoto = ProfilePhoto.decode(snapshot?.getBlob(ProfilePhoto.FIELD)?.toBytes())
                            views.bindAvatar(composerAvatar, profilePhoto)
                            render()
                        }
                }
            }
            render()
        }
        auth.addAuthStateListener(accountChanges)
        owner.lifecycle.addObserver(object : androidx.lifecycle.DefaultLifecycleObserver {
            override fun onDestroy(owner: androidx.lifecycle.LifecycleOwner) {
                active = false
                auth.removeAuthStateListener(accountChanges)
                photoSubscription?.remove()
                a.remove()
                b.remove()
            }
        })
    }
}
