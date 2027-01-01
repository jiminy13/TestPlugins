package com.example

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import org.jsoup.Jsoup
import java.net.URLEncoder

class UkDevilzProvider : MainAPI() {
    override var mainUrl = "https://ukdevilz.com"
    override var name = "UkDevilz"
    override val hasMainPage = true
    override var lang = "en"
    override val supportedTypes = setOf(TvType.Others)

    override val mainPage = mainPageOf(
        "$mainUrl/" to "Latest"
    )

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val url = if (page <= 1) request.data else "${request.data}?page=$page"
        val html = runCatching { app.get(url, referer = mainUrl).text }.getOrDefault("")
        val doc = Jsoup.parse(html)

        val items = doc.select("a[href]").mapNotNull { el ->
            val href = fixUrlNull(el.attr("href")) ?: return@mapNotNull null
            val title = el.attr("title").ifBlank { el.text() }.trim()
            if (title.isBlank()) return@mapNotNull null
            newMovieSearchResponse(title, href, TvType.Others)
        }.distinctBy { it.url }.take(30)

        return newHomePageResponse(request.name, items)
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val html = runCatching { app.get("$mainUrl/search?q=$q", referer = mainUrl).text }.getOrDefault("")
        val doc = Jsoup.parse(html)

        return doc.select("a[href]").mapNotNull { el ->
            val href = fixUrlNull(el.attr("href")) ?: return@mapNotNull null
            val title = el.attr("title").ifBlank { el.text() }.trim()
            if (title.isBlank()) return@mapNotNull null
            newMovieSearchResponse(title, href, TvType.Others)
        }.distinctBy { it.url }.take(30)
    }

    override suspend fun load(url: String): LoadResponse {
        val fixed = fixUrl(url)
        val html = runCatching { app.get(fixed, referer = mainUrl).text }.getOrDefault("")
        val doc = Jsoup.parse(html)
        val title = doc.selectFirst("h1, meta[property=og:title]")
            ?.let { it.attr("content").ifBlank { it.text() } }
            ?.trim()
            ?.ifBlank { "UkDevilz" }
            ?: "UkDevilz"

        return newMovieLoadResponse(title, fixed, TvType.Others, fixed)
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val html = runCatching { app.get(data, referer = mainUrl).text }.getOrDefault("")
        if (html.isBlank()) return false

        val doc = Jsoup.parse(html)
        var found = false

        doc.select("iframe[src]").forEach { iframe ->
            val src = fixUrlNull(iframe.attr("src")) ?: return@forEach
            val loaded = runCatching {
                loadExtractor(src, data, subtitleCallback, callback)
            }.getOrDefault(false)
            if (loaded) found = true
        }

        return found
    }
}
