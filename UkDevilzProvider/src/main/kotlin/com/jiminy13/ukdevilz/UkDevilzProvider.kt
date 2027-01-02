package com.jiminy13.ukdevilz

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.ExtractorLink

class UkDevilzProvider : MainAPI() {
    override var mainUrl = "https://ukdevilz.com"
    override var name = "UKDevilz"
    override val hasMainPage = true
    override var lang = "en"
    override val supportedTypes = setOf(TvType.Movie, TvType.TvSeries)

    override val mainPage = mainPageOf(
        "$mainUrl/" to "Latest Episodes",
        "$mainUrl/movies" to "Movies",
        "$mainUrl/tv" to "TV Shows"
    )

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val doc = app.get(request.data).document
        val items = doc.select("a[href*='/movie'], a[href*='/tv'], article").mapNotNull { el ->
            val href = fixUrlNull(el.attr("href")) ?: return@mapNotNull null
            val title = el.attr("title").ifBlank { el.selectFirst("h2,h3,.title")?.text() }?.trim()
                ?: return@mapNotNull null
            val poster = fixUrlNull(el.selectFirst("img")?.attr("src"))
            newMovieSearchResponse(title, href, TvType.Movie) { posterUrl = poster }
        }
        return newHomePageResponse(request.name, items)
    }

    override suspend fun search(query: String): List<SearchResponse> = emptyList()

    override suspend fun load(url: String): LoadResponse? {
        val doc = app.get(url).document
        val title = doc.selectFirst("h1")?.text()?.trim() ?: return null
        val poster = fixUrlNull(doc.selectFirst("meta[property=og:image]")?.attr("content"))
        return newMovieLoadResponse(title, url, TvType.Movie, url) { posterUrl = poster }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean = false
}
