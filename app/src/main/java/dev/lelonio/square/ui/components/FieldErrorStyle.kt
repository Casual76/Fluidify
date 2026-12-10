// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.components

import androidx.annotation.StringRes
import dev.antigravity.fluidengine.ui.fluid.FluidTextFieldErrorStyle
import dev.lelonio.square.R

/**
 * The messages a field may show in the engine's error pill (Salto Estetico, F8.142b).
 *
 * The pill holds two lines and then cuts the rest with an ellipsis, where the red line under the
 * field it replaces wraps as far as it needs. So only a message that stays within two lines at 200%
 * text on a 360 dp phone, in all eight languages, goes in the pill: `SaltoNarrowPhoneTest` proves it
 * for every entry here. Every other message stays the red line, whole. Once the engine's pill grows
 * with its text (requested as SE-5), the long messages can come back to it.
 */
internal val PillSafeFieldErrors: Set<Int> = setOf(
    R.string.salto_watch_code_invalid,
)

/** The pill for a message known to fit it, the red line for anything else (or for no message). */
internal fun fieldErrorStyle(@StringRes message: Int?): FluidTextFieldErrorStyle =
    if (message != null && message in PillSafeFieldErrors) FluidTextFieldErrorStyle.Pill else FluidTextFieldErrorStyle.Inline
