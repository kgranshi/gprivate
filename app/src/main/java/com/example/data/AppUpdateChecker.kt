package com.example.data

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.util.concurrent.TimeUnit

data class ResolvedAppUpdate(
    val hasUpdate: Boolean,
    val latestVersionCode: Long,
    val latestVersionName: String,
    val releaseNotes: String,
    val updateUrl: String,
    val forceUpdate: Boolean,
)

object AppUpdateChecker {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    fun resolveFromConfig(config: AppUpdateConfig?): ResolvedAppUpdate? {
        if (config == null) return null
        val url = config.updateUrl.trim()
        val hasNewerCode = config.latestVersionCode > BuildConfig.VERSION_CODE.toLong()
        val hasNewerName = compareVersionNames(config.latestVersionName, BuildConfig.VERSION_NAME) > 0
        val hasUpdate = url.startsWith("https://") && (hasNewerCode || hasNewerName)
        return ResolvedAppUpdate(
            hasUpdate = hasUpdate,
            latestVersionCode = config.latestVersionCode,
            latestVersionName = config.latestVersionName.ifBlank { BuildConfig.VERSION_NAME },
            releaseNotes = config.releaseNotes,
            updateUrl = url,
            forceUpdate = config.forceUpdate && hasUpdate,
        )
    }

    suspend fun checkGitHubReleases(
        githubRepo: String,
        fallbackUrl: String,
    ): ResolvedAppUpdate? = withContext(Dispatchers.IO) {
        val cleanRepo = extractRepoSlug(githubRepo).ifBlank { extractRepoSlug(fallbackUrl) }
        if (cleanRepo.isBlank() || !cleanRepo.contains("/")) return@withContext null

        val apiUrl = "https://api.github.com/repos/$cleanRepo/releases?per_page=5"
        val req = Request.Builder()
            .url(apiUrl)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "GChat-Android/${BuildConfig.VERSION_NAME}")
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@runCatching null
                val arr = JSONArray(body)
                if (arr.length() == 0) return@runCatching null

                var bestVersionName = BuildConfig.VERSION_NAME
                var bestNotes = ""
                var bestUrl = ""
                var foundNewer = false

                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    if (obj.optBoolean("draft", false)) continue
                    val tag = obj.optString("tag_name", "").trim()
                    val htmlUrl = obj.optString("html_url", "").trim()
                    val notes = obj.optString("body", "").trim()

                    // Pick APK asset URL if published, otherwise GitHub Release HTML page
                    var apkOrReleaseUrl = htmlUrl
                    val assets = obj.optJSONArray("assets")
                    if (assets != null) {
                        for (j in 0 until assets.length()) {
                            val asset = assets.optJSONObject(j) ?: continue
                            val assetName = asset.optString("name", "")
                            val dlUrl = asset.optString("browser_download_url", "")
                            if (assetName.endsWith(".apk", ignoreCase = true) && dlUrl.startsWith("https://")) {
                                apkOrReleaseUrl = dlUrl
                                break
                            }
                        }
                    }

                    val parsedVer = tag.removePrefix("v").removePrefix("V").trim()
                    val isTaggedVersion = parsedVer.matches(Regex("^\\d+(\\.\\d+){0,2}$"))
                    if (isTaggedVersion && compareVersionNames(parsedVer, bestVersionName) > 0) {
                        bestVersionName = parsedVer
                        bestNotes = notes
                        bestUrl = apkOrReleaseUrl
                        foundNewer = true
                    } else if (!foundNewer && tag == "latest-apk" && apkOrReleaseUrl.startsWith("https://")) {
                        // Rolling latest-apk pre-release fallback when user checks manually
                        bestUrl = apkOrReleaseUrl
                        if (bestNotes.isBlank()) bestNotes = notes
                    }
                }

                if (foundNewer && bestUrl.startsWith("https://")) {
                    ResolvedAppUpdate(
                        hasUpdate = true,
                        latestVersionCode = BuildConfig.VERSION_CODE.toLong() + 1L,
                        latestVersionName = bestVersionName,
                        releaseNotes = bestNotes.take(800),
                        updateUrl = bestUrl,
                        forceUpdate = false,
                    )
                } else if (bestUrl.startsWith("https://") && fallbackUrl.isBlank()) {
                    ResolvedAppUpdate(
                        hasUpdate = false,
                        latestVersionCode = BuildConfig.VERSION_CODE.toLong(),
                        latestVersionName = BuildConfig.VERSION_NAME,
                        releaseNotes = bestNotes.take(800),
                        updateUrl = bestUrl,
                        forceUpdate = false,
                    )
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private fun extractRepoSlug(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        val afterHost = if (trimmed.contains("github.com/", ignoreCase = true)) {
            trimmed.substringAfter("github.com/").substringAfter("GITHUB.COM/")
        } else {
            trimmed
        }
        val parts = afterHost.trim('/').split('/').filter { it.isNotBlank() }
        return if (parts.size >= 2 &&
            parts[0].matches(Regex("^[A-Za-z0-9_.-]+$")) &&
            parts[1].matches(Regex("^[A-Za-z0-9_.-]+$"))
        ) {
            "${parts[0]}/${parts[1]}"
        } else {
            ""
        }
    }

    fun compareVersionNames(candidate: String, current: String): Int {
        val a = candidate.trim().removePrefix("v").removePrefix("V").split(".")
            .mapNotNull { it.toIntOrNull() }
        val b = current.trim().removePrefix("v").removePrefix("V").split(".")
            .mapNotNull { it.toIntOrNull() }
        if (a.isEmpty() || b.isEmpty()) return 0
        val maxLen = maxOf(a.size, b.size)
        for (i in 0 until maxLen) {
            val av = a.getOrElse(i) { 0 }
            val bv = b.getOrElse(i) { 0 }
            if (av != bv) return av.compareTo(bv)
        }
        return 0
    }
}
