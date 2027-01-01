package com.example

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URLEncoder

class UkDevilzProvider : MainAPI() {
    override var mainUrl = "https://ukdevilz.com"
    override var name = "UkDevilz"
    override val hasMainPage = true
    override var lang = "en"
    override val supportedTypes = setOf(TvType.Others)

    override val mainPage = mainPageOf(
        "$mainUrl/" to "Latest",
        "$mainUrl/trending" to "Trending",
        "$mainUrl/categories" to "Categories"
    )

    private fun Element.toCard(): SearchResponse? {
        val link = selectFirst("a[href]") ?: return null
        val href = fixUrlNull(link.attr("href")) ?: return null
        val title = link.attr("title")
            .ifBlank { selectFirst(".title, h2, h3")?.text() ?: text() }
            .trim()
        if (title.isBlank()) return null

        val img = selectFirst("img")
        val poster = fixUrlNull(
            img?.attr("data-src")
                ?.ifBlank { img.attr("data-original") }
                ?.ifBlank { img.attr("src") }
        )

        return newMovieSearchResponse(title, href, TvType.Others) {
            posterUrl = poster
        }
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val sep = if (request.data.contains("?")) "&" else "?"
        val url = if (page <= 1) request.data else "${request.data}${sep}page=$page"
        val html = runCatching { app.get(url, referer = mainUrl).text }.getOrDefault("")
        val doc = Jsoup.parse(html)

        val items = doc.select("div.video-item, div.item, article, .video-card, a[href]")
            .mapNotNull { it.toCard() }
            .distinctBy { it.url }
            .take(40)

        return newHomePageResponse(
            list = listOf(HomePageList(request.name, items)),
            hasNext = items.isNotEmpty()
        )
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        if (q.isBlank()) return emptyList()
        val html = runCatching { app.get("$mainUrl/search?q=$q", referer = mainUrl).text }.getOrDefault("")
        val doc = Jsoup.parse(html)

        return doc.select("div.video-item, div.item, article, .video-card, a[href]")
            .mapNotNull { it.toCard() }
            .distinctBy { it.url }
            .take(40)
    }

    override suspend fun load(url: String): LoadResponse {
        val fixed = fixUrl(url)
        val html = runCatching { app.get(fixed, referer = mainUrl).text }.getOrDefault("")
        val doc = Jsoup.parse(html)

        val title = doc.selectFirst("h1, .video-title, meta[property=og:title]")
            ?.let { it.attr("content").ifBlank { it.text() } }
            ?.trim()
            ?.ifBlank { "UkDevilz" }
            ?: "UkDevilz"

        val poster = fixUrlNull(
            doc.selectFirst("meta[property=og:image]")?.attr("content")
                ?: doc.selectFirst("video")?.attr("poster")
        )

        return newMovieLoadResponse(title, fixed, TvType.Others, fixed) {
            posterUrl = poster
        }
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
        val links = linkedSetOf<String>()

        doc.select("iframe[src], video[src], video source[src], source[src]").forEach { el ->
            val src = fixUrlNull(el.attr("src").ifBlank { el.attr("data-src") }) ?: return@forEach
            links.add(src)
        }

        Regex("""https?://[^\s"'<>\\]+\.(?:m3u8|mp4)(?:\?[^\s"'<>\\]*)?""", RegexOption.IGNORE_CASE)
            .findAll(html)
            .map { it.value.replace("\\/", "/") }
            .take(5)
            .forEach { links.add(it) }

        var emitted = false
        var idx = 1

        for (u in links) {
            val lower = u.lowercase()
            when {
                lower.contains(".m3u8") -> {
                    callback.invoke(
                        newExtractorLink(
                            source = name,
                            name = "$name - سيرفر $idx (HLS)",
                            url = u,
                            type = ExtractorLinkType.M3U8
                        ) {
                            referer = data
                            quality = Qualities.Unknown.value
                        }
                    )
                    emitted = true
                    idx++
                }
                lower.contains(".mp4") -> {
                    callback.invoke(
                        newExtractorLink(
                            source = name,
                            name = "$name - سيرفر $idx (MP4)",
                            url = u,
                            type = ExtractorLinkType.VIDEO
                        ) {
                            referer = data
                            quality = Qualities.P720.value
                        }
                    )
                    emitted = true
                    idx++
                }
                else -> {
                    val ok = runCatching { loadExtractor(u, data, subtitleCallback, callback) }.getOrDefault(false)
                    if (ok) {
                        emitted = true
                        idx++
                    }
                }
            }
        }
        return emitted
    }
}
