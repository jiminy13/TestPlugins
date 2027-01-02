package com.jiminy13.ukdevilz

import android.content.Context
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin

@CloudstreamPlugin
class UkDevilzPlugin : Plugin() {
    override fun load(context: Context) {
        registerMainAPI(UkDevilzProvider())
    }
}
