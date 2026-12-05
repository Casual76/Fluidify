// SPDX-License-Identifier: GPL-3.0-or-later
// S8: where the source code of the glibc and GCC libraries that Soloist's runtime
// carries can be had. The libraries are Debian's (LGPL-2.1+, GPL-3.0+ with the GCC
// runtime exception) and the licences ask the source to be given with them
// (LICENSES/Square-Soloist.md, soloist/runtime/sources/).
package dev.lelonio.square.ui.settings

import androidx.annotation.StringRes
import dev.lelonio.square.R

/**
 * What the About page says about the source of those libraries, in one of two
 * ways, and the address it gives. Alessio has not decided yet
 * (docs/piano-4.0/soloist/S8-DOMANDE.md, question 1), so [ADDRESS] is a placeholder
 * that nobody can mistake, and **a release build with Soloist does not build while
 * it is there**: `:app:checkSoloistSourcesAddress`, in app/build.gradle.kts, looks
 * for the placeholder in the line below.
 *
 * To finish: write the address in [ADDRESS] (the release page that carries the
 * archive, or the page that tells how to ask for it), and pick [variant].
 */
internal object SoloistSources {
    /** The two texts. Same facts, different promise: a link to a file, or a written offer. */
    enum class Variant(@StringRes val text: Int) {
        /** The archive of sources is attached to each release, and [ADDRESS] is where to get it. */
        ATTACHMENT(R.string.soloist_licences_sources_attachment),

        /** Written offer, valid three years: on request, for no more than the cost of sending; [ADDRESS] is where to ask. */
        OFFER(R.string.soloist_licences_sources_offer),
    }

    /** Which text the About page shows (question 1 of S8-DOMANDE.md: the attachment is the recommended one). */
    val variant: Variant = Variant.ATTACHMENT

    /** The address to give. The marker is searched for by the release gate: keep this line as it is until the address is known. */
    const val ADDRESS = "[SEGNAPOSTO: INDIRIZZO DEI SORGENTI DA DECIDERE]"

    /** True while [ADDRESS] is still the marker. */
    val isPlaceholder: Boolean get() = ADDRESS.startsWith("[SEGNAPOSTO")

    /** The address as something the phone can open, or null (the marker, or a contact that is not a web link). */
    val link: String? get() = ADDRESS.takeIf { it.startsWith("https://") }
}
