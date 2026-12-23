// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.components

import android.content.Context
import android.content.Intent
import android.os.Build

/** Hands a page's address to Android's own share sheet. What «Share» does, everywhere (F-8). */
internal fun Context.shareLink(link: String) {
    startActivity(Intent.createChooser(
        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link), null))
}

/** Android 13 shows what was copied by itself; before it, the app has to say so. */
internal fun copyNeedsNotice(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk < 33
