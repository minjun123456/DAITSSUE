package com.lcw.daissue.home

import com.lcw.daissue.MyApplication
import com.lcw.daissue.paletteColor

import android.graphics.drawable.GradientDrawable
import android.widget.ImageView
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.graphics.drawable.Drawable
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.lcw.daissue.R
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

internal object NewsPhoto {
    private val urls = LruCache<String,List<String>>(100)
    private val workers = Executors.newFixedThreadPool(3)
    private val articleWorkers = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())
    private val pending = mutableMapOf<String, MutableList<(List<String>) -> Unit>>()

    enum class ImageStatus { FOUND, NOT_DECLARED, UNRESOLVED }
    data class ArticlePage(val body: String, val photos: List<String>, val headline: String, val imageStatus: ImageStatus)
    private val pages = LruCache<String, ArticlePage>(30)
    private val pendingArticles = mutableMapOf<String, MutableList<(ArticlePage?) -> Unit>>()

    private fun fetch(link: String) = Jsoup.connect(link).userAgent("Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36").header("Accept-Language", "ko-KR,ko;q=0.9,en-US;q=0.8").timeout(9000).maxBodySize(2_000_000).get()

    internal fun readPage(link: String, title: String): ArticlePage? {
        val doc = fetch(link)
        if (java.net.URI(doc.location()).host.equals("news.google.com", ignoreCase = true)) return null
        return parseArticle(doc, title)
    }

    fun loadArticle(links: List<String>, title: String, onLoaded: (ArticlePage?) -> Unit) {
        val candidates = links.map { if (it.startsWith("http://")) "https://" + it.removePrefix("http://") else it }.filter { it.startsWith("https://") || it.startsWith("http://") }.distinct()
        if (candidates.isEmpty()) {
            onLoaded(null)
            return
        }
        val key = title + "|" + candidates.joinToString("|")
        pages.get(key)?.let { onLoaded(it); return }
        pendingArticles[key]?.let { it.add(onLoaded); return }
        pendingArticles[key] = mutableListOf(onLoaded)
        articleWorkers.execute {
            var photoOnly: ArticlePage? = null
            val result = candidates.take(4).firstNotNullOfOrNull { link ->
                val page = runCatching {
                    readPage(link, title)
                }.getOrNull() ?: return@firstNotNullOfOrNull null
                if (page.photos.isNotEmpty() && photoOnly == null) photoOnly = page
                page.takeIf { it.body.isNotBlank() }
            } ?: photoOnly
            main.post {
                val body = result?.body?.trimEnd().orEmpty()
                if (result != null && result.imageStatus != ImageStatus.UNRESOLVED && body.isNotBlank() && !body.endsWith("…") && !body.endsWith("...")) {
                    pages.put(key, result)
                }
                pendingArticles.remove(key)?.forEach { it(result) }
            }
        }
    }

    const val primaryBodySelector = ".article_main .news_contents, #comp_news_article ._article_content, #cont_newstext, #news-content, .vcon[itemprop=articleBody] > .con, #article-view-content-div, .viewer > article, " +
        "#contentText.ec_cont, .bx_newsview .paragraph, #MRead_b #textinput, #articleText.view_editor, " +
        "#cnt_veiw .mo_smart, #newsView.edit-txt, #renewal2023 .article-text, #article-view-content-div .article-view-page, #articleBodyContents"
    const val bodySelector = "[itemprop=articleBody], #dic_area, #articleBody, #textBody, #news_body_area, #articleBodyArea, #article_body, " +
        "#article-view-content-div, #article-view-content, #articleBodyContents, #articeBody, #article_txt, " +
        "#articleContent, .article-body, .article_body, .article-content, .article_content, " +
        ".article_view, .article-view-content, .newsct_article, #cnt_veiw.news_txt"

    private val footerLines = setOf("독자들의 PICK", "관련 키워드", "관련 기사", "다른기사 보기",
        "메인화면", "후원하기 정기후원", "일반 후원")
    private fun cleanParagraphs(text: String) = text.lineSequence().map(String::trim)
        .takeWhile { it !in footerLines && !it.startsWith("The views expressed in this column/contribution") &&
            !it.startsWith("※ '당신의 제보가 뉴스가 됩니다'") }
        .filter { it.isNotBlank() && !it.startsWith("구글 검색 선호 출처로 추가") && !it.startsWith("Google 검색에서") }
        .joinToString("\n\n")

    private fun normalizedTitle(text: String) = text.lowercase().filter(Char::isLetterOrDigit)
    fun sourcesForTitle(articles: List<Map<*, *>>, title: String): List<Map<*, *>> {
        val lead = articles.firstOrNull { it["title"] == title } ?: articles.firstOrNull() ?: return emptyList()
        fun publisher(row: Map<*, *>) = when (val name = row["publisher"].toString().lowercase().removePrefix("www.")) {
            "mhn스포츠", "mhnse.com" -> "mhnse.com"
            else -> name
        }
        val leadTitle = lead["title"].toString()
        return listOf(lead) + articles.filter { row ->
            val candidate = row["title"].toString()
            val shorter = listOf(candidate, leadTitle).minBy { normalizedTitle(it).length }
            val longer = if (shorter == candidate) leadTitle else candidate
            row !== lead && publisher(row) == publisher(lead) &&
                (normalizedTitle(candidate) == normalizedTitle(leadTitle) ||
                    ((shorter.endsWith("...") || shorter.endsWith("…")) && normalizedTitle(shorter).length >= 16 &&
                        normalizedTitle(longer).startsWith(normalizedTitle(shorter))))
        }
    }

    private fun matchesTitle(expected: String, actual: String): Boolean {
        val a = normalizedTitle(expected)
        val b = normalizedTitle(actual)
        if (a.isBlank() || b.isBlank()) return false
        if (a == b || (minOf(a.length, b.length) >= 8 && (a.contains(b) || b.contains(a)))) return true
        val grams = a.windowed(3).toSet()
        return grams.size >= 5 && grams.count { b.contains(it) } >= grams.size * 0.65
    }

    internal fun parseArticle(doc: Document, title: String): ArticlePage? {
        val headlines = listOf(doc.selectFirst("meta[property=og:title]")?.attr("content").orEmpty(), doc.title()) +
            doc.select("article h1, h1").map { it.text() }
        if (headlines.none { matchesTitle(title, it) }) return null
        val primaryBody = doc.selectFirst(primaryBodySelector)
        val container = primaryBody ?: doc.selectFirst(bodySelector) ?: doc.select("article").singleOrNull()
        val structured = doc.select("script[type=application/ld+json]").firstNotNullOfOrNull { script ->
            runCatching { org.json.JSONTokener(script.data()).nextValue() }.getOrNull()?.let { findArticleBody(it, title) }
        }.orEmpty()
        val rendered = container?.clone()?.let { content ->
            content.select("script,style,nav,header,footer,aside,figure,figcaption,iframe,button,[aria-hidden=true],.news_contents > .tb,.ad,.advertisement,.related,.byline,.article_photo,.summury,.google,.google-preferred-source,[class*=preferred-source],[class*=preferred_source],[class*=related-article],[class*=related_article],[class*=article-keyword]").remove()
            content.select("br").forEach { it.replaceWith(org.jsoup.nodes.TextNode("\n")) }
            content.select("p,div,section,blockquote,h2,h3,li").forEach { it.prependChild(org.jsoup.nodes.TextNode("\n")); it.appendChild(org.jsoup.nodes.TextNode("\n")) }
            cleanParagraphs(content.wholeText())
        }.orEmpty()
        val body = if (rendered.isBlank() || rendered.endsWith("…") || rendered.endsWith("..."))
            cleanParagraphs(structured).ifBlank { rendered } else rendered
        val photos = imageUrls(doc)
        val status = when {
            photos.isNotEmpty() -> ImageStatus.FOUND
            container == null || body.isBlank() || container.selectFirst("picture,img,video") != null ||
                doc.selectFirst("meta[property=og:image],meta[name=twitter:image]") != null -> ImageStatus.UNRESOLVED
            else -> ImageStatus.NOT_DECLARED
        }
        val headline = headlines.first { matchesTitle(title, it) }
        return ArticlePage(body, photos, headline, status)
    }

    fun parseRendered(html: String, url: String, title: String, done: (ArticlePage?) -> Unit) {
        articleWorkers.execute {
            val page = runCatching { parseArticle(Jsoup.parse(html, url), title) }.getOrNull()
            main.post { done(page) }
        }
    }

    private fun findArticleBody(value: Any, title: String): String? = when (value) {
        is JSONObject -> value.optString("articleBody").takeIf { it.isNotBlank() && matchesTitle(title, value.optString("headline")) }?.let {
            if (it.contains("<p", ignoreCase = true) || it.contains("<br", ignoreCase = true)) {
                Jsoup.parseBodyFragment(it).wholeText().trim()
            } else it.trim()
        } ?: value.optJSONArray("@graph")?.let { findArticleBody(it, title) }
        is JSONArray -> (0 until value.length()).firstNotNullOfOrNull { index ->
            value.opt(index)?.let { findArticleBody(it, title) }
        }
        else -> null
    }

    private fun imageUrls(doc: Document): List<String> {
        val metadata = doc.select("meta[property=og:image],meta[property=og:image:secure_url],meta[name=twitter:image],link[rel=image_src]")
            .map { it.absUrl(if (it.tagName() == "link") "href" else "content") }
        val container = doc.selectFirst(primaryBodySelector) ?: doc.selectFirst(bodySelector) ?: doc.select("article").singleOrNull()
        val embedded = container?.select("img, picture source")?.filterNot {
            it.closest("aside,nav,footer,.related,.advertisement,.ad") != null
        }?.mapNotNull(::imageUrl).orEmpty()
        return (embedded + metadata).map { if (it.startsWith("http://")) it.replaceFirst("http://", "https://") else it }.filter {
            it.startsWith("https://") && !Regex("logo|placeholder|blank|favicon|spacer", RegexOption.IGNORE_CASE)
                .containsMatchIn(it.substringBefore('?').substringAfterLast('/'))
        }.distinct().take(6)
    }

    private fun imageUrl(image: Element): String? {
        if (image.attr("width").toIntOrNull()?.let { it < 80 } == true ||
            image.attr("height").toIntOrNull()?.let { it < 60 } == true) return null
        return listOf("data-src", "data-original", "data-lazy-src", "src")
            .firstNotNullOfOrNull { image.absUrl(it).takeIf { url -> url.startsWith("https://") || url.startsWith("http://") } }
            ?: image.attr("srcset").substringBefore(',').trim().substringBefore(' ')
                .takeIf { it.isNotBlank() }
                ?.let { runCatching { java.net.URI(image.baseUri()).resolve(it).toString() }.getOrNull() }
    }

    fun showArticlePhoto(view: ImageView, urls: List<String>, hideUntilReady: Boolean = false, fitImage: Boolean = false, onFailure: () -> Unit = {}) {
        val loader = Glide.with(view)
        loader.clear(view)
        if (urls.isEmpty()) {
            view.visibility = android.view.View.GONE
            return
        }
        view.contentDescription = "기사 사진"
        view.visibility = if (hideUntilReady) android.view.View.INVISIBLE else android.view.View.VISIBLE
        view.background = GradientDrawable().apply {
            setColor(view.context.paletteColor(R.color.app_accent_soft))
            cornerRadius = 12 * view.resources.displayMetrics.density
        }
        view.clipToOutline = true
        view.scaleType = if (fitImage) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
        val request = urls.asReversed().mapIndexed { index, url ->
            val image = loader.load(url).let { if (fitImage) it.fitCenter() else it.centerCrop() }
            if (index == 0) image.listener(object : RequestListener<Drawable> {
                override fun onLoadFailed(e: GlideException?, model: Any?, target: Target<Drawable>, first: Boolean): Boolean {
                    view.visibility = android.view.View.GONE
                    onFailure()
                    return false
                }
                override fun onResourceReady(resource: Drawable, model: Any, target: Target<Drawable>?,
                    dataSource: DataSource, first: Boolean): Boolean {
                    view.visibility = android.view.View.VISIBLE
                    return false
                }
            }) else image
        }
            .reduce { fallback, primary -> primary.error(fallback) }
        request.into(view)
    }

    fun rememberPhoto(issueId: String, title: String, photos: List<String>) {
        if (photos.isEmpty()) return
        val key = issueId + "|" + title
        urls.put(key, photos)
        pending.remove(key)?.forEach { it(photos) }
    }

    fun clearThumbnail(view: ImageView) {
        view.tag = null
        Glide.with(view.context.applicationContext).clear(view)
    }

    fun bind(view: ImageView, id: String, title: String, data: Map<String, Any>? = null) {
        val key = id + "|" + title
        val bindingToken = Any()
        view.tag = bindingToken
        view.visibility = android.view.View.VISIBLE
        val loader = Glide.with(view.context.applicationContext)
        loader.clear(view)
        view.background = GradientDrawable().apply {
            setColor(view.context.paletteColor(R.color.app_accent_soft))
            cornerRadius = 12 * view.resources.displayMetrics.density
        }
        view.clipToOutline = true
        view.scaleType = ImageView.ScaleType.FIT_CENTER
        view.setImageDrawable(null)
        view.contentDescription = null
        fun display(photos: List<String>) {
            val owner = generateSequence(view.context) { context ->
                (context as? android.content.ContextWrapper)?.baseContext?.takeUnless { it === context }
            }.filterIsInstance<android.app.Activity>().firstOrNull()
            if (view.tag === bindingToken && owner?.isDestroyed != true && owner?.isFinishing != true) {
                showArticlePhoto(view, photos) { urls.remove(key) }
            }
        }
        urls.get(key)?.let { display(it); return }
        pending[key]?.let { it.add(::display); return }
        pending[key] = mutableListOf(::display)
        fun finish(photos: List<String>) {
            if (photos.isNotEmpty() && urls.get(key) == null) urls.put(key, photos)
            val best = urls.get(key) ?: photos
            pending.remove(key)?.forEach { it(best) }
        }
        fun resolve(doc: Map<String, Any>?) {
            val articles = (doc?.get("articles") as? List<*>)?.filterIsInstance<Map<*,*>>().orEmpty()
            val editions = sourcesForTitle(articles, title)
            val verified = editions.firstOrNull()?.get("image_url") as? String
            if (verified != null && verified.startsWith("https://")) { finish(listOf(verified)); return }
            val links = editions.flatMap { article -> listOfNotNull(article["originallink"] as? String, article["url"] as? String, article["link"] as? String) }
                .filter { (it.startsWith("https://") || it.startsWith("http://")) && !it.startsWith("https://news.google.com/") }.map { if (it.startsWith("http://")) "https://" + it.removePrefix("http://") else it }.distinct().take(2)
            workers.execute {
                val url = links.firstNotNullOfOrNull { page ->
                    runCatching {
                        readPage(page, title)?.photos?.takeIf { it.isNotEmpty() }
                    }.getOrNull()
                }.orEmpty()
                main.post { finish(url) }
            }
        }
        if (data != null) resolve(data)
        else MyApplication.db.collection("issues").document(id).get()
            .addOnSuccessListener { resolve(it.data) }.addOnFailureListener { finish(emptyList()) }
    }
}

