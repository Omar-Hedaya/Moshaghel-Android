package dev.anilbeesetti.nextplayer.settings.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private const val LATEST_RELEASE_URL =
    "https://api.github.com/repos/Omar-Hedaya/Moshaghel-Android/releases/latest"
private const val RELEASES_LIST_URL =
    "https://api.github.com/repos/Omar-Hedaya/Moshaghel-Android/releases?per_page=20"
private const val CHECKSUMS_FILE_NAME = "SHA256SUMS.txt"
private const val USER_AGENT = "Moshaghel-Android"
private const val CONNECT_TIMEOUT_MS = 10_000
private const val READ_TIMEOUT_MS = 30_000
private const val MAX_REDIRECTS = 5
private const val BUFFER_SIZE = 8 * 1024
private const val UPDATE_PREFS_NAME = "moshaghel_prefs"
private const val KEY_SKIPPED_UPDATE_TAG = "skipped_update_tag"

@Serializable
data class GitHubRelease(
    @SerialName("tag_name")
    val tagName: String,
    val name: String? = null,
    val body: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("html_url")
    val htmlUrl: String = "",
    val assets: List<GitHubAsset> = emptyList(),
)

@Serializable
data class GitHubAsset(
    val name: String,
    @SerialName("browser_download_url")
    val downloadUrl: String,
    val size: Long = 0L,
)

data class AvailableUpdate(
    val release: GitHubRelease,
    val apkAsset: GitHubAsset,
    val checksumAsset: GitHubAsset? = null,
)

class ChecksumMismatchException(message: String) : IllegalStateException(message)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val update: AvailableUpdate) : UpdateCheckResult
    data class UpToDate(val currentVersion: String) : UpdateCheckResult
    data class Error(val throwable: Throwable) : UpdateCheckResult
}

data class DownloadProgress(
    val bytesDownloaded: Long,
    val totalBytes: Long,
) {
    val fraction: Float?
        get() = if (totalBytes > 0L) {
            (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(
                0f,
                1f,
            )
        } else {
            null
        }
}

object GitHubAppUpdater {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun checkForUpdate(
        currentVersionName: String,
        releaseApiUrl: String = LATEST_RELEASE_URL,
        releasesListUrl: String = RELEASES_LIST_URL,
        supportedAbis: List<String> = Build.SUPPORTED_ABIS.toList(),
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val currentVersion = parseVersion(currentVersionName)
                ?: return@withContext UpdateCheckResult.Error(
                    IllegalStateException("Unable to parse current version: $currentVersionName"),
                )

            val candidate = fetchLatestValidRelease(
                latestUrl = releaseApiUrl,
                listUrl = releasesListUrl,
                supportedAbis = supportedAbis,
            ) ?: return@withContext UpdateCheckResult.UpToDate(currentVersion = currentVersionName)

            val remoteVersion = parseVersion(candidate.release.tagName)
                ?: return@withContext UpdateCheckResult.Error(
                    IllegalStateException(
                        "Unable to parse remote version: ${candidate.release.tagName}",
                    ),
                )

            if (remoteVersion <= currentVersion) {
                return@withContext UpdateCheckResult.UpToDate(currentVersion = currentVersionName)
            }

            UpdateCheckResult.UpdateAvailable(update = candidate)
        } catch (t: Throwable) {
            UpdateCheckResult.Error(t)
        }
    }

    private fun fetchLatestValidRelease(
        latestUrl: String,
        listUrl: String,
        supportedAbis: List<String>,
    ): AvailableUpdate? {
        val latestRelease = fetchJson(latestUrl)
            ?.let { body ->
                runCatching { json.decodeFromString<GitHubRelease>(body) }.getOrNull()
            }
        val latestCandidate = latestRelease?.let {
            selectBestRelease(
                releases = listOf(it),
                supportedAbis = supportedAbis,
            )
        }

        // Also fall back to /releases?per_page=20 if /releases/latest is unavailable,
        // non-SemVer, draft, or missing an APK asset.
        if (latestCandidate != null) {
            return latestCandidate
        }

        val listBody = fetchJson(listUrl) ?: return null
        val releases = json.decodeFromString<List<GitHubRelease>>(listBody)
        return selectBestRelease(
            releases = releases,
            supportedAbis = supportedAbis,
        )
    }

    private fun fetchJson(urlString: String): String? {
        val connection = openConnectionFollowingRedirects(
            urlString = urlString,
            accept = "application/vnd.github+json",
        )
        return try {
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) {
                null
            } else {
                connection.inputStream.bufferedReader().use { it.readText() }
            }
        } finally {
            connection.disconnect()
        }
    }

    internal fun selectBestRelease(
        releases: List<GitHubRelease>,
        supportedAbis: List<String>,
    ): AvailableUpdate? = releases
        .asSequence()
        .filter { !it.draft }
        .mapNotNull { release ->
            val version = parseVersion(release.tagName) ?: return@mapNotNull null
            val apkAsset = selectApkAsset(
                assets = release.assets,
                supportedAbis = supportedAbis,
            ) ?: return@mapNotNull null
            val checksumAsset = release.assets.firstOrNull {
                it.name.equals(
                    CHECKSUMS_FILE_NAME,
                    ignoreCase = true,
                )
            }
            version to AvailableUpdate(
                release = release,
                apkAsset = apkAsset,
                checksumAsset = checksumAsset,
            )
        }
        .maxByOrNull { (version, _) -> version }
        ?.second

    fun getSkippedUpdateTag(context: Context): String? = context
        .getSharedPreferences(
            UPDATE_PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        .getString(
            KEY_SKIPPED_UPDATE_TAG,
            null,
        )
        ?.takeIf { it.isNotBlank() }

    fun setSkippedUpdateTag(
        context: Context,
        tagName: String,
    ) {
        context.getSharedPreferences(
            UPDATE_PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putString(
                KEY_SKIPPED_UPDATE_TAG,
                normalizeVersionTag(tagName),
            )
            .apply()
    }

    fun clearSkippedUpdateTag(context: Context) {
        context.getSharedPreferences(
            UPDATE_PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .remove(KEY_SKIPPED_UPDATE_TAG)
            .apply()
    }

    fun isVersionSkipped(
        context: Context,
        tagName: String,
    ): Boolean {
        val skipped = getSkippedUpdateTag(context) ?: return false
        return skipped.equals(
            normalizeVersionTag(tagName),
            ignoreCase = true,
        )
    }

    suspend fun findValidCachedApk(
        context: Context,
        asset: GitHubAsset,
        checksumAsset: GitHubAsset? = null,
    ): File? = withContext(Dispatchers.IO) {
        val updatesDir = File(
            context.cacheDir,
            "updates",
        )
        val finalFile = File(
            updatesDir,
            sanitizeFileName(asset.name),
        )
        if (!finalFile.exists() || finalFile.length() <= 0L) return@withContext null
        if (asset.size > 0L && finalFile.length() != asset.size) return@withContext null

        if (checksumAsset != null) {
            val isValid = runCatching {
                verifyChecksumOrThrow(
                    apkFile = finalFile,
                    assetName = asset.name,
                    checksumAsset = checksumAsset,
                )
            }.isSuccess
            if (!isValid) {
                return@withContext null
            }
        }
        finalFile
    }

    suspend fun downloadApk(
        context: Context,
        asset: GitHubAsset,
        checksumAsset: GitHubAsset? = null,
        onProgress: (DownloadProgress) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val cached = findValidCachedApk(
                context = context,
                asset = asset,
                checksumAsset = checksumAsset,
            )
            if (cached != null) {
                val size = cached.length()
                onProgress(
                    DownloadProgress(
                        bytesDownloaded = size,
                        totalBytes = size,
                    ),
                )
                return@runCatching cached
            }

            val updatesDir = File(
                context.cacheDir,
                "updates",
            ).apply { mkdirs() }
            updatesDir.listFiles()?.forEach { existing -> existing.delete() }

            val sanitizedName = sanitizeFileName(asset.name)
            val tempFile = File(
                updatesDir,
                "$sanitizedName.part",
            )
            val finalFile = File(
                updatesDir,
                sanitizedName,
            )

            val connection = openConnectionFollowingRedirects(
                urlString = asset.downloadUrl,
                accept = "application/octet-stream",
            )
            try {
                val responseCode = connection.responseCode
                if (responseCode !in 200..299) {
                    throw IllegalStateException("Download failed with HTTP $responseCode")
                }

                val totalBytes = connection.contentLengthLong.takeIf { it > 0L } ?: asset.size
                var bytesDownloaded = 0L
                var lastReportedPercent = -1

                connection.inputStream.use { input ->
                    tempFile.outputStream().use { output ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(
                                buffer,
                                0,
                                read,
                            )
                            bytesDownloaded += read

                            val currentPercent = if (totalBytes > 0L) {
                                ((bytesDownloaded * 100L) / totalBytes).toInt()
                            } else {
                                -1
                            }
                            if (currentPercent != lastReportedPercent || totalBytes <= 0L) {
                                lastReportedPercent = currentPercent
                                onProgress(
                                    DownloadProgress(
                                        bytesDownloaded = bytesDownloaded,
                                        totalBytes = totalBytes,
                                    ),
                                )
                            }
                        }
                    }
                }
            } finally {
                connection.disconnect()
            }

            if (finalFile.exists()) finalFile.delete()
            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(
                    finalFile,
                    overwrite = true,
                )
                tempFile.delete()
            }

            if (checksumAsset != null) {
                verifyChecksumOrThrow(
                    apkFile = finalFile,
                    assetName = asset.name,
                    checksumAsset = checksumAsset,
                )
            }

            finalFile
        }
    }

    private fun sanitizeFileName(name: String): String = name.replace(
        Regex("[^a-zA-Z0-9._-]"),
        "_",
    )

    private fun verifyChecksumOrThrow(
        apkFile: File,
        assetName: String,
        checksumAsset: GitHubAsset,
    ) {
        val checksumConnection = openConnectionFollowingRedirects(
            urlString = checksumAsset.downloadUrl,
            accept = "text/plain",
        )
        val checksumText = try {
            val code = checksumConnection.responseCode
            if (code !in 200..299) {
                throw ChecksumMismatchException("Unable to fetch SHA256SUMS.txt (HTTP $code)")
            }
            checksumConnection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            checksumConnection.disconnect()
        }

        val expectedHash = parseSha256ForFile(
            checksumText = checksumText,
            fileName = assetName,
        ) ?: return

        val actualHash = computeSha256(apkFile)
        if (
            !actualHash.equals(
                expectedHash,
                ignoreCase = true,
            )
        ) {
            apkFile.delete()
            throw ChecksumMismatchException(
                "SHA-256 mismatch for $assetName: expected $expectedHash, got $actualHash",
            )
        }
    }

    internal fun parseSha256ForFile(
        checksumText: String,
        fileName: String,
    ): String? {
        val targetBaseName = fileName.substringAfterLast('/')
        checksumText.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEach

            val parts = line.split(
                Regex("\\s+"),
                limit = 2,
            )
            if (parts.size < 2) return@forEach

            val hash = parts[0].trim()
            val entryName = parts[1].trim().removePrefix("*").substringAfterLast('/')
            if (
                hash.length == 64 &&
                entryName.equals(
                    targetBaseName,
                    ignoreCase = true,
                )
            ) {
                return hash.lowercase()
            }
        }
        return null
    }

    internal fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(
                    buffer,
                    0,
                    read,
                )
            }
        }
        return digest.digest().joinToString("") { byte -> "%02x".format(byte) }
    }

    fun getCurrentVersionName(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(
            context.packageName,
            0,
        ).versionName.orEmpty()
    }.getOrDefault("")

    fun canRequestPackageInstalls(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun installApk(context: Context, apkFile: File) {
        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(
                apkUri,
                "application/vnd.android.package-archive",
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    internal fun selectApkAsset(
        assets: List<GitHubAsset>,
        supportedAbis: List<String>,
    ): GitHubAsset? {
        val apkAssets = assets.filter {
            it.name.endsWith(
                ".apk",
                ignoreCase = true,
            )
        }
        if (apkAssets.isEmpty()) return null

        // Prefer arm64-v8a when supported, otherwise match device ABI order.
        val preferredOrder = buildList {
            if ("arm64-v8a" in supportedAbis) add("arm64-v8a")
            supportedAbis.forEach { abi -> if (abi !in this) add(abi) }
        }
        for (abi in preferredOrder) {
            apkAssets.firstOrNull {
                it.name.contains(
                    abi,
                    ignoreCase = true,
                )
            }?.let { return it }
        }

        apkAssets.firstOrNull {
            it.name.contains(
                "universal",
                ignoreCase = true,
            )
        }?.let {
            return it
        }

        return apkAssets.first()
    }

    internal fun normalizeVersionTag(raw: String): String = raw
        .trim()
        .removePrefix("v")
        .removePrefix("V")
        .substringBefore("+")
        .trim()

    internal fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
        val remote = parseVersion(remoteTag) ?: return false
        val current = parseVersion(currentVersion) ?: return false
        return remote > current
    }

    private fun parseVersion(raw: String): ParsedVersion? {
        val normalized = normalizeVersionTag(raw)
        if (normalized.isEmpty()) return null

        val parts = normalized.split(
            "-",
            limit = 2,
        )
        val coreTokens = parts[0].split(".")
        if (coreTokens.isEmpty() || coreTokens.any { it.isEmpty() }) return null
        val coreNumbers = coreTokens.map { token ->
            token.toIntOrNull()?.takeIf { it >= 0 } ?: return null
        }

        val preRelease = parts.getOrNull(1)
            ?.takeIf { it.isNotBlank() }
        return ParsedVersion(
            core = coreNumbers,
            preRelease = preRelease,
        )
    }

    private data class ParsedVersion(
        val core: List<Int>,
        val preRelease: String?,
    ) : Comparable<ParsedVersion> {
        override fun compareTo(other: ParsedVersion): Int {
            val maxSize = maxOf(
                core.size,
                other.core.size,
            )
            for (i in 0 until maxSize) {
                val a = core.getOrElse(i) { 0 }
                val b = other.core.getOrElse(i) { 0 }
                if (a != b) return a.compareTo(b)
            }

            // Per SemVer 2.0: a normal release has higher precedence than a pre-release.
            if (preRelease == null && other.preRelease == null) return 0
            if (preRelease == null) return 1
            if (other.preRelease == null) return -1

            val aParts = preRelease.split(".")
            val bParts = other.preRelease.split(".")
            val maxPreSize = maxOf(
                aParts.size,
                bParts.size,
            )
            for (i in 0 until maxPreSize) {
                val a = aParts.getOrNull(i) ?: return -1
                val b = bParts.getOrElse(i) { return 1 }
                val aNum = a.toIntOrNull()
                val bNum = b.toIntOrNull()
                val cmp = when {
                    aNum != null && bNum != null -> aNum.compareTo(bNum)
                    aNum != null -> -1
                    bNum != null -> 1
                    else -> a.compareTo(
                        b,
                        ignoreCase = true,
                    )
                }
                if (cmp != 0) return cmp
            }
            return 0
        }
    }

    private fun openConnectionFollowingRedirects(
        urlString: String,
        accept: String,
    ): HttpURLConnection {
        var currentUrl = urlString
        repeat(MAX_REDIRECTS) {
            val connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty(
                    "Accept",
                    accept,
                )
                setRequestProperty(
                    "User-Agent",
                    USER_AGENT,
                )
            }
            val code = connection.responseCode
            if (code in REDIRECT_CODES) {
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("Redirect missing Location header")
                }
                currentUrl = URL(
                    URL(currentUrl),
                    location,
                ).toString()
            } else {
                return connection
            }
        }
        throw IllegalStateException("Too many redirects while fetching $urlString")
    }

    private val REDIRECT_CODES = setOf(
        301,
        302,
        303,
        307,
        308,
    )
}
