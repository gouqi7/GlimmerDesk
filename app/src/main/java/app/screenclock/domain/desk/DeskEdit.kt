package app.screenclock.domain.desk

/**
 * Show a widget without duplicating it; hide it by removing the row.
 * Core [DeskWidgetId.Clock] always stays present so the desk never turns into an empty blank screen.
 */
fun DeskConfig.withWidget(id: DeskWidgetId, enabled: Boolean): DeskConfig {
    if (id == DeskWidgetId.Clock && !enabled) return this
    val next = (if (enabled) widgetOrder + id else widgetOrder - id).distinct()
    return copy(widgetOrder = next.ifEmpty { listOf(DeskWidgetId.Clock) })
}

fun DeskConfig.withLayout(id: DeskWidgetId, landscape: Boolean, widget: DeskWidgetLayout): DeskConfig {
    return if (landscape) {
        copy(layout = layout.copy(landscape = layout.landscape + (id to widget)))
    } else {
        copy(layout = layout.copy(portrait = layout.portrait + (id to widget)))
    }
}

/** Dragging keeps the widget's layer and scale; only the centre moves. */
fun DeskConfig.withPosition(id: DeskWidgetId, landscape: Boolean, position: DeskPosition): DeskConfig =
    withLayout(id, landscape, layoutOf(id, landscape).copy(position = position))

/** Resizing keeps the widget's position and layer; scale is clamped into the safe range. */
fun DeskConfig.withScale(id: DeskWidgetId, landscape: Boolean, scale: Float): DeskConfig =
    withLayout(id, landscape, layoutOf(id, landscape).copy(scale = normalizeDeskScale(scale)))

/** Brings [id] above every other widget in the current orientation. */
fun DeskConfig.bringToFront(id: DeskWidgetId, landscape: Boolean): DeskConfig {
    val maxZ = widgetOrder.maxOfOrNull { layoutOf(it, landscape).zIndex } ?: 0
    val current = layoutOf(id, landscape)
    return if (current.zIndex > maxZ) this else withLayout(id, landscape, current.copy(zIndex = maxZ + 1))
}

/**
 * Resets widget positions and scales for the current orientation back to curated defaults
 * WITHOUT wiping the user's chosen background, online wallpaper, or active widget list.
 */
fun DeskConfig.resetOrientationLayout(landscape: Boolean): DeskConfig {
    return if (landscape) {
        copy(layout = layout.copy(landscape = emptyMap()))
    } else {
        copy(layout = layout.copy(portrait = emptyMap()))
    }
}

/** Returns whether this desk background plays live motion (video or real-time shader/gradient). */
fun DeskBackgroundId.isAnimated(): Boolean = isDynamic
