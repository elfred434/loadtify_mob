package com.elfred434.loadtify.data.remote

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

class SpotifyRateLimitedException(val retryAfterSeconds: Long) :
    RuntimeException("Spotify temporairement limité (réessayer dans ${retryAfterSeconds}s)")

/**
 * Direct Kotlin port of Downtify PR #744 (`downtify/spotify_throttle.py`):
 * Shared HTTP 429 `Retry-After` gate across all Spotify Partner/Web requests.
 * Waits in-place up to [MAX_WAIT_SECONDS] (120 s); fails fast when Spotify asks for hours.
 */
object SpotifyThrottleGate {
    const val MAX_WAIT_SECONDS = 120L
    const val DEFAULT_WAIT_SECONDS = 5L

    private val blockedUntilEpochMs = AtomicLong(0L)

    fun resetForTests() {
        blockedUntilEpochMs.set(0L)
    }

    fun parseRetryAfterSeconds(headerValue: String?, nowEpochMs: Long = System.currentTimeMillis()): Long {
        val raw = headerValue?.trim().orEmpty()
        if (raw.isEmpty()) return DEFAULT_WAIT_SECONDS
        raw.toDoubleOrNull()?.let { secs ->
            return secs.toLong().coerceAtLeast(1L)
        }
        return runCatching {
            val targetMs = ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME)
                .toInstant()
                .toEpochMilli()
            ((targetMs - nowEpochMs + 999L) / 1000L).coerceAtLeast(1L)
        }.getOrDefault(DEFAULT_WAIT_SECONDS)
    }

    suspend fun awaitTurn(nowProvider: () -> Long = { System.currentTimeMillis() }) {
        val until = blockedUntilEpochMs.get()
        val now = nowProvider()
        if (until <= now) return
        val waitMs = until - now
        val waitSec = (waitMs + 999L) / 1000L
        if (waitSec > MAX_WAIT_SECONDS) {
            throw SpotifyRateLimitedException(waitSec)
        }
        delay(waitMs)
    }

    /**
     * Records an HTTP 429 response from Spotify. Returns `true` if callers may wait & retry,
     * or throws [SpotifyRateLimitedException] when `Retry-After` exceeds [MAX_WAIT_SECONDS].
     */
    suspend fun onRateLimited(retryAfterHeader: String?, nowEpochMs: Long = System.currentTimeMillis()): Boolean {
        val waitSec = parseRetryAfterSeconds(retryAfterHeader, nowEpochMs)
        val candidateUntil = nowEpochMs + waitSec * 1000L
        blockedUntilEpochMs.updateAndGet { prev -> maxOf(prev, candidateUntil) }
        if (waitSec > MAX_WAIT_SECONDS) {
            throw SpotifyRateLimitedException(waitSec)
        }
        delay(waitSec * 1000L)
        return true
    }
}

/**
 * Direct Kotlin port of Downtify PR #735 (`downtify/spotify_hashes.py`):
 * Auto-repairs stale `PersistedQueryNotFound` Partner GraphQL SHA-256 query codes on the fly
 * by scraping `open.spotify.com` `web-player.*.js` and lazy Webpack chunks (`xpui-routes-artist`).
 */
object SpotifyHashStore {
    const val MIN_LOOKUP_GAP_MS = 600_000L // 10 minutes
    private const val PLAYER_URL = "https://open.spotify.com/"

    private val LAZY_CHUNKS = mapOf(
        "queryArtistDiscographyAll" to "xpui-routes-artist"
    )

    private val HEX64_REGEX = Regex("""^[0-9a-f]{64}$""")
    private val SCRIPT_SRC_REGEX = Regex("""<script[^>]+src="([^"]+/web-player/web-player\.[^"]+\.js)"""")

    @Serializable
    data class LearntEntry(
        val code: String,
        val replaces: String
    )

    @Serializable
    private data class PersistedHashFile(
        val hashes: Map<String, LearntEntry> = emptyMap()
    )

    private val learnt = ConcurrentHashMap<String, LearntEntry>()
    private val lastLookupMs = ConcurrentHashMap<String, Long>()
    private val repairMutex = Mutex()

    @Volatile
    private var storageFile: File? = null

    fun configure(file: File?) {
        storageFile = file
        learnt.clear()
        if (file == null || !file.exists()) return
        runCatching {
            val parsed = HttpClients.json.decodeFromString<PersistedHashFile>(file.readText(Charsets.UTF_8))
            for ((op, entry) in parsed.hashes) {
                if (HEX64_REGEX.matches(entry.code) && HEX64_REGEX.matches(entry.replaces)) {
                    learnt[op] = entry
                }
            }
        }
    }

    fun currentHash(operation: String, builtinHash: String): String {
        val entry = learnt[operation]
        return if (entry != null && entry.replaces == builtinHash) entry.code else builtinHash
    }

    fun isPersistedQueryStale(root: JsonObject): Boolean {
        val errors = root["errors"] as? kotlinx.serialization.json.JsonArray ?: return false
        for (err in errors) {
            val msg = when (err) {
                is JsonObject -> (err["message"] as? JsonPrimitive)?.content.orEmpty()
                else -> err.toString()
            }
            if (msg.contains("PersistedQueryNotFound", ignoreCase = true)) {
                return true
            }
        }
        return false
    }

    fun findHashInBundle(script: String, operation: String): String? {
        val rx = Regex(""""${Regex.escape(operation)}"\s*,\s*"query"\s*,\s*"([0-9a-f]{64})"""")
        return rx.find(script)?.groupValues?.get(1)
    }

    fun findLazyChunkUrls(script: String, baseUrl: String, chunkName: String): List<String> {
        val idRx = Regex("""(\d+):"${Regex.escape(chunkName)}"""")
        val chunkIds = idRx.findAll(script).map { it.groupValues[1] }.distinct().toList()
        val urls = mutableListOf<String>()
        for (id in chunkIds) {
            val digestRx = Regex("""\b${Regex.escape(id)}:"([0-9a-f]{8})"""")
            for (m in digestRx.findAll(script)) {
                val url = "$baseUrl/$chunkName.${m.groupValues[1]}.js"
                if (url !in urls) urls += url
            }
        }
        return urls
    }

    suspend fun repairStaleHash(
        operation: String,
        staleHash: String,
        builtinHash: String = staleHash
    ): String? = repairMutex.withLock {
        val alreadyUpdated = currentHash(operation, builtinHash)
        if (alreadyUpdated != staleHash) return@withLock alreadyUpdated

        val now = System.currentTimeMillis()
        val prevLookup = lastLookupMs[operation] ?: 0L
        if (now - prevLookup < MIN_LOOKUP_GAP_MS) return@withLock null
        lastLookupMs[operation] = now

        val discovered = runCatching { lookupOperationHashLive(operation) }.getOrNull()
        if (discovered != null && HEX64_REGEX.matches(discovered) && discovered != staleHash) {
            learnt[operation] = LearntEntry(code = discovered, replaces = builtinHash)
            saveToDisk()
            return@withLock discovered
        }
        null
    }

    private suspend fun lookupOperationHashLive(operation: String): String? {
        val pageHtml = HttpClients.getText(PLAYER_URL) ?: return null
        val mainScriptUrl = SCRIPT_SRC_REGEX.find(pageHtml)?.groupValues?.get(1) ?: return null
        val mainScript = HttpClients.getText(mainScriptUrl) ?: return null

        findHashInBundle(mainScript, operation)?.let { return it }

        val chunkName = LAZY_CHUNKS[operation] ?: return null
        val baseUrl = mainScriptUrl.substringBeforeLast('/')
        for (chunkUrl in findLazyChunkUrls(mainScript, baseUrl, chunkName)) {
            val chunkScript = HttpClients.getText(chunkUrl) ?: continue
            findHashInBundle(chunkScript, operation)?.let { return it }
        }
        return null
    }

    private fun saveToDisk() {
        val file = storageFile ?: return
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            val content = HttpClients.json.encodeToString(PersistedHashFile(hashes = learnt.toMap()))
            tmp.writeText(content, Charsets.UTF_8)
            tmp.renameTo(file)
        }
    }
}
