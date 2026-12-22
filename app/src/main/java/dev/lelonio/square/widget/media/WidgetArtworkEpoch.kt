package dev.lelonio.square.widget.media

/** Moved on under the bridge render lock, and read by whoever draws without it. A resize also invalidates any pending artwork render. */
internal class WidgetArtworkEpoch {
    @Volatile private var value = 0L
    fun next(): Long = ++value
    fun isCurrent(token: Long): Boolean = token == value
}
