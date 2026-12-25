// SPDX-License-Identifier: GPL-3.0-or-later
// The Soloist page and Soloist's rows elsewhere in the settings (S6). Square
// had the account, «works for N more days» and the last error in its settings
// (1e8b5716, 82820389); the rest (engine and why, lossless and bit-perfect,
// the log that may leave the phone) is Fluidify's.
package dev.lelonio.square.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.foundation.lab.FluidExperimentStatus
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.fluid.lab.FluidExperimentsGroup
import dev.antigravity.fluidengine.ui.fluid.lab.fluidLabLabels
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.lelonio.square.FluidifyExperiments
import dev.lelonio.square.R
import dev.lelonio.square.playback.SoloistQueueProbe
import dev.lelonio.square.playback.soloist.BitPerfectBlock
import dev.lelonio.square.playback.soloist.FallbackReason
import dev.lelonio.square.playback.soloist.QualityChoice
import dev.lelonio.square.playback.soloist.QualitySettings
import dev.lelonio.square.playback.soloist.Soloist
import dev.lelonio.square.playback.soloist.SoloistCacheResult
import dev.lelonio.square.playback.soloist.SoloistDownloads
import dev.lelonio.square.playback.soloist.SoloistSettings
import dev.lelonio.square.playback.soloist.SoloistGuide
import dev.lelonio.square.playback.soloist.SoloistPageState
import dev.lelonio.square.playback.soloist.SoloistPlayingEngine
import dev.lelonio.square.playback.soloist.SoloistQuality
import dev.lelonio.square.playback.soloist.SoloistQualityPolicy
import dev.lelonio.square.playback.soloist.SoloistRuntime
import dev.lelonio.square.playback.soloist.SoloistSwitch
import dev.lelonio.square.ui.soloist.SoloistSetup
import dev.lelonio.square.ui.soloist.rememberSoloistGuideState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import dev.lelonio.square.playback.soloist.SoloistGuideState

/** Whether the Soloist rows are shown at all: a build that carries Soloist, and Soloist switched on in the Lab. */
@Composable
internal fun soloistOn(): Boolean {
    val choice by SoloistSwitch.state.collectAsStateWithLifecycle()
    return SoloistRuntime.packaged && choice.wanted
}

/** The page's state, read again every two seconds while it is on screen (off the main thread). */
@Composable
private fun rememberSoloistPage(): SoloistPageState? {
    val context = LocalContext.current
    val page by produceState<SoloistPageState?>(null) {
        while (true) {
            value = withContext(Dispatchers.IO) { runCatching { SoloistSetup.page(context) }.getOrNull() }
            delay(2_000)
        }
    }
    return page
}

/** The Soloist page: who plays and why, lossless and bit-perfect, account and build, what to do, the log. */
@Composable
internal fun SoloistPageContent(
    page: SoloistPageState? = rememberSoloistPage(),
    guide: SoloistGuideState? = rememberSoloistGuideState(active = true),
) {
    val context = LocalContext.current
    var confirmForget by remember { mutableStateOf(false) }
    var showAccount by remember(page?.account) { mutableStateOf(false) }

    Section(stringResource(R.string.soloist_section_now)) {
        InfoRow(
            stringResource(R.string.soloist_plays_with),
            when (page?.engine) {
                SoloistPlayingEngine.SOLOIST -> stringResource(R.string.soloist_engine_soloist)
                SoloistPlayingEngine.BUILT_IN -> stringResource(R.string.soloist_engine_builtin)
                null -> "…"
            },
        )
        page?.takeIf { it.engine == SoloistPlayingEngine.BUILT_IN }?.reason?.let { reason ->
            FluidListDivider()
            InfoRow(stringResource(R.string.soloist_why), stringResource(reasonText(reason)))
        }
        FluidListDivider()
        InfoRow(
            stringResource(R.string.soloist_lossless),
            when (page?.lossless) {
                null -> "…"
                true -> stringResource(R.string.soloist_yes)
                false -> stringResource(R.string.soloist_no)
            },
        )
        FluidListDivider()
        InfoRow(
            stringResource(R.string.soloist_bit_perfect),
            when {
                page == null -> "…"
                page.bitPerfect -> stringResource(R.string.soloist_yes)
                else -> stringResource(R.string.soloist_no_because, stringResource(blockText(page.bitPerfectBlock)))
            },
        )
    }

    Section(stringResource(R.string.soloist_section_account)) {
        val account = page?.account
        // «…» until it has been read, on every row: it said «No», «—» and «Not downloaded» meanwhile (G3-25).
        when {
            page == null -> InfoRow(stringResource(R.string.soloist_account), "…")
            account == null && page.pairedWhileIdle ->
                InfoRow(stringResource(R.string.soloist_account), stringResource(R.string.soloist_guide_pair_title_connected))
            account == null -> InfoRow(stringResource(R.string.soloist_account), "—")
            showAccount -> InfoRow(stringResource(R.string.soloist_account), account)
            else -> ActionRow(stringResource(R.string.soloist_show_account)) { showAccount = true }
        }
        FluidListDivider()
        InfoRow(stringResource(R.string.soloist_build),
            if (page == null) "…" else page.buildSha ?: stringResource(R.string.soloist_build_none))
        FluidListDivider()
        InfoRow(
            stringResource(R.string.soloist_days_left),
            page?.daysLeft?.let { days ->
                pluralStringResource(
                    if (page.daysEstimated) R.plurals.soloist_days_estimated else R.plurals.soloist_days,
                    days,
                    days,
                )
            } ?: if (page == null) "…" else "—",
        )
        page?.lastError?.let { error ->
            FluidListDivider()
            InfoRow(stringResource(R.string.soloist_last_error), error.take(200))
        }
    }

    // Only the ones there is a reason for, and no empty group when there is none (G3-25).
    val toDo = buildList<@Composable () -> Unit> {
        if (guide != null && !guide.complete) add {
            ActionRow(stringResource(R.string.soloist_continue_setup)) { SoloistSetup.openGuide() }
        }
        if (page?.canRetry == true || guide?.problem != null) add {
            ActionRow(stringResource(R.string.soloist_retry)) { SoloistSetup.retry(context) }
        }
        if ((page?.daysLeft ?: Int.MAX_VALUE) <= dev.lelonio.square.playback.soloist.SoloistRenewal.ASK_DAYS) add {
            ActionRow(stringResource(R.string.soloist_update_now)) { SoloistSetup.updateNow(context) }
        }
        if (page?.canForget == true) add {
            ActionRow(stringResource(R.string.soloist_forget), destructive = true) { confirmForget = true }
        }
    }
    if (toDo.isNotEmpty()) Section(null) {
        toDo.forEachIndexed { index, row ->
            if (index > 0) FluidListDivider()
            row()
        }
    }

    SoloistCacheSection()
    SoloistQueueProbe.Row()
    SoloistLogSection()

    if (confirmForget) {
        FluidAlert(
            onDismissRequest = { confirmForget = false },
            title = stringResource(R.string.soloist_forget_title),
            message = stringResource(R.string.soloist_forget_message),
            actions = listOf(
                FluidAlertAction(stringResource(R.string.soloist_cancel), onClick = { confirmForget = false }),
                FluidAlertAction(
                    stringResource(R.string.soloist_forget),
                    onClick = {
                        confirmForget = false
                        SoloistSetup.forget(context)
                    },
                    emphasis = FluidAlertAction.Emphasis.Destructive,
                ),
            ),
        )
    }
}

/** How the cleaning went, or what the button would delete: nothing while there is no button (G3b-18). */
internal fun soloistCacheNote(clearing: Boolean, outcome: SoloistCacheResult?, bytes: Long?): Int? = when {
    clearing -> R.string.soloist_cache_clearing
    outcome == SoloistCacheResult.BUSY -> R.string.soloist_cache_busy
    outcome == SoloistCacheResult.ERROR -> R.string.soloist_cache_error
    outcome == SoloistCacheResult.CLEARED -> R.string.soloist_cache_cleared
    (bytes ?: 0L) > 0 -> R.string.soloist_cache_note
    else -> null
}

@Composable
internal fun SoloistCacheSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var outcome by remember { mutableStateOf<SoloistCacheResult?>(null) }
    var bytes by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(context) {
        bytes = withContext(Dispatchers.IO) { runCatching { Soloist.get(context).engine.playbackCacheBytes() }.getOrNull() }
    }
    val note = soloistCacheNote(clearing, outcome, bytes)
    Section(stringResource(R.string.soloist_cache_title), footnote = note?.let { stringResource(it) }) {
        InfoRow(stringResource(R.string.soloist_cache_used), bytes?.let {
            android.text.format.Formatter.formatShortFileSize(context, it)
        } ?: "—")
        if (!clearing && (bytes ?: 0L) > 0) {
            FluidListDivider()
            ActionRow(stringResource(R.string.soloist_cache_clear), destructive = true) { confirm = true }
        }
    }
    if (confirm) FluidAlert(
        onDismissRequest = { confirm = false },
        title = stringResource(R.string.soloist_cache_clear),
        message = stringResource(R.string.soloist_cache_note),
        actions = listOf(
            FluidAlertAction(stringResource(R.string.soloist_cancel), onClick = { confirm = false }),
            FluidAlertAction(stringResource(R.string.soloist_cache_clear), onClick = {
                confirm = false
                clearing = true
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        val engine = Soloist.get(context).engine
                        engine.clearPlaybackCache() to engine.playbackCacheBytes()
                    }
                    outcome = result.first
                    bytes = result.second
                    clearing = false
                }
            }, emphasis = FluidAlertAction.Emphasis.Destructive),
        ),
    )
}

/** The log as it may leave the phone (no account, SHAs cut, long numbers grouped), with «Copy». */
@Composable
private fun SoloistLogSection() {
    val context = LocalContext.current
    val log by produceState("") {
        while (true) {
            value = withContext(Dispatchers.IO) { runCatching { SoloistSetup.shareableLog(context) }.getOrDefault("") }
            delay(3_000)
        }
    }
    // Said on the row for a moment: nothing answered the tap (M-6).
    var copied by remember { mutableIntStateOf(0) }
    LaunchedEffect(copied) { if (copied > 0) { delay(COPIED_MS); copied = 0 } }
    // The note about what the log leaves out is the log's: it stood alone at the end of the page (G3-12).
    Section(stringResource(R.string.soloist_log), footnote = stringResource(R.string.soloist_page_note)) {
        ActionRow(
            stringResource(if (copied > 0) R.string.settings_copied else R.string.soloist_log_copy),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(ClipData.newPlainText("Soloist", log))
            copied++
        }
        FluidListDivider()
        Text(
            log.lines().takeLast(40).joinToString("\n").ifEmpty { stringResource(R.string.soloist_log_empty) },
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}

private const val COPIED_MS = 2_500L

private fun reasonText(reason: FallbackReason): Int = when (reason) {
    FallbackReason.NOT_WANTED -> R.string.soloist_reason_not_wanted
    FallbackReason.UNSUPPORTED -> R.string.soloist_reason_unsupported
    FallbackReason.SUSPENDED -> R.string.soloist_reason_suspended
    FallbackReason.NO_KEY -> R.string.soloist_reason_no_key
    FallbackReason.NO_BINARY -> R.string.soloist_reason_no_binary
    FallbackReason.NOT_SIGNED_IN -> R.string.soloist_reason_not_signed_in
    FallbackReason.OTHER_ACCOUNT -> R.string.soloist_problem_other_account
    FallbackReason.NO_CONTROL -> R.string.soloist_problem_no_control
    FallbackReason.GAVE_UP -> R.string.soloist_problem_not_starting
    FallbackReason.EXPIRED -> R.string.soloist_reason_expired
    FallbackReason.OFFLINE -> R.string.soloist_reason_offline
    FallbackReason.DOWNLOADED_TRACK -> R.string.soloist_reason_downloaded
    FallbackReason.LOCAL_FILE -> R.string.soloist_reason_local_file
}

private fun blockText(block: BitPerfectBlock?): Int = when (block) {
    BitPerfectBlock.NOT_PLAYING, null -> R.string.soloist_block_not_playing
    BitPerfectBlock.NOT_LOSSLESS -> R.string.soloist_block_not_lossless
    BitPerfectBlock.NORMALIZATION -> R.string.soloist_block_normalization
    BitPerfectBlock.MIXED_BY_ANDROID -> R.string.soloist_block_mixed
}

/**
 * A way out of the built-in player's quality choices, never a fourth bitrate.
 * The Lab owns both requirements (ARM64 and packaged runtime), the remote flags
 * and the confirmation. Don't touch Soloist or its vault until it's enabled.
 */
@Composable
internal fun SoloistLosslessRow(
    lab: FluidLab,
    guideComplete: @Composable () -> Boolean? = { rememberSoloistGuideState(active = true)?.complete },
) {
    val state by lab.state.collectAsStateWithLifecycle()
    val key = FluidifyExperiments.SOLOIST_KEY
    if (lab.experiment(key) == null || state.status(key) != FluidExperimentStatus.Available) return
    val enabled = state.isActive(key)
    // Don't flash an invitation while reading an already completed setup.
    if (enabled && guideComplete() != false) return

    var showLab by rememberSaveable(enabled) { mutableStateOf(false) }
    FluidListDivider()
    FluidListRow(
        title = stringResource(R.string.soloist_quality_lossless),
        subtitle = stringResource(R.string.soloist_lossless_hint),
        onClick = { if (enabled) SoloistSetup.openGuide() else showLab = true },
    )
    if (!enabled) {
        val words = fluidLabLabels(FluidifyExperiments.LabWords)
        FluidGlassSheet(
            visible = showLab,
            onDismissRequest = { showLab = false },
            paneTitle = words.sectionTitle,
            detents = setOf(FluidSheetDetent.Medium, FluidSheetDetent.Large),
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                SectionFrame(words.sectionTitle, footnote = words.sectionFootnote) {
                    FluidExperimentsGroup(lab, labels = words)
                }
            }
        }
    }
}

/** The choices offered for each network, in Spotify's order (the words are Spotify's too). */
internal val SoloistQualityChoices: List<QualityChoice> =
    listOf(QualityChoice.Automatic) + SoloistQuality.entries.map { QualityChoice.Fixed(it) }

internal fun qualityLabel(choice: QualityChoice): Int = when (choice) {
    QualityChoice.Automatic -> R.string.quality_auto
    is QualityChoice.Fixed -> qualityLabel(choice.quality)
}

internal fun qualityLabel(quality: SoloistQuality): Int = when (quality) {
    SoloistQuality.NORMAL -> R.string.soloist_quality_normal
    SoloistQuality.HIGH -> R.string.soloist_quality_high
    SoloistQuality.VERY_HIGH -> R.string.soloist_quality_very_high
    SoloistQuality.LOSSLESS -> R.string.soloist_quality_lossless
}

/**
 * Soloist's quality, on the Playback page above the built-in player's: one
 * choice for Wi-Fi and one for mobile data, as in Spotify (Alessio, D4).
 * Shown only while Soloist is on. The built-in player's quality stays below,
 * and is what downloads, offline and the fallback play at.
 */
@Composable
internal fun SoloistQualitySection() {
    val context = LocalContext.current
    val settings = remember { Soloist.get(context).settings }
    var chosen by remember { mutableStateOf(settings.quality) }
    val save: (QualitySettings) -> Unit = { next ->
        chosen = next
        settings.quality = next
        // Soloist reads its quality when it starts: a new run when nothing plays (S4's rule).
        Thread { runCatching { Soloist.get(context).engine.checkQuality() } }.start()
    }
    QualityGroup(R.string.soloist_quality_wifi, chosen.wifi, network = false) { save(chosen.copy(wifi = it)) }
    QualityGroup(R.string.soloist_quality_mobile, chosen.mobile, network = true) { save(chosen.copy(mobile = it)) }
    SoloistDownloadChoices(settings)
}

@Composable
internal fun SoloistDownloadChoices(settings: SoloistSettings) {
    val choice by settings.downloads.collectAsStateWithLifecycle()
    val note = when (choice) {
        SoloistDownloads.WIFI -> R.string.soloist_downloads_wifi_note
        SoloistDownloads.ONLINE -> R.string.soloist_downloads_always_note
        SoloistDownloads.NEVER -> R.string.soloist_downloads_never_note
    }
    Section(stringResource(R.string.soloist_downloads_prefer), footnote = stringResource(note), choices = true) {
        SoloistDownloads.entries.forEachIndexed { index, option ->
            if (index > 0) FluidListDivider()
            val label = when (option) {
                SoloistDownloads.WIFI -> R.string.soloist_downloads_wifi
                SoloistDownloads.ONLINE -> R.string.soloist_downloads_always
                SoloistDownloads.NEVER -> R.string.soloist_downloads_never
            }
            ChoiceRow(stringResource(label), choice == option) { settings.setDownloads(option) }
        }
    }
}

@Composable
private fun QualityGroup(title: Int, chosen: QualityChoice, network: Boolean, onChoose: (QualityChoice) -> Unit) {
    // What «Automatic» means on this network, said rather than guessed.
    val auto = SoloistQualityPolicy.effective(
        QualitySettings(),
        dev.lelonio.square.playback.soloist.QualityNetwork(metered = network),
    )
    Section(
        title = stringResource(title),
        footnote = stringResource(
            if (network) R.string.soloist_quality_mobile_note else R.string.soloist_quality_wifi_note,
            stringResource(qualityLabel(auto)),
        ),
        choices = true,
    ) {
        SoloistQualityChoices.forEachIndexed { index, choice ->
            if (index > 0) FluidListDivider()
            ChoiceRow(stringResource(qualityLabel(choice)), selected = choice == chosen) { onChoose(choice) }
        }
    }
}

/**
 * Soloist's credits, on the About page of a build that carries it: Square's
 * code (GPL), the glibc and GCC runtime it ships (with where their sources
 * are), and Soloist itself, which stays Spotify's and is never in the APK.
 */
@Composable
internal fun SoloistLicencesSection() {
    if (!SoloistRuntime.packaged) return
    val uri = LocalUriHandler.current
    // Every row goes to the browser, so every one has the arrow that says so. No limit of lines: with large text the
    // rows ended in «…» just where they say where the sources are.
    Section(stringResource(R.string.soloist_licences), footnote = stringResource(R.string.soloist_licences_spotify)) {
        FluidListRow(
            title = "Square (Lelonio) — GPL-3.0-or-later",
            subtitle = stringResource(R.string.soloist_licences_square),
            onClick = { runCatching { uri.openUri(SOLOIST_LICENCE_URL) } },
            badge = { LeavesArrow() },
            disclosure = false,
            subtitleMaxLines = Int.MAX_VALUE,
        )
        FluidListDivider()
        FluidListRow(
            title = "GNU C Library 2.41 (Debian) — LGPL-2.1-or-later",
            subtitle = stringResource(R.string.soloist_licences_glibc),
            onClick = { runCatching { uri.openUri(GLIBC_SOURCE_URL) } },
            badge = { LeavesArrow() },
            disclosure = false,
            subtitleMaxLines = Int.MAX_VALUE,
        )
        FluidListDivider()
        FluidListRow(
            title = "GCC runtime (libgcc_s, libatomic) — GPL-3.0 + GCC RLE 3.1",
            subtitle = stringResource(R.string.soloist_licences_gcc),
            onClick = { runCatching { uri.openUri(GCC_SOURCE_URL) } },
            badge = { LeavesArrow() },
            disclosure = false,
            subtitleMaxLines = Int.MAX_VALUE,
        )
        FluidListDivider()
        // Where the source of the two libraries above can be had, in whichever of the two
        // texts Alessio picks (S8-DOMANDE.md, question 1). The address is a placeholder
        // until he decides: see SoloistSources.
        val sourcesLink = SoloistSources.link
        val openSources: (() -> Unit)? = sourcesLink?.let { target ->
            val open: () -> Unit = { runCatching { uri.openUri(target) } }
            open
        }
        FluidListRow(
            title = stringResource(R.string.soloist_licences_sources_title),
            subtitle = stringResource(SoloistSources.variant.text, SoloistSources.ADDRESS),
            onClick = openSources,
            subtitleMaxLines = Int.MAX_VALUE,
            badge = if (openSources != null) ({ LeavesArrow() }) else null,
            disclosure = false,
        )
        // Google's code scanner for the Jam, only in the builds that carry it (-Pfluidify.jamScanner=true; S7 review, point 1).
        dev.lelonio.square.ui.player.JamScanner.licences.forEach { (name, licence) ->
            FluidListDivider()
            FluidListRow(title = name, subtitle = licence, disclosure = false, subtitleMaxLines = Int.MAX_VALUE)
        }
    }
}

/**
 * The attribution file, at a commit of the repository that has it (it is not
 * on master yet): to move to master once Soloist is merged there.
 */
private const val SOLOIST_LICENCE_URL = "https://github.com/Casual76/Fluidify/blob/master/LICENSES/Square-Soloist.md"

/** Debian's source package of the glibc Fluidify ships (LICENSES/Square-Soloist.md). */
private const val GLIBC_SOURCE_URL = "https://snapshot.debian.org/package/glibc/2.41-12%2Bdeb13u5/"

/** Debian's source package of the GCC runtime libraries Fluidify ships (LICENSES/Square-Soloist.md). */
private const val GCC_SOURCE_URL = "https://snapshot.debian.org/package/gcc-14/14.2.0-19/"

/** Where a Premium account makes its key: on the page too, for whoever needs it again. */
internal const val SOLOIST_KEY_URL = SoloistGuide.KEY_URL
