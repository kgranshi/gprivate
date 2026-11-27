package com.example.media

import android.media.MediaMetadataRetriever
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.TimeUnit

data class DetectedTrackInfo(
    val title: String,
    val artist: String,
    val mood: String,
    val fromId3Tags: Boolean,
)

data class BulkTrackDraft(
    val draftId: String,
    val mp3Url: String,
    val title: String,
    val artist: String,
    val mood: String,
    val id3Resolved: Boolean = false,
)

object Mp3MetadataExtractor {
    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    private val genericFolderNames = setOf(
        "songs", "song", "music", "mp3", "mp3s", "audio", "audios",
        "files", "file", "uploads", "upload", "media", "assets",
        "tracks", "track", "cdn", "public", "static", "r2", "pages",
    )

    private val extensionRegex = Regex("\\.(mp3|m4a|aac|ogg|wav|flac|opus)$", RegexOption.IGNORE_CASE)
    private val leadingIndexRegex = Regex("^\\s*(?:\\[?\\d{1,3}]?\\s*[._\\-)]\\s*)+")
    private val bracketQualityRegex = Regex("\\s*[(\\[](?:128|192|256|320)\\s*kbps|mp3|official\\s*(?:audio|video)|lyric\\s*video[)\\]]", RegexOption.IGNORE_CASE)

    fun guessFromUrl(rawUrl: String): DetectedTrackInfo {
        val cleanUrl = rawUrl.trim()
        val pathSegments = runCatching {
            val path = URI(cleanUrl).rawPath.orEmpty()
            path.split('/').filter { it.isNotBlank() }.map { decodeSegmentSafe(it) }
        }.getOrElse {
            cleanUrl.substringBefore('?').substringBefore('#')
                .split('/').filter { it.isNotBlank() }.map { decodeSegmentSafe(it) }
        }

        val rawFileName = pathSegments.lastOrNull().orEmpty()
        var stem = extensionRegex.replace(rawFileName, "")
            .replace('_', ' ')
            .replace('+', ' ')
        stem = bracketQualityRegex.replace(stem, "")
        stem = leadingIndexRegex.replace(stem, "")
        stem = stem.replace(Regex("\\s{2,}"), " ").trim()

        var artist = ""
        var title = stem

        val separator = listOf(" - ", " – ", " — ", " _ ").firstOrNull { stem.contains(it) }
        if (separator != null) {
            val idx = stem.indexOf(separator)
            val left = stem.substring(0, idx).trim()
            val right = stem.substring(idx + separator.length).trim()
            if (left.isNotBlank() && right.isNotBlank()) {
                artist = left
                title = right
            }
        }

        if (artist.isBlank() && pathSegments.size >= 2) {
            val parentFolder = pathSegments[pathSegments.size - 2]
                .replace('_', ' ')
                .replace('-', ' ')
                .replace(Regex("\\s{2,}"), " ")
                .trim()
            if (parentFolder.length in 2..60 && parentFolder.lowercase() !in genericFolderNames) {
                artist = formatTitleCaseIfLower(parentFolder)
            }
        }

        val cleanTitle = formatTitleCaseIfLower(title.ifBlank { "Untitled Song" }).take(80)
        val cleanArtist = formatTitleCaseIfLower(artist).take(80)
        val mood = inferMood(genre = "", title = cleanTitle, url = cleanUrl)
        return DetectedTrackInfo(
            title = cleanTitle,
            artist = cleanArtist,
            mood = mood,
            fromId3Tags = false,
        )
    }

    suspend fun extractFromMp3Url(rawUrl: String): DetectedTrackInfo = withContext(Dispatchers.IO) {
        val cleanUrl = rawUrl.trim()
        val fallback = guessFromUrl(cleanUrl)
        if (!cleanUrl.startsWith("https://")) return@withContext fallback

        val id3 = withTimeoutOrNull(4500L) {
            var retriever: MediaMetadataRetriever? = null
            try {
                retriever = MediaMetadataRetriever()
                retriever.setDataSource(cleanUrl, hashMapOf())
                val id3Title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                    ?.trim()?.takeIf { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }
                val id3Artist = (
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                        ?.trim()?.takeIf { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }
                        ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                            ?.trim()?.takeIf { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }
                    )
                val id3Genre = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)
                    ?.trim().orEmpty()
                Triple(id3Title, id3Artist, id3Genre)
            } catch (_: Throwable) {
                null
            } finally {
                try {
                    retriever?.release()
                } catch (_: Throwable) {
                }
            }
        }

        if (id3 == null) return@withContext fallback

        val finalTitle = (id3.first ?: fallback.title).trim().take(80).ifBlank { fallback.title }
        val finalArtist = (id3.second ?: fallback.artist).trim().take(80)
        val finalMood = inferMood(id3.third, finalTitle, cleanUrl)
        DetectedTrackInfo(
            title = finalTitle,
            artist = finalArtist,
            mood = finalMood,
            fromId3Tags = id3.first != null || id3.second != null,
        )
    }

    fun parseBulkInput(
        rawText: String,
        existingUrls: Set<String> = emptySet(),
    ): List<BulkTrackDraft> {
        val trimmed = rawText.trim()
        if (trimmed.isBlank()) return emptyList()

        val seenUrls = existingUrls.map { it.trim() }.toMutableSet()
        val results = mutableListOf<BulkTrackDraft>()

        if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            val jsonParsed = parseJsonText(trimmed)
            if (jsonParsed.isNotEmpty()) {
                for (item in jsonParsed) {
                    val url = item.mp3Url.trim()
                    if (!url.startsWith("https://") || url.length !in 10..500) continue
                    if (!seenUrls.add(url)) continue
                    results.add(item)
                }
                if (results.isNotEmpty()) return results
            }
        }

        val urlRegex = Regex("https://[^\\s\"'<>|]+")
        trimmed.lines().forEach { line ->
            val rawLine = line.trim()
            if (rawLine.isBlank()) return@forEach

            if ('|' in rawLine) {
                val parts = rawLine.split('|').map { it.trim() }
                val urlPart = parts.firstOrNull { it.startsWith("https://") } ?: return@forEach
                val cleanUrl = urlPart.trimEnd(',', ';', '"', '\'')
                if (cleanUrl.length !in 10..500 || !seenUrls.add(cleanUrl)) return@forEach
                val nonUrlParts = parts.filter { it != urlPart && it.isNotBlank() }
                val guessed = guessFromUrl(cleanUrl)
                val title = nonUrlParts.getOrNull(0)?.take(80)?.ifBlank { guessed.title } ?: guessed.title
                val artist = nonUrlParts.getOrNull(1)?.take(80) ?: guessed.artist
                val mood = nonUrlParts.getOrNull(2)?.take(40)?.ifBlank { guessed.mood } ?: guessed.mood
                results.add(
                    BulkTrackDraft(
                        draftId = UUID.randomUUID().toString(),
                        mp3Url = cleanUrl,
                        title = title,
                        artist = artist,
                        mood = mood,
                        id3Resolved = nonUrlParts.isNotEmpty(),
                    )
                )
            } else {
                urlRegex.findAll(rawLine).forEach { match ->
                    val cleanUrl = match.value.trimEnd(',', ';', '"', '\'', ')', ']')
                    if (cleanUrl.length !in 10..500 || !seenUrls.add(cleanUrl)) return@forEach
                    val guessed = guessFromUrl(cleanUrl)
                    results.add(
                        BulkTrackDraft(
                            draftId = UUID.randomUUID().toString(),
                            mp3Url = cleanUrl,
                            title = guessed.title,
                            artist = guessed.artist,
                            mood = guessed.mood,
                            id3Resolved = false,
                        )
                    )
                }
            }
        }
        return results
    }

    suspend fun fetchPlaylistJson(
        jsonUrl: String,
        existingUrls: Set<String> = emptySet(),
    ): Result<List<BulkTrackDraft>> = withContext(Dispatchers.IO) {
        val cleanUrl = jsonUrl.trim()
        if (!cleanUrl.startsWith("https://")) {
            return@withContext Result.failure(IllegalArgumentException("Playlist JSON link must start with https://"))
        }
        return@withContext runCatching {
            val request = Request.Builder()
                .url(cleanUrl)
                .header("Accept", "application/json, text/plain")
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("HTTP ${response.code} while loading playlist JSON")
                }
                val body = response.body?.string().orEmpty()
                val baseUri = runCatching { URI(cleanUrl) }.getOrNull()
                val normalizedBody = resolveRelativeUrlsInJsonIfNeeded(body, baseUri)
                parseBulkInput(normalizedBody, existingUrls)
            }
        }
    }

    private fun resolveRelativeUrlsInJsonIfNeeded(rawJson: String, baseUri: URI?): String {
        if (baseUri == null) return rawJson
        val trimmed = rawJson.trim()
        return try {
            val arr = when {
                trimmed.startsWith("[") -> JSONArray(trimmed)
                trimmed.startsWith("{") -> {
                    val obj = JSONObject(trimmed)
                    obj.optJSONArray("tracks")
                        ?: obj.optJSONArray("songs")
                        ?: obj.optJSONArray("items")
                        ?: return rawJson
                }
                else -> return rawJson
            }
            val out = JSONArray()
            for (i in 0 until arr.length()) {
                val item = arr.opt(i)
                when (item) {
                    is String -> {
                        val abs = if (item.startsWith("https://")) item else runCatching { baseUri.resolve(item).toString() }.getOrDefault(item)
                        out.put(abs)
                    }
                    is JSONObject -> {
                        val copy = JSONObject(item.toString())
                        val urlKey = listOf("mp3Url", "url", "src", "file").firstOrNull { copy.optString(it).isNotBlank() }
                        if (urlKey != null) {
                            val raw = copy.optString(urlKey)
                            if (!raw.startsWith("https://")) {
                                val abs = runCatching { baseUri.resolve(raw).toString() }.getOrDefault(raw)
                                copy.put(urlKey, abs)
                            }
                        }
                        out.put(copy)
                    }
                }
            }
            out.toString()
        } catch (_: Throwable) {
            rawJson
        }
    }

    private fun parseJsonText(rawJson: String): List<BulkTrackDraft> {
        return try {
            val arr = when {
                rawJson.startsWith("[") -> JSONArray(rawJson)
                rawJson.startsWith("{") -> {
                    val obj = JSONObject(rawJson)
                    obj.optJSONArray("tracks")
                        ?: obj.optJSONArray("songs")
                        ?: obj.optJSONArray("items")
                        ?: return emptyList()
                }
                else -> return emptyList()
            }
            val list = mutableListOf<BulkTrackDraft>()
            for (i in 0 until arr.length()) {
                when (val item = arr.opt(i)) {
                    is String -> {
                        val url = item.trim()
                        if (url.startsWith("https://")) {
                            val guessed = guessFromUrl(url)
                            list.add(
                                BulkTrackDraft(
                                    draftId = UUID.randomUUID().toString(),
                                    mp3Url = url,
                                    title = guessed.title,
                                    artist = guessed.artist,
                                    mood = guessed.mood,
                                    id3Resolved = false,
                                )
                            )
                        }
                    }
                    is JSONObject -> {
                        val url = (
                            item.optString("mp3Url").takeIf { it.isNotBlank() }
                                ?: item.optString("url").takeIf { it.isNotBlank() }
                                ?: item.optString("src").takeIf { it.isNotBlank() }
                                ?: item.optString("file")
                            ).trim()
                        if (url.startsWith("https://")) {
                            val guessed = guessFromUrl(url)
                            val explicitTitle = item.optString("title").trim()
                            val explicitArtist = item.optString("artist").trim()
                            val explicitMood = item.optString("mood").trim()
                            list.add(
                                BulkTrackDraft(
                                    draftId = UUID.randomUUID().toString(),
                                    mp3Url = url,
                                    title = explicitTitle.ifBlank { guessed.title }.take(80),
                                    artist = explicitArtist.ifBlank { guessed.artist }.take(80),
                                    mood = explicitMood.ifBlank { guessed.mood }.take(40),
                                    id3Resolved = explicitTitle.isNotBlank() && explicitArtist.isNotBlank(),
                                )
                            )
                        }
                    }
                }
            }
            list
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun decodeSegmentSafe(segment: String): String {
        return try {
            URLDecoder.decode(segment, "UTF-8")
        } catch (_: Throwable) {
            segment.replace("%20", " ")
        }
    }

    private fun formatTitleCaseIfLower(text: String): String {
        val clean = text.trim()
        if (clean.isEmpty()) return clean
        val hasUpper = clean.any { it.isUpperCase() }
        if (hasUpper) return clean
        return clean.split(' ').joinToString(" ") { word ->
            word.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase() else ch.toString() }
        }
    }

    private fun inferMood(genre: String, title: String, url: String): String {
        val combined = "$genre $title $url".lowercase()
        return when {
            combined.contains("lofi") || combined.contains("lo-fi") -> "Lo-Fi"
            combined.contains("romantic") || combined.contains("love") || combined.contains("maya") || combined.contains("pyar") -> "Romantic"
            combined.contains("sad") || combined.contains("broken") || combined.contains("dard") -> "Emotional"
            combined.contains("party") || combined.contains("dance") || combined.contains("dj") || combined.contains("remix") -> "Party"
            combined.contains("bhajan") || combined.contains("aarti") || combined.contains("devotional") -> "Devotional"
            combined.contains("rock") || combined.contains("hip hop") || combined.contains("rap") -> "Energetic"
            combined.contains("acoustic") || combined.contains("unplugged") || combined.contains("chill") -> "Chill"
            genre.isNotBlank() -> genre.replace(Regex("^\\(\\d+\\)"), "").trim().ifBlank { "Romantic" }.take(40)
            else -> "Romantic"
        }
    }
}
