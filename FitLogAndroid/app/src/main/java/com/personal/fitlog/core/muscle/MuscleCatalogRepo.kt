package com.personal.fitlog.core.muscle

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Loads muscle_catalog.json and body_map.json (MIT MuscleMap geometry) once off the main thread; exposes Compose-observable ready state. */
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
        mutex.withLock {
            if (catalog == null) {
                val cText = context.applicationContext.assets.open("muscle_catalog.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
                catalog = MuscleJsonParser.parseCatalog(cText)
            }
            if (bodyMap == null) {
                val bText = context.applicationContext.assets.open("body_map.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
                bodyMap = MuscleJsonParser.parseBodyMap(bText)
            }
            if (taxonomy == null) {
                val tText = context.applicationContext.assets.open("muscle_taxonomy.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
                taxonomy = MuscleJsonParser.parseTaxonomy(tText)
            }
            _readyVersion.value = _readyVersion.value + 1
        }
    }
}
