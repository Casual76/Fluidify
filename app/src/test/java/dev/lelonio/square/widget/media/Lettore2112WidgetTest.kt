// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.widget.media

import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.View
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.test.core.app.ApplicationProvider
import dev.lelonio.square.R
import dev.lelonio.square.data.CatalogTrack
import dev.lelonio.square.data.PlaybackStore
import dev.lelonio.square.data.SavedPlayback
import dev.lelonio.square.playback.NetworkWait
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The home-screen card, from the graphic review of 21/12 (LETTORE-21-12.md). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w412dp-h892dp-xhdpi")
class Lettore2112WidgetTest {
    private lateinit var activity: ActivityController<Activity>
    private val context: Context get() = activity.get()
    private val density get() = context.resources.displayMetrics.density

    @Before fun open() { activity = Robolectric.buildActivity(Activity::class.java).setup().visible() }
    @After fun close() {
        PlaybackStore(ApplicationProvider.getApplicationContext()).clear()
        NowPlayingWidgetBridge.canResume = dev.lelonio.square.playback.ColdMediaButtonReceiver::hasAccountAccess
        activity.pause().stop().destroy()
    }

    private fun cover(color: Int) = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    private fun song(cover: Bitmap? = null) = MediaPlaybackSnapshot(
        MediaPlaybackAvailability.Active, title = "Marea", artist = "Luma", packageName = context.packageName,
        mediaId = "one", isPlaying = true, canPlayPause = true, canSkipPrevious = true, canSkipNext = true,
        artwork = cover, positionMs = 61_000, durationMs = 182_000,
        lastPositionUpdateTimeMs = SystemClock.elapsedRealtime(), playbackSpeed = 1f,
    )

    private fun inflate(snapshot: MediaPlaybackSnapshot, w: Int = 344, h: Int = 360,
                        theme: MediaWidgetTheme = MediaWidgetTheme.DarkGlass): View {
        val host = FrameLayout(context)
        activity.get().setContentView(host)
        val root = MediaWidgetUpdater.buildRemoteViewsForTest(context, snapshot, AppSettings(mediaWidgetTheme = theme), w, h)
            .apply(context, host)
        host.addView(root)
        lay(root, w, h)
        return root
    }

    private fun lay(root: View, w: Int, h: Int) {
        root.measure(View.MeasureSpec.makeMeasureSpec((w * density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((h * density).toInt(), View.MeasureSpec.EXACTLY))
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
    }

    private fun draw(root: View, name: String? = null): Bitmap =
        Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also { image ->
            root.draw(Canvas(image))
            if (name != null) File("build/lettore-2112/widget/$name.png").apply { parentFile?.mkdirs() }
                .outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }

    private fun <T : View> T.placeIn(root: View): android.graphics.Rect =
        android.graphics.Rect(0, 0, width, height).also { (root as android.view.ViewGroup).offsetDescendantRectToMyCoords(this, it) }

    /** G2-5: the played part is seen on the cover it lies on, and told from the part to come. */
    @Test fun thePlayedPartOfTheBarIsSeenOnAnyCover() {
        val covers = mapOf("white" to Color.WHITE, "black" to Color.BLACK, "magenta" to Color.MAGENTA,
            "grey" to Color.GRAY, "green" to Color.rgb(30, 215, 96))
        for (theme in listOf(MediaWidgetTheme.DarkGlass, MediaWidgetTheme.LightGlass)) for ((name, color) in covers) {
            val root = inflate(song(cover(color)), theme = theme)
            val bar = root.findViewById<View>(R.id.media_widget_progress)
            val image = draw(root, "bar-$name-$theme")
            val place = bar.placeIn(root)
            val y = place.centerY()
            val played = image.getPixel(place.left + place.width() / 6, y)
            val toCome = image.getPixel(place.left + place.width() * 5 / 6, y)
            bar.visibility = View.INVISIBLE
            val under = draw(root).getPixel(place.left + place.width() / 6, y)
            assertTrue("$name $theme: played ${ColorUtils.calculateContrast(played, opaque(under))}",
                ColorUtils.calculateContrast(played, opaque(under)) >= 3.0)
            assertTrue("$name $theme: against what is to come ${ColorUtils.calculateContrast(played, opaque(toCome))}",
                ColorUtils.calculateContrast(played, opaque(toCome)) >= 1.8)
        }
    }

    private fun opaque(color: Int) = ColorUtils.setAlphaComponent(color, 255)

    /** G2-6: the time counts by itself while the song goes, and stands still when it does not. */
    @Test fun theClockCountsWithTheSong() {
        val going = song()
        assertTrue(going.clockRuns)
        val time = inflate(going).findViewById<TextView>(R.id.media_widget_time)
        assertTrue("the system's own clock", time is Chronometer)
        assertEquals(going.lastPositionUpdateTimeMs - going.positionMs, (time as Chronometer).base)
        assertEquals("%s / 03:02", time.format)
        assertEquals("01:01 / 03:02", time.text.toString())
        for (still in listOf(going.copy(isPlaying = false, playbackSpeed = 0f), going.copy(isBuffering = true))) {
            assertFalse(still.clockRuns)
            assertEquals("01:01 / 03:02", inflate(still).findViewById<TextView>(R.id.media_widget_time).text.toString())
        }
        // Where the bar is put again, from the same facts.
        assertEquals(81_000L, going.at(going.lastPositionUpdateTimeMs + 20_000).positionMs)
        assertEquals("never past the end", 182_000L, going.at(going.lastPositionUpdateTimeMs + 900_000).positionMs)
        assertEquals(61_000L, going.copy(isPlaying = false).at(going.lastPositionUpdateTimeMs + 20_000).positionMs)
    }

    /** G2-11: after a restart the card shows the song Play would go back to, and Play is not out. */
    @Test fun theLastSongIsKeptWithItsPlay() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        fun track(id: String) = CatalogTrack(uri = "spotify:track:$id", name = "Brano $id", artist = "Luma",
            artworkUrl = "https://example.invalid/$id.jpg", durationMs = 200_000)
        PlaybackStore(app).save(SavedPlayback(tracks = listOf(track("a"), track("b"), track("c")),
            shuffleOrder = listOf(2, 0, 1), index = 0, positionMs = 30_000))
        NowPlayingWidgetBridge.canResume = { false }
        assertNull("nobody to resume for", NowPlayingWidgetBridge.lastSong(app))
        NowPlayingWidgetBridge.canResume = { true }
        val last = requireNotNull(NowPlayingWidgetBridge.lastSong(app))
        assertEquals("the one playing, shuffle applied", "Brano c", last.title)
        assertEquals(30_000L, last.positionMs)
        assertFalse(last.isPlaying)
        val root = inflate(last)
        assertTrue(root.findViewById<View>(R.id.media_widget_play_pause).isEnabled)
        assertEquals("Brano c", root.findViewById<TextView>(R.id.media_widget_title).text.toString())
        assertEquals("00:30 / 03:20", root.findViewById<TextView>(R.id.media_widget_time).text.toString())
        PlaybackStore(app).clear()
        assertNull("gone with the queue", NowPlayingWidgetBridge.lastSong(app))
    }

    /** Just enough of a player to tell the card about. */
    private fun player(positionMs: Long, durationMs: Long, state: Int = androidx.media3.common.Player.STATE_READY, wanted: Boolean = true) =
        object : androidx.media3.common.SimpleBasePlayer(android.os.Looper.getMainLooper()) {
            override fun getState(): State = State.Builder()
                .setAvailableCommands(androidx.media3.common.Player.Commands.Builder().addAllCommands().build())
                .setPlaylist(listOf(MediaItemData.Builder("one").setDurationUs(durationMs * 1_000)
                    .setMediaItem(androidx.media3.common.MediaItem.Builder().setMediaId("one").setMediaMetadata(
                        androidx.media3.common.MediaMetadata.Builder().setTitle("Marea").setArtist("Luma").build()).build()).build()))
                .setPlayWhenReady(wanted, androidx.media3.common.Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                .setPlaybackState(state).setContentPositionMs(positionMs).build()
        }

    private val told get() = org.robolectric.util.ReflectionHelpers.getField<MediaPlaybackSnapshot>(NowPlayingWidgetBridge, "last")

    /** B-5: at the end of the song its clock stops too, whether or not somebody says that it is over. */
    @Test fun theClockStopsWithTheSong() = theClockStops()

    /** With the screen off as well, when nothing else of the card is touched: it is what is there when it comes on. */
    @Test fun theClockStopsWithTheSongInAPocket() {
        org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<Application>()
            .getSystemService(android.os.PowerManager::class.java)).turnScreenOn(false)
        theClockStops()
    }

    private fun theClockStops() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        org.robolectric.Shadows.shadowOf(android.appwidget.AppWidgetManager.getInstance(app))
            .createWidget(NowPlayingWidget::class.java, R.layout.widget_media_controls)
        NowPlayingWidgetBridge.push(app, player(positionMs = 59_000, durationMs = 60_000))
        assertTrue(told.clockRuns)
        // The card is drawn and followed on other threads, in real time; the phone's clock is the test's.
        SystemClock.sleep(1_200)
        val until = System.nanoTime() + 5_000_000_000L
        while (told.clockRuns && System.nanoTime() < until) Thread.sleep(50)
        assertFalse("the song is over and its clock goes on", told.clockRuns)
        assertEquals(60_000L, told.positionMs)
        assertEquals("01:00 / 01:00", inflate(told).findViewById<TextView>(R.id.media_widget_time).text.toString())
    }

    /** L-5: a card that takes its time to draw keeps nobody waiting who only has something to tell it. */
    @Config(shadows = [SlowLauncher::class])
    @Test fun theDrawingKeepsNobodyWaiting() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        org.robolectric.Shadows.shadowOf(android.appwidget.AppWidgetManager.getInstance(app))
            .createWidget(NowPlayingWidget::class.java, R.layout.widget_media_controls)
        SlowLauncher.gate = java.util.concurrent.CountDownLatch(1)
        SlowLauncher.drawing = java.util.concurrent.CountDownLatch(1)
        try {
            NowPlayingWidgetBridge.push(app, player(1_000, 60_000))
            assertTrue("it is being drawn", SlowLauncher.drawing!!.await(10, java.util.concurrent.TimeUnit.SECONDS))
            kotlin.concurrent.thread { Thread.sleep(3_000); SlowLauncher.gate?.countDown() }
            NowPlayingWidgetBridge.push(app, player(2_000, 60_000))
            assertEquals("whoever told it the next thing had to wait", 1L, SlowLauncher.gate!!.count)
            assertEquals(2_000L, told.positionMs)
        } finally {
            SlowLauncher.gate!!.countDown()
            SlowLauncher.gate = null
        }
    }

    /**
     * A launcher that refuses a card closed the whole app, music and all. Too big, it is drawn again without the cover;
     * refused all the same, that turn is skipped, and the next is drawn (S2-3).
     */
    @Config(shadows = [HardLauncher::class])
    @Test fun aCardThatIsRefusedTakesNobodyWithIt() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        org.robolectric.Shadows.shadowOf(android.appwidget.AppWidgetManager.getInstance(app))
            .createWidget(NowPlayingWidget::class.java, R.layout.widget_media_controls)
        val uncaught = java.util.concurrent.CopyOnWriteArrayList<Throwable>()
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, failure -> uncaught += failure }
        val ids = intArrayOf(android.appwidget.AppWidgetManager.getInstance(app)
            .getAppWidgetIds(android.content.ComponentName(app, NowPlayingWidget::class.java)).single())
        // The new widget has been told of once, on its own thread.
        val told = System.nanoTime() + 10_000_000_000
        while (HardLauncher.tries.get() == 0 && System.nanoTime() < told) Thread.sleep(20)
        Thread.sleep(300)
        fun tries(refuse: Int, failure: Throwable, act: () -> Unit): Int {
            HardLauncher.tries.set(0); HardLauncher.refuse = refuse; HardLauncher.failure = failure
            act()
            return HardLauncher.tries.get()
        }
        try {
            val tooBig = IllegalArgumentException("RemoteViews for widget update exceeds maximum bitmap memory usage")
            fun draw(cover: Bitmap?) = { NowPlayingWidgetBridge.draw(app, ids, song(cover), AppSettings()) }
            assertEquals("again, without the cover", 2, tries(1, tooBig, draw(cover(Color.RED))))
            assertEquals("and no more than that", 2, tries(9, tooBig, draw(cover(Color.RED))))
            assertEquals("there is no cover to take off", 1, tries(9, RuntimeException("dead"), draw(null)))
            assertEquals(2, tries(9, OutOfMemoryError("synthetic"), draw(cover(Color.RED))))
            // And by its own road: told of a song, with a launcher that refuses it, and then of another.
            HardLauncher.tries.set(0); HardLauncher.refuse = 1; HardLauncher.failure = RuntimeException("dead")
            repeat(2) { NowPlayingWidgetBridge.push(app, player(1_000L + it, 60_000)); Thread.sleep(300) }
            val end = System.nanoTime() + 10_000_000_000
            while (HardLauncher.tries.get() < 2 && System.nanoTime() < end) Thread.sleep(20)
            assertTrue("drawn after a refusal", HardLauncher.tries.get() >= 2)
            assertEquals(emptyList<Throwable>(), uncaught.toList())
            // Cancelled is not refused.
            try { tries(9, kotlinx.coroutines.CancellationException("over"), draw(null)); org.junit.Assert.fail("swallowed") }
            catch (_: kotlinx.coroutines.CancellationException) { }
        } finally {
            HardLauncher.refuse = 0
            Thread.setDefaultUncaughtExceptionHandler(before)
        }
    }

    /** One that refuses the next [refuse] cards. */
    @org.robolectric.annotation.Implements(android.appwidget.AppWidgetManager::class)
    class HardLauncher : org.robolectric.shadows.ShadowAppWidgetManager() {
        @org.robolectric.annotation.Implementation
        override fun updateAppWidget(appWidgetId: Int, views: android.widget.RemoteViews) {
            if (tries.incrementAndGet() <= refuse) throw failure
            super.updateAppWidget(appWidgetId, views)
        }
        companion object {
            val tries = java.util.concurrent.atomic.AtomicInteger()
            @Volatile var refuse = 0
            @Volatile var failure: Throwable = RuntimeException()
        }
    }

    /** A home screen that does not take the card until it is let. */
    @org.robolectric.annotation.Implements(android.appwidget.AppWidgetManager::class)
    class SlowLauncher : org.robolectric.shadows.ShadowAppWidgetManager() {
        @org.robolectric.annotation.Implementation
        override fun updateAppWidget(appWidgetId: Int, views: android.widget.RemoteViews) {
            val wait = gate ?: return super.updateAppWidget(appWidgetId, views)
            drawing?.countDown()
            wait.await(20, java.util.concurrent.TimeUnit.SECONDS)
        }
        companion object {
            @Volatile var gate: java.util.concurrent.CountDownLatch? = null
            @Volatile var drawing: java.util.concurrent.CountDownLatch? = null
        }
    }

    /** B-20: what the music waits for, in the card's own line, or in the artist's where the card has none. */
    @Test fun theCardSaysWhatTheMusicWaitsFor() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        fun card(missing: NetworkWait.Missing?, w: Int, h: Int, over: Boolean = false, wanted: Boolean = !over): View {
            if (over) NetworkWait.set(null, NetworkWait.Ended("one", missing!!)) else NetworkWait.set(missing)
            try {
                NowPlayingWidgetBridge.push(app, player(61_000, 182_000, androidx.media3.common.Player.STATE_BUFFERING, wanted))
            } finally { NetworkWait.set(null) }
            return inflate(told.copy(artwork = cover(Color.rgb(40, 60, 120))), w, h)
        }
        fun View.words(id: Int) = findViewById<TextView>(id).takeIf { it.isShown }?.text?.toString()
        for ((over, missing, words) in listOf(Triple(false, NetworkWait.Missing.NETWORK, R.string.rete_in_attesa),
            Triple(false, NetworkWait.Missing.SONG, R.string.rete_brano_riprovo),
            // A quarter of an hour later: the song is paused, and that is why.
            Triple(true, NetworkWait.Missing.NETWORK, R.string.rete_non_tornata),
            Triple(true, NetworkWait.Missing.SONG, R.string.rete_brano_non_caricato))) {
            val large = card(missing, 344, 360, over).also { draw(it, "wait-large-$missing-$over") }
            assertEquals(context.getString(words), large.words(R.id.media_widget_status))
            assertEquals("Luma", large.words(R.id.media_widget_artist))
            val status = large.findViewById<TextView>(R.id.media_widget_status)
            assertEquals("whole", 0, status.layout.getEllipsisCount(0))
            // The card most phones have: a cover, two lines and the buttons.
            val small = card(missing, 344, 176, over).also { draw(it, "wait-small-$missing-$over") }
            assertEquals(context.getString(words), small.words(R.id.media_widget_artist))
            assertEquals("Marea", small.words(R.id.media_widget_title))
        }
        assertEquals(context.getString(R.string.widget_v2_loading), card(null, 344, 360).words(R.id.media_widget_status))
        // Neither of a song that is wanted again, nor the other way round.
        assertEquals(context.getString(R.string.widget_v2_loading),
            card(NetworkWait.Missing.NETWORK, 344, 360, over = true, wanted = true).words(R.id.media_widget_status))
        assertEquals(context.getString(R.string.widget_v2_paused),
            card(NetworkWait.Missing.NETWORK, 344, 360, wanted = false).words(R.id.media_widget_status))
        // Paused before it had loaded, it is a song in pause (L-4).
        assertEquals(context.getString(R.string.widget_v2_paused), inflate(told.copy(isPlaying = false)).words(R.id.media_widget_status))
        assertEquals("Luma", card(null, 344, 176).words(R.id.media_widget_artist))
    }

    /** The button asks for what it shows, and not for the other of the two, whatever has happened meanwhile. */
    @Test fun theButtonAsksForWhatItShows() {
        fun asked(action: String) = android.app.PendingIntent.getBroadcast(context, 1,
            android.content.Intent(context, NowPlayingWidgetActions::class.java).setAction(action)
                .setData(android.net.Uri.parse("fluidify://widget/0/$action")),
            android.app.PendingIntent.FLAG_NO_CREATE or android.app.PendingIntent.FLAG_IMMUTABLE) != null
        inflate(song())
        assertTrue("Pause", asked(NowPlayingWidget.ActionPause))
        assertFalse("not yet Play", asked(NowPlayingWidget.ActionPlay))
        inflate(song().copy(isPlaying = false, playbackSpeed = 0f))
        assertTrue("Play", asked(NowPlayingWidget.ActionPlay))
        assertFalse("nor the two in one", asked(NowPlayingWidget.ActionTogglePlayPause))
    }

    /** G2-31. */
    @Test fun aButtonThatDoesNothingLooksIt() {
        val root = inflate(song(cover(Color.DKGRAY)).copy(canSkipNext = false))
        fun alpha(id: Int) = root.findViewById<ImageView>(id).imageAlpha
        assertEquals(255, alpha(R.id.media_widget_previous))
        assertEquals(97, alpha(R.id.media_widget_next))
        assertFalse(root.findViewById<View>(R.id.media_widget_next).isEnabled)
        draw(root, "next-out")
    }

    /** G2-30, F-29: two buttons at the top of the large card, and none of them pretends to be settings. */
    @Test fun theLargeCardHasNoGear() {
        val root = inflate(song())
        val row = root.findViewById<android.view.ViewGroup>(R.id.media_widget_extra_actions)
        assertEquals(View.VISIBLE, row.visibility)
        val names = (0 until row.childCount).map { row.getChildAt(it) }.filter { it.isShown }
            .map { (it as ImageButton).contentDescription.toString() }
        assertEquals(listOf(context.getString(R.string.refresh), context.getString(R.string.widget_open_app)), names)
    }

    /** G2-48: one corner at every size, the system's. */
    @Test fun theCornerIsTheSystems() {
        val wanted = context.resources.getDimension(android.R.dimen.system_app_widget_background_radius) / density
        for ((w, h) in listOf(110 to 110, 220 to 176, 344 to 360, 500 to 150)) {
            val image = draw(inflate(song(cover(Color.RED)), w, h), "corner-${w}x$h")
            // Along the diagonal of a round corner of radius r the first solid point is at r·(1 - 1/√2).
            var step = 0
            while (Color.alpha(image.getPixel(step, step)) < 128) step++
            val radius = step / density / (1f - 0.7071f)
            assertEquals("${w}x$h", wanted, radius, wanted * 0.35f)
        }
    }

    /** G2-49: the card answers a finger with its own shape. */
    @Test fun theCardAnswersAPress() {
        val root = inflate(song())
        val card = root.findViewById<View>(R.id.media_widget_background)
        assertTrue(card.foreground is android.graphics.drawable.RippleDrawable)
        assertTrue(card.hasOnClickListeners())
        assertFalse("the words let it through", root.findViewById<View>(R.id.media_widget_text_stack).hasOnClickListeners())
    }

    /** The song, and what it waits for, are read out where the card has no room to write them; and only there. */
    @Test fun whatTheCardHasNoRoomForIsReadOut() {
        fun read(root: View) = root.findViewById<View>(R.id.media_widget_background).contentDescription.toString()
        fun View.writes(id: Int) = findViewById<TextView>(id).isShown
        val open = context.getString(R.string.widget_v2_open)
        val waiting = song().copy(wait = NetworkWait.Line.NETWORK, playbackSpeed = 0f)
        val words = context.getString(R.string.rete_in_attesa)
        // As most phones have it: everything is written, and the wait is where the artist was.
        val written = inflate(waiting, 344, 176)
        assertTrue(written.writes(R.id.media_widget_title) && written.writes(R.id.media_widget_artist))
        assertEquals(words, written.findViewById<TextView>(R.id.media_widget_artist).text.toString())
        assertEquals("Luma, $open", read(written))
        assertEquals(open, read(inflate(song(), 344, 176)))
        // With a line of its own for the wait, the artist keeps theirs.
        val tall = inflate(waiting, 344, 344)
        assertEquals("Luma", tall.findViewById<TextView>(R.id.media_widget_artist).text.toString())
        assertEquals(open, read(tall))
        // One row high: only the buttons.
        val low = inflate(waiting, 344, 110)
        assertFalse(low.writes(R.id.media_widget_title))
        assertEquals("Marea, Luma, $words, $open", read(low))
        assertEquals("Marea, Luma, $open", read(inflate(song(), 344, 110)))
        // The title fits and the line under it does not.
        val halfway = inflate(waiting, 344, 150)
        assertTrue(halfway.writes(R.id.media_widget_title))
        assertFalse(halfway.writes(R.id.media_widget_artist))
        assertEquals("Luma, $words, $open", read(halfway))
    }

    /** G2-29: the picker and the first instant, by day and by night. */
    @Test fun thePreviewIsReadByDay() = preview("day")
    @Test @Config(qualifiers = "w412dp-h892dp-night-xhdpi") fun thePreviewIsReadByNight() = preview("night")

    private fun preview(name: String) {
        for ((layout, label) in listOf(R.layout.widget_media_preview to "preview", R.layout.widget_media_controls to "initial")) {
            val host = FrameLayout(context)
            activity.get().setContentView(host)
            val root = LayoutInflater.from(context).inflate(layout, host, false)
            host.addView(root)
            lay(root, 320, 180)
            draw(root, "$label-$name")
        }
        val card = context.getColor(R.color.widget_card)
        assertTrue(ColorUtils.calculateContrast(context.getColor(R.color.widget_on_surface), card) >= 7.0)
        assertTrue(ColorUtils.calculateContrast(context.getColor(R.color.widget_on_surface_variant), card) >= 4.5)
        assertTrue(ColorUtils.calculateContrast(context.getColor(R.color.widget_on_primary), context.getColor(R.color.widget_primary)) >= 3.0)
        assertEquals("night has a card of its own", name == "night", ColorUtils.calculateLuminance(card) < 0.2)
    }
}
