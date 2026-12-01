package com.lcw.daissue.home

import android.content.Context
import org.json.JSONObject

data class NewsTagNode(
    val name: String, val path: String, val keywords: List<String> = emptyList(), val supplemental: Boolean = false
)
data class NewsGroupNode(val name: String, val path: String, val tags: List<NewsTagNode>, val keywords: List<String> = emptyList())
data class NewsCategoryNode(val name: String, val path: String, val groups: List<NewsGroupNode>)

object NewsCategoryCatalog {
    private var cached: List<NewsCategoryNode>? = null

    private fun keywords(node: JSONObject): List<String> {
        val array = node.optJSONArray("keywords") ?: return emptyList()
        return (0 until array.length()).map { array.getString(it) }
    }

    private fun matcher(title: String, description: String): (List<String>) -> Boolean {
        val text = "$title ${description.take(200)}"
        return { words ->
            words.any { word ->
                if (word.isBlank()) false
                else if (word.any { it in 'a'..'z' || it in 'A'..'Z' })
                    Regex("(?<![A-Za-z0-9])" + Regex.escape(word) + "(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)
                        .containsMatchIn(text)
                else text.contains(word)
            }
        }
    }

    fun addSupplementalTags(
        categories: List<NewsCategoryNode>, category: String, title: String, description: String,
        paths: Set<String>
    ): Set<String> {
        val matches = matcher(title, description)
        return buildSet {
            addAll(paths)
            categories.filter { it.path == category || it.path in paths }.forEach { major ->
                major.groups.forEach { group ->
                    group.tags.filter { it.supplemental && it.path !in paths && matches(it.keywords) }
                        .forEach { tag ->
                            add(group.path)
                            add(tag.path)
                        }
                }
            }
        }
    }

    fun classify(categories: List<NewsCategoryNode>, category: String, title: String, description: String): Set<String> {
        val matches = matcher(title, description)
        val paths = mutableSetOf<String>()
        categories.forEach { major ->
            major.groups.forEach { group ->
                val tags = group.tags.filter { !it.supplemental && matches(it.keywords) }
                if (tags.isNotEmpty() || matches(group.keywords)) {
                    paths.add(major.path)
                    paths.add(group.path)
                    paths.addAll(tags.map { it.path })
                }
            }
        }
        if (paths.isEmpty()) paths.add(category)
        return addSupplementalTags(categories, category, title, description, paths)
    }

    fun load(context: Context): List<NewsCategoryNode> {
        cached?.let { return it }
        val json = context.assets.open("category_catalog.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val categories = JSONObject(json).getJSONArray("categories")
        val result = (0 until categories.length()).map { categoryIndex ->
            val category = categories.getJSONObject(categoryIndex)
            val major = category.getString("name")
            val groups = category.getJSONArray("groups")
            NewsCategoryNode(major, major, (0 until groups.length()).map { groupIndex ->
                val group = groups.getJSONObject(groupIndex)
                val middle = group.getString("name")
                val groupPath = "$major/$middle"
                val tags = group.getJSONArray("tags")
                NewsGroupNode(middle, groupPath, (0 until tags.length()).map { tagIndex ->
                    val tag = tags.getJSONObject(tagIndex)
                    val small = tag.getString("name")
                    NewsTagNode(small, "$groupPath/$small", keywords(tag), tag.optBoolean("supplemental"))
                }, keywords(group))
            })
        }
        cached = result
        return result
    }
}
