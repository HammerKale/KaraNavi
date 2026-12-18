package com.karanavi.app.data.assets

import android.content.Context
import com.karanavi.app.domain.classifier.IdolmasterCatalog

object AndroidIdolmasterCatalog {
    @Volatile
    private var cachedInstance: IdolmasterCatalog? = null

    fun getOrLoad(context: Context): IdolmasterCatalog? {
        cachedInstance?.let { return it }
        synchronized(this) {
            cachedInstance?.let { return it }
            return try {
                val loaded = context.assets.open(IdolmasterCatalog.SONGS_ASSET).use { songsStream ->
                    context.assets.open(IdolmasterCatalog.CV_ASSET).use { cvStream ->
                        IdolmasterCatalog.loadFromStreams(songsStream, cvStream)
                    }
                }
                cachedInstance = loaded
                loaded
            } catch (_: Exception) {
                null
            }
        }
    }
}
