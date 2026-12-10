package app.screenclock.domain.desk

/** Full-window ambient layer behind every desk widget. Dynamic scenes are first-class citizens. */
enum class DeskBackgroundId {
    /** Looping silhouette character video scene (default dynamic backdrop). */
    Portrait,
    /** Deep-space luminous tunnel video scene. */
    Tunnel,
    /** Ambient cyber-shimmer video scene. */
    Glitch,
    /** Lightweight real-time Compose midnight aurora glow (zero video decode cost). */
    Aurora,
    /** Procedural multi-layer parallax starfield & occasional shooting stars (CC0 inspired). */
    Starfield,
    /** Flowing translucent sine-ribbon waves (CC0 motion-backgrounds inspired). */
    Waves,
    /** Procedural Lo-Fi pixel art rainy night cityscape (CC0 inspired, zero external assets). */
    PixelRain,
    /** Real-time AGSL RuntimeShader fBM nebula on Android 13+, smooth Canvas fallback on API 26-32 (MIT inspired). */
    NebulaShader,
    /** Curated online Public Domain / CC0 wallpaper cached locally with optional gentle Ken Burns drift. */
    OnlineWallpaper,
    /** User-imported local image/MP4 or custom HTTPS image/MP4 cached locally. */
    CustomMedia,
    /** Pure OLED black backdrop for minimal power draw. */
    Ink,
    ;

    val isDynamic: Boolean get() = this != Ink

    companion object {
        fun fromStored(value: String?): DeskBackgroundId =
            entries.firstOrNull { it.name == value } ?: Portrait
    }
}

/** Lifecycle status of a desk widget slot. */
enum class DeskWidgetStatus {
    /** Fully implemented and rendered on the live desk. */
    Active,
    /** Reserved extension slot: users can pre-arrange and persist its layout today. */
    Reserved,
}

/**
 * Every component slot on the desk. Persisted [key] strings MUST remain stable across app updates
 * so older devices reuse saved layouts seamlessly when new capabilities come online.
 */
enum class DeskWidgetId(
    val key: String,
    val status: DeskWidgetStatus,
) {
    Clock("clock", DeskWidgetStatus.Active),
    Weather("weather", DeskWidgetStatus.Active),
    /** Reserved slot: interactive companion desk pet reacting to presence sensing. */
    Pet("pet", DeskWidgetStatus.Reserved),
    /** Reserved slot: now-playing music card & media controls. */
    Music("music", DeskWidgetStatus.Reserved),
    /** Reserved slot: AI model API balance & usage tracker. */
    AiBalance("ai_balance", DeskWidgetStatus.Reserved),
    /** Reserved slot: Xiaozhi voice assistant status & wake trigger. */
    Voice("voice", DeskWidgetStatus.Reserved),
    ;

    val isReserved: Boolean get() = status == DeskWidgetStatus.Reserved

    companion object {
        val activeWidgets: List<DeskWidgetId> = entries.filter { it.status == DeskWidgetStatus.Active }
        val reservedWidgets: List<DeskWidgetId> = entries.filter { it.status == DeskWidgetStatus.Reserved }

        fun fromKey(key: String?): DeskWidgetId? = entries.firstOrNull { it.key == key }
    }
}

enum class WeatherWidgetStyle {
    Line,
    Card,
    ;

    companion object {
        fun fromStored(value: String?): WeatherWidgetStyle =
            entries.firstOrNull { it.name == value } ?: Line
    }
}

/**
 * The centre of a widget as a fraction of the safe window area, not pixels.
 * The same value survives rotations and different devices.
 */
@ConsistentCopyVisibility
data class DeskPosition private constructor(val x: Float, val y: Float) {
    fun movedBy(dx: Float, dy: Float, width: Float, height: Float): DeskPosition = of(
        x + if (width > 0f) dx / width else 0f,
        y + if (height > 0f) dy / height else 0f,
    )

    companion object {
        fun of(x: Float?, y: Float?): DeskPosition = DeskPosition(
            x?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f,
            y?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f,
        )
    }
}

data class DeskWidgetLayout(
    val position: DeskPosition,
    val zIndex: Int = 0,
)

/** What the editor may change. Positions are per orientation; visibility and styles are shared. */
data class DeskUserLayout(
    val portrait: Map<DeskWidgetId, DeskWidgetLayout>,
    val landscape: Map<DeskWidgetId, DeskWidgetLayout>,
)

data class DeskConfig(
    val background: DeskBackgroundId = DeskBackgroundId.Portrait,
    val widgetOrder: List<DeskWidgetId> = listOf(DeskWidgetId.Clock),
    val weatherStyle: WeatherWidgetStyle = WeatherWidgetStyle.Line,
    val layout: DeskUserLayout = DeskUserLayout(emptyMap(), emptyMap()),
    /** Selected curated online wallpaper ID when [background] is [DeskBackgroundId.OnlineWallpaper]. */
    val onlineWallpaperId: String? = null,
    /** Local cached file path for an online or user-imported wallpaper/video. */
    val wallpaperFilePath: String? = null,
    /** Whether [wallpaperFilePath] points to a looping video rather than a still image. */
    val wallpaperIsVideo: Boolean = false,
    /** Whether still image wallpapers apply a gentle Ken Burns breathing motion. */
    val wallpaperMotion: Boolean = true,
) {
    fun hasWidget(id: DeskWidgetId): Boolean = id in widgetOrder

    fun layoutOf(id: DeskWidgetId, landscape: Boolean): DeskWidgetLayout =
        (if (landscape) layout.landscape else layout.portrait)[id] ?: defaultLayout(id, landscape)

    companion object {
        /** Curated non-overlapping default coordinates for both active and reserved slots. */
        fun defaultLayout(id: DeskWidgetId, landscape: Boolean = false): DeskWidgetLayout = when (id) {
            DeskWidgetId.Clock -> DeskWidgetLayout(
                position = if (landscape) DeskPosition.of(0.5f, 0.24f) else DeskPosition.of(0.5f, 0.22f),
                zIndex = 0,
            )
            DeskWidgetId.Weather -> DeskWidgetLayout(
                position = if (landscape) DeskPosition.of(0.20f, 0.80f) else DeskPosition.of(0.5f, 0.78f),
                zIndex = 1,
            )
            DeskWidgetId.Pet -> DeskWidgetLayout(
                position = if (landscape) DeskPosition.of(0.16f, 0.54f) else DeskPosition.of(0.18f, 0.64f),
                zIndex = 2,
            )
            DeskWidgetId.Music -> DeskWidgetLayout(
                position = if (landscape) DeskPosition.of(0.50f, 0.86f) else DeskPosition.of(0.50f, 0.89f),
                zIndex = 3,
            )
            DeskWidgetId.AiBalance -> DeskWidgetLayout(
                position = if (landscape) DeskPosition.of(0.84f, 0.24f) else DeskPosition.of(0.82f, 0.64f),
                zIndex = 4,
            )
            DeskWidgetId.Voice -> DeskWidgetLayout(
                position = if (landscape) DeskPosition.of(0.84f, 0.80f) else DeskPosition.of(0.82f, 0.89f),
                zIndex = 5,
            )
        }
    }
}

/**
 * A flat string form of the whole desk, so an in-progress edit can ride through
 * rememberSaveable and survive rotation without touching the stored prefs.
 */
fun DeskConfig.toDraftState(): List<String> {
    fun Map<DeskWidgetId, DeskWidgetLayout>.encode(): String =
        entries.joinToString(";") { (id, layout) ->
            "${id.key}:${layout.position.x}:${layout.position.y}:${layout.zIndex}"
        }
    return listOf(
        background.name,
        widgetOrder.joinToString(",") { it.key },
        weatherStyle.name,
        layout.portrait.encode(),
        layout.landscape.encode(),
        onlineWallpaperId.orEmpty(),
        wallpaperFilePath.orEmpty(),
        wallpaperIsVideo.toString(),
        wallpaperMotion.toString(),
    )
}

fun deskConfigFromDraftState(state: List<String>): DeskConfig? {
    if (state.size != 5 && state.size != 9) return null
    fun String.decode(): Map<DeskWidgetId, DeskWidgetLayout> =
        split(';').mapNotNull { part ->
            val fields = part.split(':')
            if (fields.size != 4) return@mapNotNull null
            val id = DeskWidgetId.fromKey(fields[0]) ?: return@mapNotNull null
            id to DeskWidgetLayout(
                position = DeskPosition.of(fields[1].toFloatOrNull(), fields[2].toFloatOrNull()),
                zIndex = fields[3].toIntOrNull() ?: 0,
            )
        }.toMap()
    val widgets = state[1].split(',').mapNotNull(DeskWidgetId::fromKey).distinct()
    return DeskConfig(
        background = DeskBackgroundId.fromStored(state[0]),
        widgetOrder = widgets.ifEmpty { listOf(DeskWidgetId.Clock) },
        weatherStyle = WeatherWidgetStyle.fromStored(state[2]),
        layout = DeskUserLayout(state[3].decode(), state[4].decode()),
        onlineWallpaperId = state.getOrNull(5)?.takeIf { it.isNotBlank() },
        wallpaperFilePath = state.getOrNull(6)?.takeIf { it.isNotBlank() },
        wallpaperIsVideo = state.getOrNull(7)?.toBooleanStrictOrNull() ?: false,
        wallpaperMotion = state.getOrNull(8)?.toBooleanStrictOrNull() ?: true,
    )
}
