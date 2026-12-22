// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.testing

import dev.lelonio.square.nativecore.NativeBridge
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/**
 * The engine's side of an account, without the engine: what a test says when a song is put in Liked Songs, and what a
 * song is called. Everything else native answers nothing.
 */
@Implements(NativeBridge::class)
internal class NativeAccount {
    @Implementation fun isConnected(): Boolean = connected()
    @Implementation fun setLiked(trackUri: String, liked: Boolean) = write(trackUri, liked)
    @Implementation fun tracksMetadata(urisJson: String): String = metadata(urisJson)

    companion object {
        var connected: () -> Boolean = { true }
        var write: (String, Boolean) -> Unit = { _, _ -> }
        var metadata: (String) -> String = { "[]" }
    }
}
