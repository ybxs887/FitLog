package com.personal.fitlog.core.muscle

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Loads muscle_catalog.json / body_map.json / muscle_taxonomy.json once, off the main thread,
 * and exposes a Compose-observable ready state.
 *
 * V2.19.0 fix: the JSON parsing used to run synchronously inside LaunchedEffect (Main dispatcher),
 * freezing the UI for seconds the first time the user opened the muscle map. All asset reads and
 * parsing now happen on Dispatchers.IO/Default; only the atomic publication runs after withContext.
 */
object MuscleCatalogRepo {
    private val mutex = Mutex()
    @Volatile var catalog: MuscleCatalogData? = null
        private set
    @Volatile var bodyMap: Map<String, Map<String, BodyViewGeom>>? = null
        private set
    @Volatile var taxonomy: MuscleTaxonomyData? = null
        private set

    private val _readyVersion = MutableStateFlow(0)
    val readyVersion: StateFlow<Int> = _readyVersion.asStateFlow()

    suspend fun ensureLoaded(context: Context) {
        if (catalog != null && bodyMap != null && taxonomy != null) return
        val app = context.applicationContext
        mutex.withLock {
            if (catalog != null && bodyMap != null && taxonomy != null) return
            val loaded = withContext(Dispatchers.IO) {
                val c = catalog ?: run {
                    val text = app.assets.open("muscle_catalog.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
                    MuscleJsonParser.parseCatalog(text)
                }
                val b = bodyMap ?: run {
                    val text = app.assets.open("body_map.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
                    MuscleJsonParser.parseBodyMap(text)
                }
                val t = taxonomy ?: run {
                    val text = app.assets.open("muscle_taxonomy.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
                    MuscleJsonParser.parseTaxonomy(text)
                }
                Triple(c, b, t)
            }
            catalog = loaded.first
            bodyMap = loaded.second
            taxonomy = loaded.third
            _readyVersion.value = _readyVersion.value + 1
        }
    }
}
