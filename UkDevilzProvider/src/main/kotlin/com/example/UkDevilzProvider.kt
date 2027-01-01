package com.example

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import java.net.URLEncoder
import org.jsoup.nodes.Element

class UkDevilzProvider : MainAPI() {
    override var mainUrl = "https://ukdevilz.com"
    override var name = "UkDevilz"
    override val hasMainPage = true
    override var lang = "en"
    override val supportedTypes = setOf(
        TvType.Movie,
        TvType.TvSeries,
        TvType.Live,
        TvType.Others
    )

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
            this.posterUrl = poster
        }
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val sep = if (request.data.contains("?")) "&" else "?"
        val url = if (page <= 1) request.data else "${request.data}${sep}page=$page"
        val doc = app.get(url, referer = mainUrl).document

        val items = doc.select("div.video-item, div.item, article, .video-card")
            .mapNotNull { it.toCard() }
            .distinctBy { it.url }

        return newHomePageResponse(request.name, items, hasNext = items.isNotEmpty())
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val q = URLEncoder.encode(query, "UTF-8")
        val doc = app.get("$mainUrl/search?q=$q", referer = mainUrl).document

        return doc.select("div.video-item, div.item, article, .video-card")
            .mapNotNull { it.toCard() }
            .distinctBy { it.url }
    }

    override suspend fun load(url: String): LoadResponse {
        val fixed = fixUrl(url)
        val doc = app.get(fixed, referer = mainUrl).document

        val title = doc.selectFirst("h1, .video-title, meta[property=og:title]")
            ?.let { it.attr("content").ifBlank { it.text() } }
            ?.trim()
            ?.ifBlank { "Video" }
            ?: "Video"

        val poster = fixUrlNull(
            doc.selectFirst("meta[property=og:image]")?.attr("content")
                ?: doc.selectFirst("video")?.attr("poster")
        )

        val plot = doc.selectFirst("meta[name=description], meta[property=og:description], .description")
            ?.let { it.attr("content").ifBlank { it.text() } }
            ?.trim()

        return newMovieLoadResponse(title, fixed, TvType.Others, fixed) {
            this.posterUrl = poster
            this.plot = plot
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val doc = app.get(data, referer = mainUrl).document
        var found = false

        doc.select("iframe[src]").forEach { iframe ->
            val src = fixUrlNull(iframe.attr("src")) ?: return@forEach
            loadExtractor(src, data, subtitleCallback, callback)
            found = true
        }

        doc.select("video, video source, source[src]").forEach { el ->
            val src = fixUrlNull(el.attr("src").ifBlank { el.attr("data-src") }) ?: return@forEach
            val isM3u8 = src.contains(".m3u8", ignoreCase = true)
            callback.invoke(
                newExtractorLink(
                    source = name,
                    name = if (isM3u8) "$name HLS" else name,
                    url = src,
                    type = if (isM3u8) ExtractorLinkType.M3U8 else ExtractorLinkType.VIDEO
                ) {
                    this.referer = data
                    this.quality = Qualities.Unknown.value
                }
            )
            found = true
        }

        if (!found) {
            val regex = Regex("""https?://[^\s"'<>\\]+\.(?:m3u8|mp4)(?:\?[^\s"'<>\\]*)?""", RegexOption.IGNORE_CASE)
            regex.findAll(doc.html()).map { it.value }.distinct().take(5).forEach { mediaUrl ->
                val isM3u8 = mediaUrl.contains(".m3u8", ignoreCase = true)
                callback.invoke(
                    newExtractorLink(
                        source = name,
                        name = if (isM3u8) "$name HLS" else "$name MP4",
                        url = mediaUrl,
                        type = if (isM3u8) ExtractorLinkType.M3U8 else ExtractorLinkType.VIDEO
                    ) {
                        this.referer = data
                        this.quality = Qualities.Unknown.value
                    }
                )
                found = true
            }
        }

        return found
    }
}
