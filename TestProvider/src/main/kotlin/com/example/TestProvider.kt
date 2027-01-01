package com.example

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*

class TestProvider : MainAPI() {
    override var name = "تجربة المباريات"
    override var mainUrl = "https://test-streams.mux.dev"
    override var lang = "ar"
    override val hasMainPage = true
    override val supportedTypes = setOf(TvType.Movie)

    // title to video URL (open test stream)
    private val videos = listOf(
        "مباراة تجريبية" to "$mainUrl/x36xhzz/x36xhzz.m3u8"
    )

    private fun item(v: Pair<String, String>) =
        newMovieSearchResponse(v.first, v.second, TvType.Movie)

    override suspend fun getMainPage(page: Int, request: MainPageRequest) =
        newHomePageResponse("تجربة", videos.map { item(it) }, false)

    override suspend fun search(query: String): List<SearchResponse> =
        videos.filter { it.first.contains(query, ignoreCase = true) }.map { item(it) }

    override suspend fun load(url: String): LoadResponse {
        val title = videos.firstOrNull { it.second == url }?.first ?: name
        return newMovieLoadResponse(title, url, TvType.Movie, url)
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        callback(newExtractorLink(name, name, data, ExtractorLinkType.M3U8))
        return true
    }
}
