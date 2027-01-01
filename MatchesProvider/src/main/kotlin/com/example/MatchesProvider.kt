package com.example

import com.fasterxml.jackson.annotation.JsonProperty
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.AppUtils.parseJson
import com.lagradost.cloudstream3.utils.AppUtils.toJson
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.loadExtractor
import com.lagradost.cloudstream3.utils.newExtractorLink

private const val SITE_URL = "https://raw.githubusercontent.com/jiminy13/TestPlugins/master/sample-site"

data class Match(
    @JsonProperty("title") val title: String,
    @JsonProperty("poster") val poster: String? = null,
    @JsonProperty("competition") val competition: String? = null,
    @JsonProperty("video") val video: String
)

class MatchesProvider : MainAPI() {
    override var mainUrl = SITE_URL.trimEnd('/')
    override var name = "أرشيف المباريات"
    override var lang = "ar"
    override val hasMainPage = true
    override val supportedTypes = setOf(TvType.Movie)

    private suspend fun getMatches(): List<Match> =
        parseJson<List<Match>>(app.get("$mainUrl/matches.json").text)

    private fun Match.toCard(): SearchResponse =
        newMovieSearchResponse(title, this.toJson(), TvType.Movie) {
            posterUrl = fixUrlNull(poster)
        }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val rows = getMatches()
            .groupBy { it.competition ?: "مباريات أخرى" }
            .map { (competition, matches) ->
                HomePageList(competition, matches.map { it.toCard() })
            }
        return newHomePageResponse(rows, false)
    }

    override suspend fun search(query: String): List<SearchResponse> =
        getMatches()
            .filter {
                it.title.contains(query.trim(), true) ||
                    it.competition.orEmpty().contains(query.trim(), true)
            }
            .map { it.toCard() }

    override suspend fun load(url: String): LoadResponse {
        val match = parseJson<Match>(url)
        return newMovieLoadResponse(match.title, url, TvType.Movie, fixUrl(match.video)) {
            posterUrl = fixUrlNull(match.poster)
            plot = match.competition
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val path = data.substringBefore("?").lowercase()
        if (path.endsWith(".mp4") || path.endsWith(".m3u8")) {
            callback(
                newExtractorLink(name, name, data) {
                    referer = "$mainUrl/"
                    quality = Qualities.Unknown.value
                }
            )
            return true
        }
        return loadExtractor(data, "$mainUrl/", subtitleCallback, callback)
    }
}
