// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.wear.install

import dev.lelonio.square.wear.install.WatchInstaller.Reason
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeoutException
import javax.net.ssl.SSLHandshakeException
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Salto Estetico review: a failure to pair is a wrong code only when libadb says the exchange after
 * the handshake failed. Any other failure that is not the network or a timeout is [Reason.UNKNOWN],
 * which stays in the line under the fields and never turns the code field red.
 */
class WatchPairingFailureTest {
    @Test fun `the exchange failing after the handshake is a wrong code`() {
        assertEquals(Reason.WRONG_CODE, watchPairingFailure(IOException("Could not exchange peer info.")))
        assertEquals(Reason.WRONG_CODE, watchPairingFailure(IOException("Exchanging message wasn't successful.")))
        assertEquals(Reason.WRONG_CODE, watchPairingFailure(EOFException()))
        // Wrapped, as runCatching around the library can hand it over.
        assertEquals(
            Reason.WRONG_CODE,
            watchPairingFailure(RuntimeException("pair", IOException("Could not exchange peer info."))),
        )
    }

    @Test fun `the network and the clock are said for what they are`() {
        assertEquals(Reason.TIMEOUT, watchPairingFailure(SocketTimeoutException()))
        assertEquals(Reason.TIMEOUT, watchPairingFailure(IOException("x", TimeoutException())))
        assertEquals(Reason.NETWORK, watchPairingFailure(ConnectException("refused")))
        assertEquals(Reason.NETWORK, watchPairingFailure(IOException("x", ConnectException())))
    }

    @Test fun `anything else is unknown, not a wrong code`() {
        assertEquals(Reason.UNKNOWN, watchPairingFailure(SSLHandshakeException("handshake")))
        assertEquals(Reason.UNKNOWN, watchPairingFailure(IOException("Connection is not ready yet.")))
        assertEquals(Reason.UNKNOWN, watchPairingFailure(IOException("Connection closed with errors.")))
        assertEquals(Reason.UNKNOWN, watchPairingFailure(IllegalStateException("anything")))
    }
}
