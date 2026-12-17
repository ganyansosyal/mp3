package com.ganyansosyal.mp3

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import java.io.File

/**
 * Geçici önbellek: cacheDir içinde, en fazla 100 MB, dolunca en eski parça silinir.
 * Yalnızca internetten gelen (http/https) akışlar önbelleğe girer; telefondaki dosyalar etkilenmez.
 */
@UnstableApi
object AkisOnbellek {
    private const val LIMIT = 100L * 1024 * 1024
    private var cache: SimpleCache? = null

    @Synchronized
    private fun al(ctx: Context): SimpleCache =
        cache ?: SimpleCache(
            File(ctx.applicationContext.cacheDir, "akis"),
            LeastRecentlyUsedCacheEvictor(LIMIT),
            StandaloneDatabaseProvider(ctx.applicationContext)
        ).also { cache = it }

    /** Önbelleği arka planda önceden açar (ilk açılışta ana iş parçacığı disk beklemesin). */
    fun isit(ctx: Context) { al(ctx) }

    fun kaynakFabrikasi(ctx: Context): MediaSource.Factory {
        val http = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)
        val onbellekli = CacheDataSource.Factory()
            .setCache(al(ctx))
            .setUpstreamDataSourceFactory(http)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        // DefaultDataSource: file/content yerelde kalır, http onbellekliye gider
        return DefaultMediaSourceFactory(DefaultDataSource.Factory(ctx.applicationContext, onbellekli))
    }
}
