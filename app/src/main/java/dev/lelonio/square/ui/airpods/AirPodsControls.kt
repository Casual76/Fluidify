// SPDX-License-Identifier: GPL-3.0-or-later
//
// The three AirPods surfaces, in LibrePods' shape and on Fluidify's facts.
//
// Structure taken from LibrePods, Copyright (C) 2025 LibrePods contributors, GPL-3.0-or-later,
// pinned at 89356c08cea3db0b6b54792d9329d09a87cc85fa
// (android/app/src/main/java/me/kavishdevar/librepods/presentation/):
//   screens/AirPodsSettingsScreen.kt     the main page: pictures and charge, name, listening mode,
//                                        press and hold, calls, audio, connection, the lone
//                                        switches, about, and what closes the page
//   screens/PressAndHoldSettingsScreen.kt  the page behind Left and Right
//   components/PressAndHoldSettings.kt, AudioSettings.kt, ConnectionSettings.kt  the groups
// The pictures, the charge rings and the mode selector are ported in AirPodsBattery.kt and
// AirPodsNoiseControl.kt, which say line by line what was kept.
//
// What is Fluidify's: the theme, the Engine's rows, switches, sheet and page host, and the binding.
// Nothing here reads a socket or decides an authority; a surface only turns the host's state into
// rows and turns a touch into an AirPodsUiAction. Selection uses the repository's effective
// value; observation, local intent and display defaults remain separate in that model.
package dev.lelonio.square.ui.airpods

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.antigravity.fluidengine.ui.fluid.*
import dev.lelonio.square.R
import dev.lelonio.square.airpods.*
import dev.lelonio.square.airpods.protocol.*
import dev.lelonio.square.ui.navigation.FluidifyPageHost
import dev.lelonio.square.ui.settings.SettingsMargin
import dev.lelonio.square.ui.settings.SettingsGroupGap
import androidx.compose.material3.Icon
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Warning
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidTone
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.Alignment
import dev.lelonio.square.ui.settings.settingsColors
import dev.lelonio.square.ui.settings.settingsColumn

// ---------------------------------------------------------------------------------------------
// Settings: the pages
// ---------------------------------------------------------------------------------------------

/** From the page's name to its first group, and under the last one: what a group of the settings has around it. */
private val AirPodsPageContentPadding = SettingsGroupGap / 2

@Composable
private fun pageTitle(page: AirPodsSettingsPage, s: AirPodsUiState): String = when (page) {
    AirPodsSettingsPage.Main, AirPodsSettingsPage.AdaptiveStrength -> s.effectiveName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.airpods_host_title)
    AirPodsSettingsPage.Rename -> stringResource(R.string.airpods_feature_setting_device_rename)
    AirPodsSettingsPage.LongPressLeft -> stringResource(R.string.airpods_ui_left)
    AirPodsSettingsPage.LongPressRight -> stringResource(R.string.airpods_ui_right)
    AirPodsSettingsPage.Calls -> stringResource(R.string.airpods_feature_calls_group)
    AirPodsSettingsPage.Equalizer -> stringResource(R.string.airpods_feature_setting_device_eq)
    AirPodsSettingsPage.Controls -> stringResource(R.string.airpods_feature_controls_group)
    AirPodsSettingsPage.HeadGestures -> stringResource(R.string.airpods_feature_setting_host_head_gestures)
    AirPodsSettingsPage.Automations -> stringResource(R.string.airpods_feature_automations_group)
    AirPodsSettingsPage.Setup -> stringResource(R.string.airpods_ui_connect_setup)
    AirPodsSettingsPage.Diagnostics -> stringResource(R.string.airpods_feature_diagnostics_group)
}

/**
 * The settings as pages: the main one, and one pushed over it at a time.
 *
 * The same arrangement as the app's own settings: the open page is a remembered value, the stack
 * is derived from it, and the Engine's page host moves the pages and owns the back gesture, so a
 * back closes the inner page before it leaves the feature. Each page describes its bar.
 *
 * @param notice words for the top of the main page, from whoever hosts it (no runtime installed).
 * @param start the page to show first; a host that opens the settings on a particular page.
 */
@Composable
internal fun AirPodsSettingsPages(
    state: AirPodsUiState,
    dispatch: (AirPodsUiAction) -> Unit,
    padding: PaddingValues,
    backdrop: GlassBackdropState,
    onBack: () -> Unit,
    notice: String? = null,
    start: AirPodsSettingsPage = AirPodsSettingsPage.Main,
    loadManualCandidates: suspend () -> Unit = {},
) {
    // Keep the legacy adaptive route as an alias for callers with saved navigation state.
    var open by rememberSaveable { mutableStateOf(start.takeIf {
        it != AirPodsSettingsPage.Main && it != AirPodsSettingsPage.AdaptiveStrength
    }) }
    // Only this diagnostic fallback needs the names of all bonded devices.
    if (open == AirPodsSettingsPage.Setup && state.bluetoothGranted) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val load by rememberUpdatedState(loadManualCandidates)
        LaunchedEffect(lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { load() }
        }
    }
    // The setup page is asked for from the main page too now: a back goes where it was asked from (F-21).
    var setupFromMain by rememberSaveable { mutableStateOf(false) }
    val behindSetup = AirPodsSettingsPage.Diagnostics.takeIf { open == AirPodsSettingsPage.Setup && !setupFromMain }
    fun up() { open = behindSetup }
    val stack = remember(open, behindSetup) { listOfNotNull(AirPodsSettingsPage.Main, behindSetup) +
        listOfNotNull(open.takeUnless { it == AirPodsSettingsPage.AdaptiveStrength }) }
    // The settings' own red and accent, which are made to be read on the glass of a group.
    MaterialTheme(colorScheme = settingsColors()) {
        FluidifyPageHost(stack = stack, onBack = ::up, modifier = Modifier.fillMaxSize()) { page ->
            AirPodsPageFrame(pageTitle(page, state), backdrop, padding,
                onBack = if (page == AirPodsSettingsPage.Main) onBack else ::up) {
                if (page == AirPodsSettingsPage.Main && notice != null) FluidInlineMessage(
                    message = notice,
                    tone = FluidTone.Warning,
                    leading = { Icon(PhosphorIcons.Regular.Warning, contentDescription = null) },
                    glass = true,
                    modifier = Modifier.padding(top = AirPodsPageContentPadding),
                )
                AirPodsPageGroups(state, dispatch, page, Modifier.testTag("airpods-page-$page")) {
                    if (it == AirPodsSettingsPage.Setup) setupFromMain = page == AirPodsSettingsPage.Main
                    open = it.takeUnless { target -> target == AirPodsSettingsPage.AdaptiveStrength }
                }
            }
        }
    }
}

/**
 * A page as the settings have it (Alessio, 21/12: titles and margins as there): its name large on the left,
 * which scrolls away with the page and goes up into the bar. One scrolling column and not a lazy list: nothing
 * on these pages is made by scrolling to it.
 */
@Composable
private fun AirPodsPageFrame(title: String, ground: GlassBackdropState, padding: PaddingValues, onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    val overscroll = rememberFluidEdgeOverscroll(scroll)
    val top = maxOf(FluidScreenDefaults.topBarHeight(), padding.calculateTopPadding() + FluidScreenDefaults.ControlRowHeight)
    // The page's own ink, recorded without the bar, for the bar to blur.
    val body = rememberGlassBackdrop()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val collapse = rememberFluidTitleCollapse(title, remember(scroll) { ColumnCollapse(scroll) },
            horizontalPadding = fluidScreenPadding(maxWidth, SettingsMargin, FluidScreenDefaults.ContentMaxWidth), topBarHeight = top)
        Box(Modifier.fillMaxSize().fluidTitleCollapseOrigin(collapse)) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                Column(Modifier.fillMaxSize().fluidOverscrollEdge(overscroll).glassBackdropSource(body)
                    .fluidOverscrollContent(overscroll)
                    .verticalScroll(scroll, overscrollEffect = null, flingBehavior = rememberFluidTitleSnapFling(collapse))
                    .settingsColumn()
                    .padding(start = SettingsMargin, end = SettingsMargin, top = top, bottom = padding.calculateBottomPadding())) {
                    FluidCollapsingTitle(title, collapse)
                    content()
                }
            }
            FluidCollapsingTopBar(title = title, collapse = collapse, backdrop = rememberCombinedGlassBackdrop(ground, body),
                barTint = dev.lelonio.square.ui.theme.pageBarTint(), modifier = Modifier.align(Alignment.TopCenter),
                onBack = onBack, contentTranslation = { overscroll.offsetPx })
        }
    }
}

/** The title's place in a column that scrolls as one piece: its first and only item. */
@Stable
private class ColumnCollapse(private val state: ScrollState) : FluidCollapseScroll {
    override val firstVisibleItemIndex get() = 0
    override val firstVisibleItemScrollOffset get() = state.value
    // Until the first layout a ScrollState has no end.
    override val hasItems get() = state.maxValue != Int.MAX_VALUE
    override suspend fun scrollToTop() = state.animateScrollTo(0)
}

/**
 * The BODY of one settings page: navigation, title and real modal backdrop are owned by the host.
 *
 * Every page is one scrolling column, fully composed: nothing on a page is created by scrolling to it.
 *
 * @param page which page; the main one unless a host or a test asks for another.
 * @param onOpen a row of the main page asks for the page behind it.
 */
@Composable
fun AirPodsSettingsContent(state: AirPodsUiState, dispatch: (AirPodsUiAction) -> Unit, modifier: Modifier = Modifier,
    page: AirPodsSettingsPage = AirPodsSettingsPage.Main, onOpen: (AirPodsSettingsPage) -> Unit = {}) {
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).settingsColumn()
        .padding(horizontal = SettingsMargin).testTag("airpods-page-$page")) {
        AirPodsPageGroups(state, dispatch, page, onOpen = onOpen)
    }
}

/** The groups of [page], one under the other. */
@Composable
private fun AirPodsPageGroups(state: AirPodsUiState, dispatch: (AirPodsUiAction) -> Unit, page: AirPodsSettingsPage,
    modifier: Modifier = Modifier, onOpen: (AirPodsSettingsPage) -> Unit) {
    Column(modifier.fillMaxWidth().padding(vertical = AirPodsPageContentPadding),
        verticalArrangement = Arrangement.spacedBy(SettingsGroupGap),
    ) {
        when (page) {
            AirPodsSettingsPage.Main, AirPodsSettingsPage.AdaptiveStrength -> MainPage(state, dispatch, onOpen)
            AirPodsSettingsPage.Rename -> RenamePage(state, dispatch)
            AirPodsSettingsPage.LongPressLeft -> LongPressPage(state, GestureSide.LEFT, dispatch)
            AirPodsSettingsPage.LongPressRight -> LongPressPage(state, GestureSide.RIGHT, dispatch)
            AirPodsSettingsPage.Calls -> CallsPage(state, dispatch)
            AirPodsSettingsPage.Equalizer -> EqualizerPage(state, dispatch)
            AirPodsSettingsPage.Controls -> ControlsPage(state, dispatch)
            AirPodsSettingsPage.HeadGestures -> HeadGesturesPage(state, dispatch)
            AirPodsSettingsPage.Automations -> AutomationsPage(state, dispatch)
            AirPodsSettingsPage.Setup -> SetupPage(state, dispatch)
            AirPodsSettingsPage.Diagnostics -> DiagnosticsPage(state, dispatch, onOpen)
        }
    }
}
