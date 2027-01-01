package com.jiminy13.footarchives

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import org.json.JSONObject
import org.jsoup.Jsoup

class FootArchivesProvider : MainAPI() {
    override var mainUrl = "https://www.footarchives.com"
    override var name = "FootArchives"
    override val hasMainPage = true
    override var lang = "ar"
    override val supportedTypes = setOf(TvType.Live, TvType.Others)

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val pageSize = 30
        val startIndex = ((page - 1) * pageSize) + 1
        val feedUrl = "$mainUrl/feeds/posts/default?alt=json&max-results=$pageSize&start-index=$startIndex"

        val response = app.get(feedUrl, referer = mainUrl).text
        val root = JSONObject(response)
        val entries = root.optJSONObject("feed")?.optJSONArray("entry")

        val items = mutableListOf<SearchResponse>()
        if (entries != null) {
            for (i in 0 until entries.length()) {
                val entry = entries.optJSONObject(i) ?: continue
                val title = entry.optJSONObject("title")?.optString("\$t")?.trim().orEmpty()
                if (title.isBlank()) continue

                val links = entry.optJSONArray("link")
                var postUrl = ""
                if (links != null) {
                    for (j in 0 until links.length()) {
                        val linkObj = links.optJSONObject(j) ?: continue
                        if (linkObj.optString("rel") == "alternate") {
                            postUrl = linkObj.optString("href").trim()
                            break
                        }
                    }
                }
                if (postUrl.isBlank()) continue

                val thumb = entry.optJSONObject("media\$thumbnail")
                    ?.optString("url")
                    ?.replace("s72-c", "s640")
                    ?.ifBlank { null }

                items.add(
                    newMovieSearchResponse(title, postUrl, TvType.Others) {
                        posterUrl = thumb
                    }
                )
            }
        }

        val hasNext = items.size >= pageSize
        return newHomePageResponse(
            list = listOf(HomePageList("آخر المباريات", items)),
            hasNext = hasNext
        )
    }

    override suspend fun load(url: String): LoadResponse {
        val cleanUrl = if (url.contains("?")) url else "$url?m=1"
        val doc = Jsoup.parse(app.get(cleanUrl, referer = mainUrl).text)

        val title = doc.selectFirst("h1.post-title, h1, .entry-title, title")
            ?.text()
            ?.trim()
            ?.ifBlank { "مباراة" }
            ?: "مباراة"

        val poster = doc.selectFirst("meta[property=og:image]")
            ?.attr("content")
            ?.ifBlank { null }

        val plot = doc.selectFirst("meta[name=description], meta[property=og:description]")
            ?.attr("content")
            ?.trim()
            ?.ifBlank { null }

        return newMovieLoadResponse(title, cleanUrl, TvType.Others, cleanUrl) {
            posterUrl = poster
            this.plot = plot
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val doc = Jsoup.parse(app.get(data, referer = mainUrl).text)
        val candidates = linkedSetOf<String>()

        doc.select("iframe[src], iframe[data-src], video source[src], source[src], a[href]")
            .forEach { el ->
                val raw = el.attr("abs:src")
                    .ifBlank { el.attr("data-src") }
                    .ifBlank { el.attr("abs:href") }
                    .trim()

                if (raw.isBlank()) return@forEach
                val lower = raw.lowercase()
                val isBlockedAd = lower.contains("adcash") ||
                    lower.contains("doubleclick") ||
                    lower.contains("googlesyndication") ||
                    lower.contains("facebook.com") ||
                    lower.contains("twitter.com") ||
                    lower.contains("t.me") ||
                    lower.contains("whatsapp.com")

                if (isBlockedAd) return@forEach

                val isMediaCandidate = lower.contains(".m3u8") ||
                    lower.contains(".mp4") ||
                    el.tagName() == "iframe" ||
                    el.tagName() == "source"

                if (isMediaCandidate) {
                    candidates.add(raw)
                }
            }

        var emitted = false
        candidates.forEachIndexed { index, link ->
            val lower = link.lowercase()
            when {
                lower.contains(".m3u8") -> {
                    callback.invoke(
                        newExtractorLink(
                            source = name,
                            name = "$name - M3U8 ${index + 1}",
                            url = link,
                            type = ExtractorLinkType.M3U8
                        ) {
                            referer = data
                            quality = Qualities.Unknown.value
                        }
                    )
                    emitted = true
                }
                lower.contains(".mp4") -> {
                    callback.invoke(
                        newExtractorLink(
                            source = name,
                            name = "$name - MP4 ${index + 1}",
                            url = link,
                            type = ExtractorLinkType.VIDEO
                        ) {
                            referer = data
                            quality = Qualities.P720.value
                        }
                    )
                    emitted = true
                }
                else -> {
                    val loaded = loadExtractor(link, data, subtitleCallback, callback)
                    if (loaded) emitted = true
                }
            }
        }

        return emitted
    }
}
