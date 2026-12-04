package dev.lelonio.square.data.wrapped

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Wrapped's answer, read as Square reads it (`e5aff719`). Invented data in the real shapes:
 * no account, no real listening, made-up names and ids.
 */
class WrappedFeedTest {

    // ---- a small protobuf writer, for answers in the feed's own shape ------------------------

    private class Message {
        private val out = ByteArrayOutputStream()

        private fun varint(value: Long) {
            var v = value
            while (v >= 0x80 || v < 0) {
                out.write(((v and 0x7f) or 0x80).toInt())
                v = v ushr 7
            }
            out.write(v.toInt())
        }

        fun number(field: Int, value: Long) = apply {
            varint((field.toLong() shl 3) or 0)
            varint(value)
        }

        fun bytes(field: Int, value: ByteArray) = apply {
            varint((field.toLong() shl 3) or 2)
            varint(value.size.toLong())
            out.write(value)
        }

        fun text(field: Int, value: String) = bytes(field, value.toByteArray(Charsets.UTF_8))
        fun message(field: Int, value: Message) = bytes(field, value.build())
        fun build(): ByteArray = out.toByteArray()
    }

    private fun line(text: String, style: Int, color: String? = null, weight: Int? = null) = Message()
        .text(1, text)
        .apply { if (color != null) text(2, color) }
        .apply { if (weight != null) message(5, Message().number(4, weight.toLong()).number(5, 150)) }
        .number(9, style.toLong())

    private fun story(
        id: String,
        kind: Int,
        content: Message,
        title: String = "",
        ground: String? = null,
        playback: Message? = null,
    ): Message {
        val scene = Message()
            .text(3, title)
            .apply { if (ground != null) text(4, ground) }
            .message(2026, Message().message(kind, content))
        val layout = Message()
            .text(1, id)
            .message(6, scene)
            .apply { if (playback != null) message(7, playback) }
        return Message()
            .text(1, "type.googleapis.com/spotify.wrapped.v1.WrappedLayout")
            .message(2, layout)
    }

    private fun feed(vararg items: Message) = Message().apply { items.forEach { message(2, it) } }.build()

    private val songPlayback = Message()
        .text(1, "https://p.scdn.co/mp3-preview/0000000000000000")
        .message(
            7,
            Message()
                .text(1, "Canzone di prova")
                .text(2, "Artista Inventato")
                .text(3, "spotify:track:0123456789abcdefABCDEF")
                .text(4, "https://i.scdn.co/image/ab67616d0000b273000000000000000000000001"),
        )

    // ---- the request ------------------------------------------------------------------------

    @Test fun theRequestIsTheOneSpotifysAppSends() {
        val expected = Message()
            .text(1, "wrapped")
            .message(99, Message().text(1, "itemId").text(2, "intro-1"))
            .bytes(101, ByteArray(0))
            .build()
        assertArrayEquals(expected, WrappedFeed.request())
    }

    // ---- the stories ------------------------------------------------------------------------

    @Test fun readsTheMinutesStoryWithItsColoursSongAndMusic() {
        val minutes = Message()
            .number(1, 43_210)
            .message(2, line("minuti di ascolto", style = 5, color = "#FFC4F2"))
            .message(4, line("Più di quanto pensassi.", style = 7, color = "#FFC4F2"))
        val bytes = feed(story("minutes-1", 21, minutes, title = "I tuoi minuti", ground = "#3D1A5B", playback = songPlayback))

        val stories = WrappedFeed.parse(bytes)

        assertEquals(1, stories.size)
        val read = stories.single()
        assertEquals("minutes-1", read.id)
        assertEquals("I tuoi minuti", read.title)
        assertEquals(0xFF3D1A5BL, read.ground)
        assertEquals(0xFFFFC4F2L, read.accent)
        assertEquals(WrappedFeed.Block.Count(43_210), read.blocks.first())
        assertEquals(
            listOf("minuti di ascolto", "Più di quanto pensassi."),
            read.blocks.filterIsInstance<WrappedFeed.Block.Line>().map { it.text },
        )
        assertEquals("https://p.scdn.co/mp3-preview/0000000000000000", read.audio)
        val song = read.song!!
        assertEquals("spotify:track:0123456789abcdefABCDEF", song.uri)
        assertEquals("Canzone di prova", song.name)
        assertEquals("Artista Inventato", song.artist)
    }

    @Test fun aRankingBecomesRowsWithTheirPlaceNameAndArtist() {
        val ranking = Message()
            .message(1, line("Le tue canzoni preferite", style = 4, color = "#C9F24D", weight = 800))
            .message(2, line("1", style = 6, color = "#C9F24D"))
            .message(3, line("Prima Canzone", style = 6, color = "#C9F24D"))
            .message(4, line("Primo Artista", style = 7, color = "#C9F24D"))
            .message(5, line("2", style = 6, color = "#C9F24D"))
            .message(6, line("Seconda Canzone", style = 6, color = "#C9F24D"))
            .message(7, line("Secondo Artista", style = 7, color = "#C9F24D"))

        val read = WrappedFeed.parse(feed(story("top-songs", 5, ranking, ground = "#0B3D2E"))).single()

        val heading = read.blocks.first() as WrappedFeed.Block.Line
        assertEquals("Le tue canzoni preferite", heading.text)
        assertEquals(800, heading.weight)
        assertEquals(
            listOf(
                WrappedFeed.Block.Row("1", "Prima Canzone", "Primo Artista"),
                WrappedFeed.Block.Row("2", "Seconda Canzone", "Secondo Artista"),
            ),
            read.blocks.filterIsInstance<WrappedFeed.Block.Row>(),
        )
    }

    @Test fun aSentenceWithBlanksIsFilledIn() {
        val sentence = Message()
            .message(1, line("Hai ascoltato $1 artisti diversi in $2 generi", style = 5, color = "#FFFFAA"))
            .message(2, line("123", style = 5, color = "#FFFFAA"))
            .message(2, line("17", style = 5, color = "#FFFFAA"))
            .number(3, 1)
        val content = Message().message(1, sentence)

        val read = WrappedFeed.parse(feed(story("artists-count", 9, content))).single()

        val only = read.blocks.single() as WrappedFeed.Block.Line
        assertEquals("Hai ascoltato 123 artisti diversi in 17 generi", only.text)
        assertEquals(false, only.centered)
    }

    @Test fun gamesHiddenWordsAndRepeatsAreLeftOut() {
        val content = Message()
            // Instructions for a gesture, in white.
            .message(1, line("Tocca per girare", style = 6, color = "#FFFFFF"))
            // The same colour as the ground: hidden in Spotify's app.
            .message(2, line("nascosto", style = 6, color = "#202020"))
            // Pieces of a clock drawn one digit at a time.
            .message(3, line("07", style = 2, color = "#FF8800"))
            .message(4, line("Alle 7 di sera eri sempre qui", style = 5, color = "#FF8800"))
            .message(5, line("Alle 7 di sera eri sempre qui", style = 5, color = "#FF8800"))
        val quiz = Message().message(1, line("Quanti anni ha la tua musica?", style = 4, color = "#FF8800"))
            .message(2, line("Risposta vera", style = 4, color = "#FF8800"))
        val cards = Message().message(1, line("Strappa la carta", style = 4, color = "#FF8800"))

        val stories = WrappedFeed.parse(
            feed(
                story("clock", 8, content, ground = "#202020"),
                // The listening-age quiz: its guess (30/1) is left out, its answer kept.
                story("age", 30, quiz),
                // The top artists' cards to rip open: a game, told again in the next story.
                story("cards", 16, cards),
            ),
        )

        assertEquals(listOf("clock", "age"), stories.map { it.id })
        assertEquals(
            listOf("Alle 7 di sera eri sempre qui"),
            stories[0].blocks.filterIsInstance<WrappedFeed.Block.Line>().map { it.text },
        )
        assertEquals(
            listOf("Risposta vera"),
            stories[1].blocks.filterIsInstance<WrappedFeed.Block.Line>().map { it.text },
        )
    }

    @Test fun aFewCoversAreAPictureOfTheStory() {
        val content = Message()
            .message(1, line("Il tuo album dell'anno", style = 4, color = "#FFD1DC"))
            .message(2, Message().text(1, "https://i.scdn.co/image/ab67616d0000b273000000000000000000000002"))
        val read = WrappedFeed.parse(feed(story("album", 12, content))).single()
        assertEquals(
            WrappedFeed.Block.Covers(listOf("https://i.scdn.co/image/ab67616d0000b273000000000000000000000002")),
            read.blocks.last(),
        )
    }

    @Test fun anythingElseInTheFeedIsSkippedAndGarbageIsNotAStory() {
        val other = Message().text(1, "type.googleapis.com/spotify.watchfeed.v1.Something").message(2, Message().text(1, "x"))
        assertTrue(WrappedFeed.parse(feed(other)).isEmpty())
        assertTrue(WrappedFeed.parse(ByteArray(0)).isEmpty())
        assertTrue(WrappedFeed.parse(byteArrayOf(0x12, 0x7f, 0x01)).isEmpty())
        assertTrue(WrappedFeed.parse("<html>not protobuf</html>".toByteArray()).isEmpty())
        // A message that says it is longer than the answer.
        assertTrue(WrappedFeed.parse(byteArrayOf(0x12, 0xff.toByte(), 0xff.toByte(), 0xff.toByte(), 0x0f)).isEmpty())
    }

    @Test fun aStoryWithoutWordsOrMinutesIsNotShown() {
        val empty = Message().message(1, Message().text(7, "https://example.invalid/no-words"))
        assertTrue(WrappedFeed.parse(feed(story("empty", 3, empty))).isEmpty())
    }

    // ---- the playlists ----------------------------------------------------------------------

    @Test fun findsTheAccountsWrappedPlaylistsOnceEachInOrderWithTheirOwnNames() {
        val first = "spotify:playlist:0000000000000000000001"
        val second = "spotify:playlist:0000000000000000000002"
        val content = Message()
            .message(1, line("La tua playlist", style = 5, color = "#FFFFAA"))
            .message(2, Message().text(3, first))
            .message(3, Message().text(1, "Wrapped Mix inventato").text(3, "$second?si=abc"))
            .message(4, Message().text(1, "https://example.invalid/not-a-name").text(3, first))
        val bytes = feed(story("playlist", 40, content))
        assertEquals(
            listOf(WrappedFeed.Playlist(first, null), WrappedFeed.Playlist(second, "Wrapped Mix inventato")),
            WrappedFeed.playlists(bytes),
        )
        assertTrue(WrappedFeed.playlists(ByteArray(0)).isEmpty())
    }

    @Test fun theYearComesFromTheAnswer() {
        assertEquals(2026, WrappedFeed.year(WrappedProto.yearFeed(2026)))
        assertEquals(2025, WrappedFeed.year(WrappedProto.yearFeed(2025)))
        assertNull(WrappedFeed.year(WrappedProto.yearFeed(null)))
        // Named most often wins: one mention of last year among this year's.
        val content = Message()
            .message(1, line("Il tuo Wrapped 2026 è qui", style = 5, color = "#FFFFAA"))
            .message(2, Message().text(1, "https://campaigns.example.invalid/wrapped-2026/a.webp"))
            .message(3, Message().text(1, "https://campaigns.example.invalid/wrapped-2025/old.webp"))
        assertEquals(2026, WrappedFeed.year(feed(story("intro", 1, content))))
    }

    @Test fun aBlankIsFilledByItsWholeNumber() {
        val sentence = Message()
            .message(1, line("$1 e $10", style = 5, color = "#FFFFAA"))
            .apply { (1..10).forEach { n -> message(2, line("p$n", style = 5, color = "#FFFFAA")) } }
        val read = WrappedFeed.parse(feed(story("blanks", 9, Message().message(1, sentence)))).single()
        assertEquals("p1 e p10", (read.blocks.single() as WrappedFeed.Block.Line).text)
    }

    @Test fun truncatedAnswersNeverFailOnlyLoseTheirEnd() {
        val whole = WrappedProto.yearFeed(2026) + feed(
            story("top", 5, Message().message(1, line("Le tue canzoni", style = 4, color = "#C9F24D"))),
        )
        for (cut in 0..whole.size) {
            val part = whole.copyOf(cut)
            WrappedFeed.parse(part)
            WrappedFeed.playlists(part)
            WrappedFeed.year(part)
        }
    }

    @Test fun randomBytesNeverFail() {
        val random = java.util.Random(20261204)
        repeat(2_000) {
            val bytes = ByteArray(random.nextInt(600)).also(random::nextBytes)
            WrappedFeed.parse(bytes)
            WrappedFeed.playlists(bytes)
            WrappedFeed.year(bytes)
        }
    }

    @Test fun deepNestingIsReadOnlyToALimit() {
        var nested = Message().text(1, "spotify:playlist:0000000000000000000009")
        repeat(5_000) { nested = Message().message(1, nested) }
        val deep = Message().message(1, line("Profondo", style = 5, color = "#FFFFAA")).message(2, nested)
        val bytes = feed(story("deep", 7, deep))
        // No stack overflow; the link far below the limit is not reached.
        assertEquals(listOf("Profondo"), WrappedFeed.parse(bytes).single().blocks.filterIsInstance<WrappedFeed.Block.Line>().map { it.text })
        assertTrue(WrappedFeed.playlists(bytes).isEmpty())
        assertNull(WrappedFeed.year(bytes))
    }

    // ---- small pieces -----------------------------------------------------------------------

    @Test fun coloursAreReadOnlyInTheirTwoShapes() {
        assertEquals(0xFF112233L, WrappedFeed.color("#112233"))
        assertEquals(0x80112233L, WrappedFeed.color("#80112233"))
        assertNull(WrappedFeed.color("112233"))
        assertNull(WrappedFeed.color("#12345"))
        assertNull(WrappedFeed.color("#-12345"))
        assertNull(WrappedFeed.color(null))
    }

    @Test fun ranksAreReadInTheShapesSpotifyWritesThem() {
        assertEquals(1, WrappedFeed.rankOf("1"))
        assertEquals(2, WrappedFeed.rankOf("#2"))
        assertEquals(3, WrappedFeed.rankOf("n. 3"))
        assertEquals(4, WrappedFeed.rankOf("N.4"))
        assertNull(WrappedFeed.rankOf("100"))
        assertNull(WrappedFeed.rankOf("uno"))
    }

    @Test fun talkBackReadsTheWholeStoryInOrder() {
        val story = WrappedFeed.Story(
            id = "s",
            title = "I tuoi minuti",
            accent = null,
            blocks = listOf(
                WrappedFeed.Block.Count(1234),
                WrappedFeed.Block.Line("minuti", 5, null),
                WrappedFeed.Block.Row("1", "Canzone", "Artista"),
                WrappedFeed.Block.Covers(listOf("https://i.scdn.co/image/x")),
            ),
            song = WrappedFeed.Song("spotify:track:x", "Brano", "Autore", null),
        )
        assertEquals(
            "I tuoi minuti. 1.234. minuti. 1. Canzone Artista. Brano, Autore",
            WrappedFeed.spoken(story) { "1.234" },
        )
    }
}
