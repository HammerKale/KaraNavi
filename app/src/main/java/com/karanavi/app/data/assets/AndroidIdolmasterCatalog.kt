package com.karanavi.app.data.assets

import android.content.Context
import com.karanavi.app.domain.classifier.IdolmasterCatalog
import com.karanavi.app.domain.model.CustomCatalogCsvPayload

object AndroidIdolmasterCatalog {
    @Volatile
    private var cachedInstance: IdolmasterCatalog? = null

    fun invalidate() {
        synchronized(this) {
            cachedInstance = null
        }
    }

    fun getOrLoad(
        context: Context,
        customCsvPayloads: List<CustomCatalogCsvPayload> = emptyList()
    ): IdolmasterCatalog? {
        cachedInstance?.let { return it }
        synchronized(this) {
            cachedInstance?.let { return it }
            return try {
                val loaded = context.assets.open(IdolmasterCatalog.SONGS_ASSET).use { songsStream ->
                    context.assets.open(IdolmasterCatalog.CV_ASSET).use { cvStream ->
                        IdolmasterCatalog.loadFromStreams(
                            songsStream = songsStream,
                            cvStream = cvStream,
                            customCsvPayloads = customCsvPayloads
                        )
                    }
                }
                cachedInstance = loaded
                loaded
            } catch (_: Exception) {
                if (customCsvPayloads.isNotEmpty()) {
                    IdolmasterCatalog.loadCustomOnly(customCsvPayloads).also { cachedInstance = it }
                } else {
                    null
                }
            }
        }
    }
}
