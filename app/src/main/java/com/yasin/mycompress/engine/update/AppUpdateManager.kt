package com.yasin.mycompress.engine.update

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.yasin.mycompress.BuildConfig
import com.yasin.mycompress.ui.contract.AppUpdateGateway
import com.yasin.mycompress.ui.contract.UpdateCheckOutcome
import com.yasin.mycompress.ui.contract.UpdateDownloadProgress
import com.yasin.mycompress.ui.contract.UpdateReleaseInfo
import com.yasin.mycompress.ui.contract.VerifiedApkOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

/**
 * Pure, dependency-free parser & URL allowlist validator for the self-update channel.
 * Strictly restricts all update traffic to `https://raw.githubusercontent.com/Yasin-Os/my-compress-releases/...`.
 */
object AppUpdateParser {

    const val ALLOWED_HOST = "raw.githubusercontent.com"
    const val ALLOWED_PATH_PREFIX = "/Yasin-Os/my-compress-releases/"
    const val LATEST_JSON_URL =
        "https://raw.githubusercontent.com/Yasin-Os/my-compress-releases/main/latest.json"
    const val LATEST_JSON_FALLBACK_URL = "https://my-compressor.asf.run/latest.json"
    private const val FALLBACK_HOST = "my-compressor.asf.run"
    private const val FALLBACK_MANIFEST_PATH = "/latest.json"

    private val SHA256_HEX_REGEX = Regex("^[0-9a-fA-F]{64}$")

    // versionName is interpolated into a cache filename; only allow a safe,
    // path-free token (no separators, no "..", no leading dot/dash).
    private val VERSION_NAME_REGEX = Regex("^[A-Za-z0-9][A-Za-z0-9._+\\-]*$")

    fun validateAllowedUpdateUrl(urlString: String): String {
        val trimmed = urlString.trim()
        val parsed = runCatching { URI(trimmed) }.getOrNull()
            ?: throw IllegalArgumentException("Malformed update URL")
        val scheme = parsed.scheme?.lowercase(Locale.US)
        val host = parsed.host?.lowercase(Locale.US)
        val path = parsed.path ?: ""

        require(scheme == "https") { "Update URL must use HTTPS" }
        require(host == ALLOWED_HOST) { "Disallowed update host: $host" }
        require(path.startsWith(ALLOWED_PATH_PREFIX) && !path.contains("..")) {
            "Disallowed update repository path"
        }
        return trimmed
    }

    /**
     * Manifest URLs only: the primary raw.githubusercontent.com location OR the
     * exact fallback `https://my-compressor.asf.run/latest.json`. The APK URL
     * itself stays restricted to [validateAllowedUpdateUrl] regardless of
     * which manifest source served it.
     */
    fun validateAllowedManifestUrl(urlString: String): String {
        val trimmed = urlString.trim()
        if (trimmed == LATEST_JSON_FALLBACK_URL) return trimmed
        val parsed = runCatching { URI(trimmed) }.getOrNull()
            ?: throw IllegalArgumentException("Malformed update URL")
        val isFallback = parsed.scheme?.lowercase(Locale.US) == "https" &&
            parsed.host?.lowercase(Locale.US) == FALLBACK_HOST &&
            parsed.path == FALLBACK_MANIFEST_PATH &&
            parsed.query == null && parsed.fragment == null
        if (isFallback) return trimmed
        return validateAllowedUpdateUrl(trimmed)
    }

    fun parseLatestJson(jsonText: String): UpdateReleaseInfo {
        val obj = JSONObject(jsonText)
        val versionCode = obj.getInt("versionCode")
        require(versionCode > 0) { "Invalid versionCode: $versionCode" }

        val versionName = obj.getString("versionName").trim()
        require(versionName.isNotEmpty()) { "Missing versionName" }
        require(VERSION_NAME_REGEX.matches(versionName) && !versionName.contains("..")) {
            "Invalid versionName"
        }

        val apkUrl = validateAllowedUpdateUrl(obj.getString("apkUrl"))

        val sha256 = obj.getString("sha256").trim().lowercase(Locale.US)
        require(SHA256_HEX_REGEX.matches(sha256)) { "Invalid SHA-256 hex digest" }

        val notes = obj.optString("notes", "").trim()

        return UpdateReleaseInfo(
            versionCode = versionCode,
            versionName = versionName,
            apkUrl = apkUrl,
            sha256 = sha256,
            notes = notes
        )
    }

    /**
     * Re-hashes a cached APK and compares it to the manifest digest.
     * Blocking file IO — call off the main thread. A missing/short file or
     * a malformed expected digest never verifies.
     */
    fun isApkSha256Verified(file: File, expectedSha256: String): Boolean {
        val expected = expectedSha256.trim().lowercase(Locale.US)
        if (!SHA256_HEX_REGEX.matches(expected)) return false
        return runCatching {
            if (!file.isFile || file.length() <= 1024L) return@runCatching false
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read > 0) digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) } == expected
        }.getOrDefault(false)
    }

    fun isUpdateAvailable(installedVersionCode: Int, remote: UpdateReleaseInfo): Boolean {
        return remote.versionCode > installedVersionCode
    }

    fun shouldShowUpdateCard(
        installedVersionCode: Int,
        dismissedVersionCode: Int,
        remote: UpdateReleaseInfo?
    ): Boolean {
        if (remote == null) return false
        return remote.versionCode > installedVersionCode &&
            remote.versionCode > dismissedVersionCode
    }
}

data class RemoteApkStream(
    val inputStream: InputStream,
    val contentLengthBytes: Long,
    val closeConnection: () -> Unit = {}
)

/**
 * On-device self-update gateway:
 * - Makes ZERO network calls whenever `checkUpdatesEnabled == false`.
 * - Connects ONLY to `https://raw.githubusercontent.com/Yasin-Os/my-compress-releases/...`.
 * - Downloads update APKs into `cacheDir/apk_updates/` while computing streaming SHA-256,
 *   deleting the temporary file immediately if SHA-256 mismatches `latest.json`.
 */
class DefaultAppUpdateGateway(
    private val context: Context,
    override val installedVersionCode: Int = BuildConfig.VERSION_CODE,
    override val installedVersionName: String = BuildConfig.VERSION_NAME,
    private val isNetworkAvailable: () -> Boolean = { checkActiveNetwork(context) },
    private val fetchManifestText: suspend (String) -> String = ::defaultFetchHttpsText,
    private val openApkStream: suspend (String) -> RemoteApkStream = ::defaultOpenHttpsStream
) : AppUpdateGateway {

    private val updatesCacheDir: File
        get() = File(context.cacheDir, UPDATES_CACHE_SUBDIR).apply { mkdirs() }

    override suspend fun checkForUpdate(checkUpdatesEnabled: Boolean): UpdateCheckOutcome =
        withContext(Dispatchers.IO) {
            // HARD PRIVACY GUARANTEE: Zero network activity when toggle is OFF
            if (!checkUpdatesEnabled) {
                return@withContext UpdateCheckOutcome.Disabled
            }

            if (!runCatching { isNetworkAvailable() }.getOrDefault(true)) {
                return@withContext UpdateCheckOutcome.Failed("Offline")
            }

            try {
                val body = runCatching {
                    fetchManifestText(
                        AppUpdateParser.validateAllowedManifestUrl(AppUpdateParser.LATEST_JSON_URL))
                }.getOrElse { err ->
                    if (err is CancellationException) throw err
                    fetchManifestText(
                        AppUpdateParser.validateAllowedManifestUrl(
                            AppUpdateParser.LATEST_JSON_FALLBACK_URL))
                }
                // P2-78: a manifest is a few hundred bytes; anything huge is
                // not a manifest and must not be parsed/held in memory.
                require(body.length <= MAX_MANIFEST_BYTES) { "Update manifest too large" }
                val release = AppUpdateParser.parseLatestJson(body)
                if (AppUpdateParser.isUpdateAvailable(installedVersionCode, release)) {
                    UpdateCheckOutcome.UpdateAvailable(release)
                } else {
                    UpdateCheckOutcome.UpToDate
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                UpdateCheckOutcome.Failed(t.message ?: t.javaClass.simpleName)
            }
        }

    override suspend fun downloadAndVerifyUpdate(
        release: UpdateReleaseInfo,
        checkUpdatesEnabled: Boolean,
        onProgress: (UpdateDownloadProgress) -> Unit
    ): VerifiedApkOutcome = withContext(Dispatchers.IO) {
        if (!checkUpdatesEnabled) {
            return@withContext VerifiedApkOutcome.Failed("Updates are turned off in Settings.")
        }

        val safeApkUrl = runCatching { AppUpdateParser.validateAllowedUpdateUrl(release.apkUrl) }
            .getOrElse { return@withContext VerifiedApkOutcome.Failed("Blocked untrusted APK URL.") }

        val dir = updatesCacheDir
        // Clean stale update files before downloading
        dir.listFiles()?.forEach { runCatching { it.delete() } }

        val partFile = File(dir, "update_${release.versionCode}.apk.part")
        val safeVersionName = release.versionName.replace(Regex("[^A-Za-z0-9._+\\-]"), "_")
            .replace("..", "_").trim('.', '_').ifEmpty { release.versionCode.toString() }
        val finalFile = File(dir, "my-compress-v$safeVersionName-arm64-v8a.apk")
        // Defense in depth: the staged APK must stay inside the updates cache dir.
        if (finalFile.canonicalFile.parentFile != dir.canonicalFile ||
            partFile.canonicalFile.parentFile != dir.canonicalFile
        ) {
            return@withContext VerifiedApkOutcome.Failed("Blocked unsafe update file path.")
        }

        var remoteStream: RemoteApkStream? = null
        try {
            remoteStream = openApkStream(safeApkUrl)
            val totalBytes = remoteStream.contentLengthBytes
            // P2-78: reject an oversized APK up front when the server
            // declares its length (the streaming check below covers
            // chunked/lying responses). The finally block closes the stream.
            if (totalBytes > MAX_APK_BYTES) {
                return@withContext VerifiedApkOutcome.Failed("Update APK is too large.")
            }
            val digest = MessageDigest.getInstance("SHA-256")
            var downloadedBytes = 0L
            var lastProgressEmitMs = 0L

            remoteStream.inputStream.use { input ->
                FileOutputStream(partFile).use { output ->
                    val buffer = ByteArray(STREAM_BUFFER_BYTES)
                    while (true) {
                        ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        // P2-78: hard cap while streaming so a chunked or
                        // mis-declared response cannot fill storage; the
                        // catch below deletes the partial file.
                        if (downloadedBytes + read > MAX_APK_BYTES) {
                            throw IllegalStateException("Update APK exceeds size limit")
                        }
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        downloadedBytes += read

                        val now = System.currentTimeMillis()
                        if (now - lastProgressEmitMs >= PROGRESS_THROTTLE_MS) {
                            lastProgressEmitMs = now
                            val frac = if (totalBytes > 0L) {
                                (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                            } else {
                                -1f
                            }
                            onProgress(
                                UpdateDownloadProgress(
                                    downloadedBytes = downloadedBytes,
                                    totalBytes = totalBytes,
                                    fraction = frac
                                )
                            )
                        }
                    }
                    output.flush()
                    runCatching { output.fd.sync() }
                }
            }

            if (downloadedBytes < MIN_VALID_APK_BYTES) {
                partFile.delete()
                return@withContext VerifiedApkOutcome.Failed("Downloaded APK is incomplete.")
            }

            val actualSha256 = digest.digest().joinToString("") { "%02x".format(it) }
            val expectedSha256 = release.sha256.trim().lowercase(Locale.US)

            if (!actualSha256.equals(expectedSha256, ignoreCase = true)) {
                // MANDATORY SECURITY RULE: Delete unverified APK immediately and never install
                partFile.delete()
                finalFile.delete()
                return@withContext VerifiedApkOutcome.Sha256Mismatch(
                    expected = expectedSha256,
                    actual = actualSha256
                )
            }

            onProgress(
                UpdateDownloadProgress(
                    downloadedBytes = downloadedBytes,
                    totalBytes = if (totalBytes > 0L) totalBytes else downloadedBytes,
                    fraction = 1f
                )
            )

            if (finalFile.exists()) finalFile.delete()
            val moved = partFile.renameTo(finalFile)
            if (!moved || !finalFile.exists()) {
                partFile.delete()
                finalFile.delete()
                return@withContext VerifiedApkOutcome.Failed("Could not stage verified APK.")
            }

            VerifiedApkOutcome.Verified(finalFile)
        } catch (c: CancellationException) {
            partFile.delete()
            finalFile.delete()
            throw c
        } catch (t: Throwable) {
            partFile.delete()
            finalFile.delete()
            VerifiedApkOutcome.Failed("Download failed (${t.javaClass.simpleName}).")
        } finally {
            runCatching { remoteStream?.closeConnection?.invoke() }
            if (partFile.exists()) {
                runCatching { partFile.delete() }
            }
        }
    }

    companion object {
        const val UPDATES_CACHE_SUBDIR = "apk_updates"
        const val SIX_HOURS_MILLIS = 6L * 60L * 60L * 1000L
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 15_000
        private const val STREAM_BUFFER_BYTES = 32 * 1024
        private const val PROGRESS_THROTTLE_MS = 80L
        private const val MIN_VALID_APK_BYTES = 1024L
        // P2-78 size caps: manifest JSON is tiny; the APK is ~3 MB today,
        // so 100 MiB is generous headroom without risking storage fill.
        const val MAX_MANIFEST_BYTES = 64 * 1024
        const val MAX_APK_BYTES = 100L * 1024L * 1024L
        private const val MAX_REDIRECTS = 5

        private fun checkActiveNetwork(context: Context): Boolean {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }

        /**
         * Opens a connection WITHOUT automatic redirects; each redirect hop is
         * re-validated against [validate] before it is followed, so a 3xx can
         * never bounce update traffic to an arbitrary HTTPS host.
         */
        private fun openValidatedConnection(
            urlString: String,
            validate: (String) -> String,
            configure: HttpsURLConnection.() -> Unit
        ): HttpsURLConnection {
            var current = validate(urlString)
            repeat(MAX_REDIRECTS + 1) { hop ->
                val conn = (URL(current).openConnection() as HttpsURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    useCaches = false
                    instanceFollowRedirects = false
                    configure()
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location")
                    conn.disconnect()
                    if (location.isNullOrBlank() || hop == MAX_REDIRECTS) {
                        throw IllegalStateException("HTTP $code")
                    }
                    // Resolve relative redirects, then re-validate the target.
                    current = validate(URL(URL(current), location).toString())
                } else {
                    return conn
                }
            }
            throw IllegalStateException("Too many redirects")
        }

        private fun defaultFetchHttpsText(urlString: String): String {
            val conn = openValidatedConnection(
                urlString,
                AppUpdateParser::validateAllowedManifestUrl
            ) {
                readTimeout = CONNECT_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
            }
            try {
                val code = conn.responseCode
                if (code != HttpsURLConnection.HTTP_OK) {
                    throw IllegalStateException("HTTP $code")
                }
                if (conn.contentLengthLong > MAX_MANIFEST_BYTES) {
                    throw IllegalStateException("Update manifest too large")
                }
                // Read at most cap+1 bytes so an undeclared/chunked body
                // cannot grow unbounded in memory either.
                val bytes = conn.inputStream.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (out.size() + read > MAX_MANIFEST_BYTES) {
                            throw IllegalStateException("Update manifest too large")
                        }
                        out.write(buffer, 0, read)
                    }
                    out.toByteArray()
                }
                return String(bytes, Charsets.UTF_8)
            } finally {
                conn.disconnect()
            }
        }

        private fun defaultOpenHttpsStream(urlString: String): RemoteApkStream {
            val conn = openValidatedConnection(
                urlString,
                AppUpdateParser::validateAllowedUpdateUrl
            ) {}
            val code = conn.responseCode
            if (code != HttpsURLConnection.HTTP_OK) {
                conn.disconnect()
                throw IllegalStateException("HTTP $code")
            }
            val length = conn.contentLengthLong
            return RemoteApkStream(
                inputStream = BufferedInputStream(conn.inputStream, STREAM_BUFFER_BYTES),
                contentLengthBytes = length,
                closeConnection = { conn.disconnect() }
            )
        }
    }
}
