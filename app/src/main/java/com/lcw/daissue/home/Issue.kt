package com.lcw.daissue.home

data class Issue(
    val id: String,
    val title: String,
    val description: String,
    val category: String,
    val rank: Int,
    val score: Double,
    val articleCount: Int,
    val publishers: List<String> = emptyList(),
    val naverCount: Int = 0,
    val googleCount: Int = 0,
    val tagPaths: Set<String> = emptySet(),
    val scoreParts: Map<String, Double> = emptyMap(),
    val publisherStats: Map<String, Map<String, Int>> = emptyMap(),
    val movement: String = "—"
)
