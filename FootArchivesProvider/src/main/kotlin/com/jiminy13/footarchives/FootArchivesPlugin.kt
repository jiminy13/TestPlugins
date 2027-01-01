package com.jiminy13.footarchives

import android.content.Context
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin

@CloudstreamPlugin
class FootArchivesPlugin : Plugin() {
    override fun load(context: Context) {
        registerMainAPI(FootArchivesProvider())
    }
}
