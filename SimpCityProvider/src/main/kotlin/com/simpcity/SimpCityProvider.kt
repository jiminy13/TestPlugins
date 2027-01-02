package com.simpcity

import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.app
import com.simpcity.BuildConfig

class SimpCityProvider : MainAPI() {
    override var mainUrl = "https://simpcity.cr"
    override var name = "SimpCity"
    override val hasMainPage = true
    override var lang = "en"
    override val supportedTypes = setOf(TvType.Others)

    private fun simpcityHeaders(): Map<String, String> {
        val cookies = buildList {
            if (BuildConfig.SIMPCITY_SESSION_COOKIE.isNotBlank()) {
                add("yMziCv8BrCZz1o7_session=${BuildConfig.SIMPCITY_SESSION_COOKIE}")
            }
            if (BuildConfig.SIMPCITY_USER_COOKIE.isNotBlank()) {
                add("yMziCv8BrCZz1o7_user=${BuildConfig.SIMPCITY_USER_COOKIE}")
            }
        }
        return if (cookies.isEmpty()) {
            emptyMap()
        } else {
            mapOf("Cookie" to cookies.joinToString("; "))
        }
    }

    suspend fun fetchPage(url: String) = app.get(url, headers = simpcityHeaders()).document
}

