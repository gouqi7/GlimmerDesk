package app.screenclock.domain.desk

/** Show a widget without duplicating it; hide it by removing the row, not by hiding pixels. */
fun DeskConfig.withWidget(id: DeskWidgetId, enabled: Boolean): DeskConfig {
    val next = (if (enabled) widgetOrder + id else widgetOrder - id).distinct()
    return copy(widgetOrder = next)
}

fun DeskConfig.withLayout(id: DeskWidgetId, landscape: Boolean, widget: DeskWidgetLayout): DeskConfig {
    return if (landscape) {
        copy(layout = layout.copy(landscape = layout.landscape + (id to widget)))
    } else {
        copy(layout = layout.copy(portrait = layout.portrait + (id to widget)))
    }
}

/** Dragging keeps the widget's layer; only the centre moves. */
fun DeskConfig.withPosition(id: DeskWidgetId, landscape: Boolean, position: DeskPosition): DeskConfig =
    withLayout(id, landscape, layoutOf(id, landscape).copy(position = position))

/** Returns whether this desk background plays live motion (video or real-time shader/gradient). */
fun DeskBackgroundId.isAnimated(): Boolean = isDynamic
