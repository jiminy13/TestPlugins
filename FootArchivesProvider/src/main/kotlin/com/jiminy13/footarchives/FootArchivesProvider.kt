package com.jiminy13.footarchives

import android.util.Base64
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URLEncoder

class FootArchivesProvider : MainAPI() {
    override var mainUrl = "https://www.footarchives.com"
    override var name = "FootArchives"
    override val hasMainPage = true
    override var lang = "ar"
    override val supportedTypes = setOf(TvType.Live, TvType.Others)

    private fun parseFeedEntries(jsonText: String): List<SearchResponse> {
        val root = JSONObject(jsonText)
        val entries = root.optJSONObject("feed")?.optJSONArray("entry") ?: return emptyList()
        val items = mutableListOf<SearchResponse>()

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
        return items
    }

    private fun normalizeArabic(text: String): String {
        return text.lowercase()
            .replace(Regex("[إأآا]"), "ا")
            .replace("ى", "ي")
            .replace("ة", "ه")
            .replace(Regex("[\\u064B-\\u065F]"), "")
            .trim()
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val pageSize = 30
        val startIndex = ((page - 1) * pageSize) + 1
        val feedUrl = "$mainUrl/feeds/posts/default?alt=json&max-results=$pageSize&start-index=$startIndex"

        val response = app.get(feedUrl, referer = mainUrl).text
        val items = parseFeedEntries(response)

        return newHomePageResponse(
            list = listOf(HomePageList("آخر المباريات", items)),
            hasNext = items.size >= pageSize
        )
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return emptyList()

        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
        val searchUrl = "$mainUrl/feeds/posts/default?alt=json&q=$encoded&max-results=40"
        val directResults = runCatching {
            parseFeedEntries(app.get(searchUrl, referer = mainUrl).text)
        }.getOrDefault(emptyList())

        if (directResults.isNotEmpty()) return directResults

        // احتياط في حال لم تطابق Blogger الهمزات أو التاء المربوطة
        val fallbackUrl = "$mainUrl/feeds/posts/default?alt=json&max-results=150"
        val allPosts = runCatching {
            parseFeedEntries(app.get(fallbackUrl, referer = mainUrl).text)
        }.getOrDefault(emptyList())

        val normQuery = normalizeArabic(cleanQuery)
        return allPosts.filter { normalizeArabic(it.name).contains(normQuery) }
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

    private fun isBlockedUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("adcash") ||
            lower.contains("doubleclick") ||
            lower.contains("googlesyndication") ||
            lower.contains("googletagmanager") ||
            lower.contains("facebook.com") ||
            lower.contains("twitter.com") ||
            lower.contains("x.com/intent") ||
            lower.contains("t.me") ||
            lower.contains("whatsapp.com") ||
            lower.contains("ko-fi.com")
    }

    private fun decodeBase64Urls(rawHtml: String): List<String> {
        val decodedUrls = mutableListOf<String>()
        val atobRegex = Regex("""atob\(\s*['"]([A-Za-z0-9+/=]{16,})['"]\s*\)""")
        atobRegex.findAll(rawHtml).forEach { match ->
            val b64 = match.groupValues[1]
            runCatching {
                val decoded = String(Base64.decode(b64, Base64.DEFAULT)).trim()
                if (decoded.startsWith("http")) decodedUrls.add(decoded)
            }
        }
        return decodedUrls
    }

    private fun detectHalfLabel(contextText: String): String {
        val norm = normalizeArabic(contextText)
        return when {
            norm.contains("الشوط الاول") || norm.contains("1st half") || norm.contains("half 1") -> "الشوط الأول"
            norm.contains("الشوط الثاني") || norm.contains("2nd half") || norm.contains("half 2") -> "الشوط الثاني"
            else -> ""
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val pagesToCheck = linkedSetOf(
            data,
            data.replace("?m=1", "").let { if (it.contains("?")) it else "$it?m=0" }
        )

        val candidates = linkedMapOf<String, String>() // url -> label

        for (pageUrl in pagesToCheck) {
            val html = runCatching { app.get(pageUrl, referer = mainUrl).text }.getOrDefault("")
            if (html.isBlank()) continue

            val doc = Jsoup.parse(html)

            // 1. عناصر HTML والسمات الشائعة للأشواط والمشغلات
            val attrs = listOf("src", "data-src", "data-url", "data-link", "data-iframe", "data-embed", "href")
            doc.select("iframe, video, source, a, button, div, span").forEach { el ->
                val parentContext = listOfNotNull(
                    el.text(),
                    el.attr("data-label"),
                    el.attr("title"),
                    el.parent()?.text()
                ).joinToString(" ")
                val halfLabel = detectHalfLabel(parentContext)

                attrs.forEach { attr ->
                    val valStr = el.attr(attr).trim()
                    if (valStr.startsWith("http") && !isBlockedUrl(valStr)) {
                        val lower = valStr.lowercase()
                        val looksLikeMedia = lower.contains(".m3u8") ||
                            lower.contains(".mp4") ||
                            el.tagName() == "iframe" ||
                            el.tagName() == "source" ||
                            lower.contains("dailymotion") ||
                            lower.contains("ok.ru") ||
                            lower.contains("vk.com") ||
                            lower.contains("rumble") ||
                            lower.contains("embed") ||
                            lower.contains("player")
                        if (looksLikeMedia) {
                            candidates.putIfAbsent(valStr, halfLabel)
                        }
                    }
                }

                // فحص روابط داخل onclick
                val onclick = el.attr("onclick")
                if (onclick.isNotBlank()) {
                    Regex("""https?://[^\s"'<>()]+""").findAll(onclick).forEach { m ->
                        val u = m.value.trimEnd(',', ';')
                        if (!isBlockedUrl(u)) candidates.putIfAbsent(u, halfLabel)
                    }
                }
            }

            // 2. روابط مباشرة داخل scripts أو HTML الخام
            Regex("""https?://[^\s"'<>()\\]+(?:\.m3u8|\.mp4|embed|player|dailymotion|ok\.ru|rumble)[^\s"'<>()\\]*""", RegexOption.IGNORE_CASE)
                .findAll(html)
                .forEach { m ->
                    val u = m.value.replace("\\/", "/").trimEnd(',', ';')
                    if (!isBlockedUrl(u)) candidates.putIfAbsent(u, "")
                }

            // 3. روابط مشفرة بـ Base64 داخل atob
            decodeBase64Urls(html).forEach { u ->
                if (!isBlockedUrl(u)) candidates.putIfAbsent(u, "")
            }
        }

        var emitted = false
        var index = 1

        for ((link, halfLabel) in candidates) {
            val lower = link.lowercase()
            val labelSuffix = if (halfLabel.isNotBlank()) " - $halfLabel" else " - سيرفر $index"

            when {
                lower.contains(".m3u8") -> {
                    callback.invoke(
                        newExtractorLink(
                            source = name,
                            name = "$name$labelSuffix (HLS)",
                            url = link,
                            type = ExtractorLinkType.M3U8
                        ) {
                            referer = data
                            quality = Qualities.Unknown.value
                        }
                    )
                    emitted = true
                    index++
                }
                lower.contains(".mp4") -> {
                    callback.invoke(
                        newExtractorLink(
                            source = name,
                            name = "$name$labelSuffix (MP4)",
                            url = link,
                            type = ExtractorLinkType.VIDEO
                        ) {
                            referer = data
                            quality = Qualities.P720.value
                        }
                    )
                    emitted = true
                    index++
                }
                else -> {
                    val loaded = runCatching {
                        loadExtractor(link, data, subtitleCallback, callback)
                    }.getOrDefault(false)
                    if (loaded) {
                        emitted = true
                        index++
                    }
                }
            }
        }

        return emitted
    }
}
