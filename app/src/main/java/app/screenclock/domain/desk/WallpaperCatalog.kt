package app.screenclock.domain.desk

import java.net.URI

/** License category for curated open-source or public-domain wallpaper sources. */
enum class WallpaperLicense(val badge: String) {
    CC0("CC0 1.0"),
    PublicDomain("Public Domain (NASA)"),
    MIT("MIT"),
    UserProvided("用户自选"),
}

/** One curated online wallpaper with verified open/public-domain provenance. */
data class CuratedWallpaper(
    val id: String,
    val title: String,
    val subtitle: String,
    val url: String,
    val sourceName: String,
    val license: WallpaperLicense,
    val accentHex: Long,
)

/**
 * Curated online wallpapers strictly limited to verified Public Domain (NASA) and CC0 sources.
 * High-risk unverified collections (e.g. unlicensed anime repost repos) are intentionally excluded.
 */
object OnlineWallpaperCatalog {
    val items: List<CuratedWallpaper> = listOf(
        CuratedWallpaper(
            id = "nasa_carina_nebula",
            title = "船底座星云 · 宇宙悬崖",
            subtitle = "JWST 韦伯望远镜深空红外影像",
            url = "https://images-assets.nasa.gov/image/PIA25433/PIA25433~medium.jpg",
            sourceName = "NASA / STScI",
            license = WallpaperLicense.PublicDomain,
            accentHex = 0xFFD98B5F,
        ),
        CuratedWallpaper(
            id = "nasa_pillars_creation",
            title = "创生之柱 · 鹰状星云",
            subtitle = "JWST 近红外星际尘埃与恒星摇篮",
            url = "https://images-assets.nasa.gov/image/GSFC_20171208_Archive_e000842/GSFC_20171208_Archive_e000842~medium.jpg",
            sourceName = "NASA / ESA",
            license = WallpaperLicense.PublicDomain,
            accentHex = 0xFF6BA8D6,
        ),
        CuratedWallpaper(
            id = "nasa_earth_night_lights",
            title = "静谧夜地球 · 城市星光",
            subtitle = "Suomi NPP 卫星夜间地表光晕",
            url = "https://images-assets.nasa.gov/image/GSFC_20171208_Archive_e001589/GSFC_20171208_Archive_e001589~medium.jpg",
            sourceName = "NASA Earth Observatory",
            license = WallpaperLicense.PublicDomain,
            accentHex = 0xFFF2C97D,
        ),
        CuratedWallpaper(
            id = "nasa_aurora_iss",
            title = "轨道极光 · 空间站视角",
            subtitle = "国际空间站拍摄的地球大气层翡翠极光",
            url = "https://images-assets.nasa.gov/image/iss052e007857/iss052e007857~medium.jpg",
            sourceName = "NASA ISS",
            license = WallpaperLicense.PublicDomain,
            accentHex = 0xFF5EE2B0,
        ),
        CuratedWallpaper(
            id = "nasa_deep_field",
            title = "深空星系团 · 远古微光",
            subtitle = "哈勃超深场数千星系微光全景",
            url = "https://images-assets.nasa.gov/image/GSFC_20171208_Archive_e001172/GSFC_20171208_Archive_e001172~medium.jpg",
            sourceName = "NASA / Hubble",
            license = WallpaperLicense.PublicDomain,
            accentHex = 0xFF8EA7E9,
        ),
    )

    fun byId(id: String?): CuratedWallpaper? = items.firstOrNull { it.id == id }
}

/** Allowed media type when importing a custom online URL or local document. */
enum class WallpaperMediaKind {
    Image,
    Video,
}

/**
 * Validates and classifies a user-entered online wallpaper URL.
 * Enforces HTTPS, blocks credentials-in-URL and all loopback/private/link-local/IPv6-local literals.
 */
fun validateOnlineWallpaperUrl(raw: String): Result<Pair<String, WallpaperMediaKind>> {
    val trimmed = raw.trim().replace(" ", "%20")
    if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("地址不能为空"))
    val uri = runCatching { URI(trimmed) }.getOrNull()
        ?: return Result.failure(IllegalArgumentException("链接格式无效"))
    if (!uri.scheme.equals("https", ignoreCase = true)) {
        return Result.failure(IllegalArgumentException("仅支持 HTTPS 安全链接"))
    }
    if (!uri.userInfo.isNullOrEmpty()) {
        return Result.failure(IllegalArgumentException("链接不允许包含账号凭证"))
    }
    val rawHost = uri.host?.lowercase()?.removePrefix("[")?.removeSuffix("]").orEmpty()
    if (isRestrictedHost(rawHost)) {
        return Result.failure(IllegalArgumentException("不允许局域网、本机或保留地址"))
    }
    val path = uri.path?.lowercase().orEmpty()
    val kind = when {
        path.endsWith(".mp4") || path.endsWith(".webm") -> WallpaperMediaKind.Video
        path.endsWith(".jpg") || path.endsWith(".jpeg") || path.endsWith(".png") || path.endsWith(".webp") ->
            WallpaperMediaKind.Image
        else -> WallpaperMediaKind.Image
    }
    return Result.success(trimmed to kind)
}

private fun isRestrictedHost(host: String): Boolean {
    if (host.isBlank() ||
        host == "localhost" ||
        host.endsWith(".localhost") ||
        host.endsWith(".local") ||
        host.endsWith(".internal") ||
        host == "0.0.0.0" ||
        host == "::" ||
        host == "::1" ||
        host.startsWith("127.") ||
        host.startsWith("10.") ||
        host.startsWith("192.168.") ||
        host.startsWith("169.254.") ||
        host.startsWith("fc") ||
        host.startsWith("fd") ||
        host.startsWith("fe80:")
    ) {
        return true
    }
    // RFC 1918 172.16.0.0/12 -> 172.16.x.x through 172.31.x.x
    if (host.startsWith("172.")) {
        val second = host.removePrefix("172.").substringBefore('.').toIntOrNull()
        if (second != null && second in 16..31) return true
    }
    return false
}
