// SPDX-License-Identifier: GPL-3.0-or-later
// Soloist's long work in the engine's activity pill (F6B.10): the download of
// the build and the pairing, followed from any page of the settings (S6).
package dev.lelonio.square.ui.soloist

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivity
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityHost
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityOutcome
import dev.antigravity.fluidengine.ui.fluid.activity.LocalFluidActivityHostState
import dev.antigravity.fluidengine.ui.fluid.activity.LocalFluidActivityLabels
import dev.antigravity.fluidengine.ui.fluid.activity.rememberFluidActivityHostState
import dev.lelonio.square.R
import dev.lelonio.square.playback.soloist.Soloist
import dev.lelonio.square.playback.soloist.SoloistRuntime
import dev.lelonio.square.playback.soloist.SoloistSwitch

/**
 * The activity pill for [content]: the app's own host if it has one (one pill
 * for the app, Alessio's choice), else one for the settings, where Soloist's
 * work is started. Until the app has a host at its root, the pill shows on
 * the settings' bars only.
 */
@Composable
internal fun SoloistActivityScope(content: @Composable () -> Unit) {
    val choice by SoloistSwitch.state.collectAsStateWithLifecycle()
    // Moved, not composed again, when Soloist is switched on or off: the page keeps its state.
    val moving = remember { movableContentOf { inner: @Composable () -> Unit -> inner() } }
    if (LocalFluidActivityHostState.current != null || !SoloistRuntime.packaged || !choice.wanted) {
        moving(content)
    } else {
        FluidActivityHost(rememberFluidActivityHostState()) { moving(content) }
    }
}

/**
 * Publishes the download and the pairing while they run, and their outcome.
 * Nothing for those who do not use Soloist: Soloist is not made here unless
 * it is switched on.
 */
@Composable
internal fun SoloistActivities() {
    val choice by SoloistSwitch.state.collectAsStateWithLifecycle()
    if (!SoloistRuntime.packaged || !choice.wanted) return
    val host = LocalFluidActivityHostState.current ?: return
    val context = LocalContext.current
    val soloist = remember { Soloist.get(context) }
    val progress by SoloistSetup.progress.collectAsStateWithLifecycle()
    val status by soloist.engine.status.collectAsStateWithLifecycle()

    val labels = LocalFluidActivityLabels.current
    val downloading = stringResource(R.string.soloist_activity_download)
    val downloaded = stringResource(R.string.soloist_activity_downloaded)
    val downloadFailed = stringResource(R.string.soloist_problem_download)
    // Only what was shown has an outcome: opening the settings says nothing about a download.
    val shown = remember { mutableSetOf<String>() }
    LaunchedEffect(progress.downloading, progress.downloadFailed, labels) {
        when {
            progress.downloading -> {
                host.publish(FluidActivity.sync(id = DOWNLOAD, title = downloading, onOpen = SoloistSetup::openGuide, labels = labels))
                shown += DOWNLOAD
            }
            DOWNLOAD !in shown -> Unit
            progress.downloadFailed -> host.finish(DOWNLOAD, FluidActivityOutcome.failed(downloadFailed))
            else -> host.finish(DOWNLOAD, FluidActivityOutcome.succeeded(downloaded))
        }
        if (!progress.downloading) shown -= DOWNLOAD
    }

    val pairing = stringResource(R.string.soloist_activity_pairing)
    val paired = stringResource(R.string.soloist_guide_paired)
    val name = remember { soloist.connectName() }
    LaunchedEffect(status.pairing, status.loggedIn, labels) {
        when {
            status.pairing -> {
                host.publish(
                    FluidActivity.sync(
                        id = PAIRING,
                        labels = labels,
                        title = pairing,
                        detail = name,
                        onCancel = { SoloistSetup.cancelPairing(context) },
                        onOpen = SoloistSetup::openGuide,
                    ),
                )
                shown += PAIRING
            }
            PAIRING !in shown -> Unit
            status.loggedIn -> host.finish(PAIRING, FluidActivityOutcome.succeeded(paired))
            else -> host.remove(PAIRING)
        }
        if (!status.pairing) shown -= PAIRING
    }
}

private const val DOWNLOAD = "soloist-download"
private const val PAIRING = "soloist-pairing"
