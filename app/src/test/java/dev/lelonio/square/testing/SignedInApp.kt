// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.testing

import android.content.Context
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.auth.LocalSpotifyAuthority
import dev.lelonio.square.auth.TokenStore
import dev.lelonio.square.auth.WebApiAccount
import dev.lelonio.square.data.AccountLocalDataFixture
import dev.lelonio.square.data.Gateway
import dev.lelonio.square.data.LikedTracks
import dev.lelonio.square.data.PathfinderKeys
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.ShadowApplication

/**
 * The real application with a made-up account in it, and nothing of its start.
 *
 * For the tests that go through what the screens call (the view model, a section that reads the account), without
 * a session, a network or a sign-in. [account] and [likedTracks] are the test's; set them before the first use.
 */
@Implements(SquareApplication::class)
internal class SignedInApp : ShadowApplication() {
    @RealObject lateinit var app: SquareApplication

    @Implementation fun onCreate() = Unit

    private fun emptyStore(name: String) = TokenStore(app.getSharedPreferences(name, Context.MODE_PRIVATE),
        name, { "test" }, { _, _ -> error("No sign-in in this test") }, { 0L })
    private val playback by lazy { emptyStore("empty-playback") }
    private val web by lazy {
        WebApiAccount(app.getSharedPreferences("web", Context.MODE_PRIVATE),
            LocalSpotifyAuthority.forContext(app)) { _, _ -> emptyStore("empty-web") }
    }

    @Implementation fun getTokenStore() = playback
    @Implementation fun getWebApi() = web
    @Implementation fun getAccountLocalData() = account.accounts
    @Implementation fun getLikedTracks() = likedTracks
    private val library by lazy { Gateway(PathfinderKeys(app)) }
    @Implementation fun getGateway() = library

    companion object {
        lateinit var account: AccountLocalDataFixture
        lateinit var likedTracks: LikedTracks
    }
}
