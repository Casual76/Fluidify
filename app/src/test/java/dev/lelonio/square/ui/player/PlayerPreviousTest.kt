package dev.lelonio.square.ui.player

import androidx.media3.common.Player
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerPreviousTest {
    @Test fun firstTrackAllowsPreviousAndSeeksToItsStart() {
        assertTrue(PlaybackState(hasItem = true).canGoPrevious)
        assertEquals(listOf(0L), previousCommands(itemCount = 1, hasPrevious = false))
    }

    @Test fun laterTrackSeeksToThePreviousItem() {
        assertTrue(PlaybackState(hasItem = true, hasPrevious = true).canGoPrevious)
        assertEquals(listOf("previous"), previousCommands(itemCount = 2, hasPrevious = true))
    }

    @Test fun emptyQueueDoesNotSeek() {
        assertFalse(PlaybackState().canGoPrevious)
        assertTrue(previousCommands(itemCount = 0, hasPrevious = false).isEmpty())
    }

    private fun previousCommands(itemCount: Int, hasPrevious: Boolean): List<Any> {
        val commands = mutableListOf<Any>()
        val player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, args ->
            when (method.name) {
                "getMediaItemCount" -> itemCount
                "hasPreviousMediaItem" -> hasPrevious
                "seekToPreviousMediaItem" -> {
                    commands.add("previous")
                    null
                }
                "seekTo" -> {
                    commands.add(requireNotNull(args).single())
                    null
                }
                else -> error("Unexpected player method: ${method.name}")
            }
        } as Player
        player.seekToPreviousOrRestart()
        return commands
    }
}
