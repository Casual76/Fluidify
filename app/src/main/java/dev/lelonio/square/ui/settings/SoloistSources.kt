// SPDX-License-Identifier: GPL-3.0-or-later
// S8: where the source code of the glibc and GCC libraries that Soloist's runtime
// carries can be had. The libraries are Debian's (LGPL-2.1+, GPL-3.0+ with the GCC
// runtime exception) and the licences ask the source to be given with them
// (LICENSES/Square-Soloist.md, soloist/runtime/sources/).
package dev.lelonio.square.ui.settings

import androidx.annotation.StringRes
import dev.lelonio.square.R

/**
 * The About page links to the GitHub releases that carry the runtime source archive.
 * The release guard in app/build.gradle.kts rejects the placeholder form of [ADDRESS].
 */
internal object SoloistSources {
    /** The two texts. Same facts, different promise: a link to a file, or a written offer. */
    enum class Variant(@StringRes val text: Int) {
        /** The archive of sources is attached to each release, and [ADDRESS] is where to get it. */
        ATTACHMENT(R.string.soloist_licences_sources_attachment),

        /** Written offer, valid three years: on request, for no more than the cost of sending; [ADDRESS] is where to ask. */
        OFFER(R.string.soloist_licences_sources_offer),
    }

    /** Each release that includes Soloist carries the corresponding source archive. */
    val variant: Variant = Variant.ATTACHMENT

    const val ADDRESS = "https://github.com/Casual76/Fluidify/releases"

    /** True while [ADDRESS] is still the marker. */
    val isPlaceholder: Boolean get() = ADDRESS.startsWith("[SEGNAPOSTO")

    /** The address as something the phone can open, or null (the marker, or a contact that is not a web link). */
    val link: String? get() = ADDRESS.takeIf { it.startsWith("https://") }
}
