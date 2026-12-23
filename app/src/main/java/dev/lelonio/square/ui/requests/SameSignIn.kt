// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.requests

import dev.lelonio.square.data.AccountLocalDataCoordinator

/**
 * «Is it the same person?», asked at every change of access: the network going and coming back makes another access
 * of the same sign-in, and then what is on screen stays; anything else is somebody else, and it goes.
 *
 * Another account is somebody else even when nobody was out in between, and so is the same account signed in again.
 */
internal class SameSignIn {
    @Volatile private var last: Any? = null

    /** Whether [access] is of the sign-in of the time before. From here on it is the one to compare with. */
    fun still(access: AccountLocalDataCoordinator.Access?): Boolean {
        val owner = access?.let(I07RequestProof::ownerOf)
        return (owner != null && owner == last).also { last = owner }
    }

    /** Whether what is held is [access]'s. */
    fun holds(access: AccountLocalDataCoordinator.Access): Boolean = I07RequestProof.ownerOf(access) == last
}
