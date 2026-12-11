package app.screenclock.data.desk

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import app.screenclock.domain.desk.CuratedWallpaper
import app.screenclock.domain.desk.WallpaperMediaKind
import app.screenclock.domain.desk.validateOnlineWallpaperUrl
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

private const val MAX_IMAGE_BYTES = 12L * 1024L * 1024L
private const val MAX_VIDEO_BYTES = 35L * 1024L * 1024L
private const val CONNECT_TIMEOUT_MS = 10_000
private const val READ_TIMEOUT_MS = 20_000
private const val MAX_REDIRECTS = 3

/** Result of caching an online or locally imported wallpaper inside app-private storage. */
data class CachedWallpaper(
    val filePath: String,
    val isVideo: Boolean,
)

/**
 * Manages safe local caching of curated Public Domain / CC0 online wallpapers and
 * user-imported images/MP4 loops inside `filesDir/wallpapers` (no external storage permissions needed).
 */
class WallpaperStorage(private val context: Context) {
    private val dir: File
        get() = File(context.filesDir, "wallpapers").apply { mkdirs() }

    fun cachedFileForCurated(item: CuratedWallpaper): File? {
        val target = File(dir, "curated_${item.id}.jpg")
        return target.takeIf { it.isFile && it.length() > 1024L }
    }

    /** Downloads a curated online wallpaper once and reuses the local cache offline thereafter. */
    fun fetchCurated(item: CuratedWallpaper): Result<CachedWallpaper> {
        cachedFileForCurated(item)?.let { existing ->
            return Result.success(CachedWallpaper(existing.absolutePath, isVideo = false))
        }
        return downloadToFile(
            rawUrl = item.url,
            targetFile = File(dir, "curated_${item.id}.jpg"),
            expectedKind = WallpaperMediaKind.Image,
        )
    }

    /**
     * Downloads a user-entered HTTPS image or MP4 URL with size, MIME, and image-header checks.
     * Uses a unique timestamped filename so refreshing a daily-wallpaper URL immediately triggers Compose reload,
     * while pruning older custom downloads except [protectedPath] (the live saved wallpaper).
     */
    fun fetchCustomUrl(rawUrl: String, protectedPath: String? = null): Result<CachedWallpaper> {
        val validated = validateOnlineWallpaperUrl(rawUrl).getOrElse { return Result.failure(it) }
        val (url, hintKind) = validated
        val hash = sha256Short(url)
        val ext = if (hintKind == WallpaperMediaKind.Video) "mp4" else "img"
        val target = File(dir, "remote_${hash}_${System.currentTimeMillis()}.$ext")
        return downloadToFile(rawUrl = url, targetFile = target, expectedKind = hintKind).onSuccess {
            pruneCustomFiles(prefix = "remote_", keep = target, protectedPath = protectedPath)
        }
    }

    /** Copies a user-selected local image or MP4 document into private storage so it survives restarts. */
    fun importLocalUri(uri: Uri, protectedPath: String? = null): Result<CachedWallpaper> = runCatching {
        val mime = context.contentResolver.getType(uri)?.lowercase().orEmpty()
        val isVideo = mime.startsWith("video/")
        val isImage = mime.startsWith("image/")
        if (!isVideo && !isImage) {
            throw IOException("仅支持图片（JPG/PNG/WebP）或循环视频（MP4）")
        }
        val maxBytes = if (isVideo) MAX_VIDEO_BYTES else MAX_IMAGE_BYTES
        val ext = if (isVideo) "mp4" else "img"
        val target = File(dir, "local_${System.currentTimeMillis()}.$ext")
        val tmp = File(dir, "${target.name}.part")
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IOException("无法读取所选文件")
            input.use { stream -> copyWithLimit(stream, tmp, maxBytes) }
            if (!isVideo && !isDecodableImage(tmp)) {
                throw IOException("无法解析该图片文件")
            }
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) throw IOException("保存本地壁纸失败")
            pruneCustomFiles(prefix = "local_", keep = target, protectedPath = protectedPath)
            CachedWallpaper(target.absolutePath, isVideo = isVideo)
        } catch (error: Throwable) {
            tmp.delete()
            throw error
        }
    }

    /**
     * Deletes cached wallpaper files while protecting [protectedPath] (the currently saved live desk wallpaper)
     * so cancelling an edit session never leaves the live desk pointing at a deleted file.
     */
    fun clearCache(protectedPath: String? = null) {
        val safe = protectedPath?.let { runCatching { File(it).canonicalPath }.getOrNull() }
        dir.listFiles()?.forEach { file ->
            val current = runCatching { file.canonicalPath }.getOrNull()
            if (safe == null || current != safe) {
                file.delete()
            }
        }
    }

    private fun downloadToFile(
        rawUrl: String,
        targetFile: File,
        expectedKind: WallpaperMediaKind,
    ): Result<CachedWallpaper> = runCatching {
        var currentUrl = rawUrl
        var redirects = 0
        while (true) {
            val validated = validateOnlineWallpaperUrl(currentUrl).getOrThrow().first
            val conn = (URL(validated).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("User-Agent", "GlimmerDesk/0.2.2 (Android)")
            }
            try {
                val code = conn.responseCode
                if (code in 301..308) {
                    val location = conn.getHeaderField("Location")
                        ?: throw IOException("重定向缺少目标地址")
                    if (redirects >= MAX_REDIRECTS) throw IOException("重定向次数过多")
                    currentUrl = URL(URL(validated), location).toString()
                    redirects++
                    continue
                }
                if (code != HttpURLConnection.HTTP_OK) {
                    throw IOException("下载失败（HTTP $code）")
                }
                val contentType = conn.contentType?.lowercase().orEmpty()
                val isVideo = contentType.startsWith("video/") ||
                    (contentType.isEmpty() && expectedKind == WallpaperMediaKind.Video)
                val isImage = contentType.startsWith("image/") ||
                    (contentType.isEmpty() && expectedKind == WallpaperMediaKind.Image)
                if (!isVideo && !isImage) {
                    throw IOException("目标链接不是有效的图片或视频（$contentType）")
                }
                val maxBytes = if (isVideo) MAX_VIDEO_BYTES else MAX_IMAGE_BYTES
                val declared = conn.contentLengthLong
                if (declared > maxBytes) {
                    throw IOException("文件过大，超过限制（${maxBytes / (1024 * 1024)}MB）")
                }
                val tmp = File(dir, "${targetFile.name}.part")
                try {
                    conn.inputStream.use { input -> copyWithLimit(input, tmp, maxBytes) }
                    if (!isVideo && !isDecodableImage(tmp)) {
                        throw IOException("下载的内容不是有效图片")
                    }
                    if (targetFile.exists()) targetFile.delete()
                    val finalFile = if (isVideo && !targetFile.name.endsWith(".mp4")) {
                        File(dir, targetFile.nameWithoutExtension + ".mp4")
                    } else {
                        targetFile
                    }
                    if (finalFile.exists()) finalFile.delete()
                    if (!tmp.renameTo(finalFile)) throw IOException("写入壁纸缓存失败")
                    return@runCatching CachedWallpaper(finalFile.absolutePath, isVideo = isVideo)
                } catch (error: Throwable) {
                    tmp.delete()
                    throw error
                }
            } finally {
                conn.disconnect()
            }
        }
        @Suppress("UNREACHABLE_CODE")
        throw IOException("下载中止")
    }

    private fun pruneCustomFiles(prefix: String, keep: File, protectedPath: String?) {
        val safe = protectedPath?.let { runCatching { File(it).canonicalPath }.getOrNull() }
        val files = dir.listFiles { f ->
            f.name.startsWith(prefix) &&
                f != keep &&
                runCatching { f.canonicalPath }.getOrNull() != safe
        }?.sortedByDescending { it.lastModified() }.orEmpty()
        files.drop(2).forEach { it.delete() }
    }

    private fun copyWithLimit(input: InputStream, output: File, maxBytes: Long) {
        var total = 0L
        val buffer = ByteArray(16 * 1024)
        output.outputStream().use { out ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) {
                    throw IOException("文件超过大小限制（${maxBytes / (1024 * 1024)}MB）")
                }
                out.write(buffer, 0, read)
            }
        }
        if (total < 128L) throw IOException("文件内容为空或已损坏")
    }

    private fun isDecodableImage(file: File): Boolean {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        return opts.outWidth > 0 && opts.outHeight > 0
    }

    private fun sha256Short(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }
}

/**
 * Safely decodes a cached wallpaper file downsampled to at most [maxEdgePx] so older devices
 * never hit out-of-memory errors on high-resolution NASA/Wikimedia imagery.
 */
internal fun decodeSampledWallpaper(path: String, maxEdgePx: Int = 1920): Bitmap? {
    val file = File(path)
    if (!file.isFile) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / sample > maxEdgePx || bounds.outHeight / sample > maxEdgePx) {
        sample *= 2
    }
    val decode = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.RGB_565
    }
    return runCatching { BitmapFactory.decodeFile(path, decode) }.getOrNull()
}
