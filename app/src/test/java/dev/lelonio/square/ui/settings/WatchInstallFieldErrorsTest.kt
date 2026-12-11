// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.settings

import dev.lelonio.square.R
import dev.lelonio.square.wear.install.WatchInstaller.Reason
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Salto Estetico in the watch install: each error under the field it is about, in the engine's
 * pill when it is short enough for it. The checks made on pressing «Install» stay where they were;
 * of the install's own failures only the two that are about one field move under it, and a pairing
 * that failed for an unknown reason is never pinned on the code.
 */
class WatchInstallFieldErrorsTest {
    private fun errors(
        addressInvalid: Boolean = false,
        codeInvalid: Boolean = false,
        failure: Reason? = null,
        codeTypedSince: Boolean = false,
        connectTypedSince: Boolean = false,
    ) = watchInstallFieldErrors(addressInvalid, codeInvalid, failure, codeTypedSince, connectTypedSince)

    @Test fun `nothing wrong, no pill`() {
        assertEquals(WatchInstallFieldErrors(null, null, null), errors())
    }

    @Test fun `the checks on pressing Install stay on their fields`() {
        assertEquals(
            WatchInstallFieldErrors(R.string.watch_install_not_found, R.string.salto_watch_code_invalid, null),
            errors(addressInvalid = true, codeInvalid = true),
        )
    }

    @Test fun `a refused code goes under the code, until the code is typed in`() {
        assertEquals(R.string.salto_watch_code_invalid, errors(failure = Reason.WRONG_CODE).code)
        assertEquals(null, errors(failure = Reason.WRONG_CODE, codeTypedSince = true).code)
        // Typing elsewhere does not take it away.
        assertEquals(R.string.salto_watch_code_invalid, errors(failure = Reason.WRONG_CODE, connectTypedSince = true).code)
    }

    @Test fun `a Wireless debugging port never heard goes under that address, until it is typed`() {
        assertEquals(R.string.watch_install_not_found, errors(failure = Reason.NOT_FOUND).connect)
        assertEquals(null, errors(failure = Reason.NOT_FOUND, connectTypedSince = true).connect)
        assertEquals(null, errors(failure = Reason.NOT_FOUND).address)
    }

    @Test fun `failures about the whole attempt stay in the line under the fields`() {
        for (reason in listOf(
            Reason.NETWORK, Reason.TIMEOUT, Reason.REFUSED, Reason.NO_APK, Reason.NO_RELEASE, Reason.INSTALL_FAILED,
            Reason.UNKNOWN,
        )) {
            assertEquals(reason.name, WatchInstallFieldErrors(null, null, null), errors(failure = reason))
        }
    }

    @Test fun `only the short code message takes the pill, the long ones stay the red line`() {
        assertEquals(
            dev.antigravity.fluidengine.ui.fluid.FluidTextFieldErrorStyle.Pill,
            dev.lelonio.square.ui.components.fieldErrorStyle(R.string.salto_watch_code_invalid),
        )
        for (long in listOf(R.string.watch_install_not_found, R.string.watch_install_wrong_code, null)) {
            assertEquals(
                dev.antigravity.fluidengine.ui.fluid.FluidTextFieldErrorStyle.Inline,
                dev.lelonio.square.ui.components.fieldErrorStyle(long),
            )
        }
    }
}
