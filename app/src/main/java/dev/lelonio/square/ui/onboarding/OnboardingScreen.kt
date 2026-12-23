package dev.lelonio.square.ui.onboarding

import dev.antigravity.fluidengine.ui.fluid.FluidBackHandler
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.currentGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidTone
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import dev.lelonio.square.data.AppLanguages
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import dev.antigravity.fluidengine.ui.fluid.FluidPagerDots
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Check
import dev.lelonio.square.R
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.components.AppIcon
import dev.lelonio.square.ui.components.FluidifyWordmark
import dev.lelonio.square.ui.settings.WebApiSetupInline
import dev.lelonio.square.ui.theme.Ink
import dev.lelonio.square.ui.theme.InkDim
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import dev.antigravity.fluidengine.ui.fluid.icons.ArrowBackIosNew
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.lelonio.square.ui.actionAccent
import dev.lelonio.square.ui.settings.AddressToCopy
import dev.lelonio.square.ui.settings.EdgeButton
import dev.lelonio.square.ui.settings.SettingsMargin
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.fluidScreenPadding
import dev.lelonio.square.ui.settings.settingsColumn
import dev.lelonio.square.ui.settings.DashboardLink

/**
 * What a new install has to be told before it can play anything.
 *
 * One thing: signing in. With that, search, Home, artists and playlists work, because they go through
 * the session the app already has. A key of the listener's own is a second application, registered on
 * Spotify's developer site; it is only asked for saved albums, followed artists and the plays Spotify
 * keeps. It has its two steps here because nobody would guess them (a redirect URI that must match to
 * the character, a client id pasted back), but they say they are optional, and each of them can be
 * skipped without closing the guide (F-1).
 *
 * So it is a tutorial rather than a form: one instruction per screen, in the
 * order the work has to be done, with the exact strings to type made copyable
 * instead of described.
 *
 * Shown once, over everything, on the first run. It is dismissable at any point
 * and remains reachable from the settings afterwards.
 */
@Composable
fun OnboardingScreen(
    state: MainViewModel.UiState,
    webApi: MainViewModel.WebApiState,
    onLogIn: () -> Unit,
    onClientIdChange: (String) -> Unit,
    onConnectWebApi: () -> Unit,
    /** The chosen language tag, empty for the phone's own. */
    language: String,
    onLanguage: (String) -> Unit,
    onFinish: () -> Unit,
    onOpenAirPods: () -> Unit,
    loginWaiting: Boolean = state is MainViewModel.UiState.Loading,
    /** Whether Spotify has been signed in to: true also while the library is still on its way. */
    signedIn: Boolean = state is MainViewModel.UiState.Ready,
    onCancelLogIn: () -> Unit = {},
    onCancelWebApi: () -> Unit = {},
) {
    // Kept when the activity is made again: a language chosen on the first page, or Android closing the app while
    // Spotify is in the browser, used to start the guide from the top (G3-08).
    var step by rememberSaveable { mutableIntStateOf(0) }
    // Not whether the library is there: read again, or not loaded, it asked whoever is in to sign in (D-3).
    val loggedIn = signedIn

    val leaveStep = {
        if (loginWaiting) onCancelLogIn()
        if (webApi.connecting) onCancelWebApi()
    }
    val finish = { leaveStep(); onFinish() }

    // The back button walks the steps back, as the arrow at the top does. The
    // overlay below swallows every touch meant for the app under it, and it
    // used to let the back through: a back in the middle of the guide acted on
    // the page underneath, or left the app.
    val last = STEP_COUNT - 1
    // The key's steps, skipped: from the last page back is to the one that was left, not into the skipped form.
    var skippedFrom by rememberSaveable { mutableIntStateOf(NONE) }
    val back = {
        leaveStep()
        step = if (step == last && skippedFrom != NONE) skippedFrom else step - 1
        skippedFrom = NONE
    }
    val skipKey = { leaveStep(); skippedFrom = step; step = last }
    FluidBackHandler(enabled = step > 0) { back() }

    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(
        Modifier
            .fillMaxSize()
            // Opaque, unlike every other surface in this app. The tutorial is
            // the only thing on screen that is not about listening, and glass
            // over a home page the user has not configured yet would be showing
            // them the thing the tutorial exists to explain.
            //
            // Opaque, but not *dark*: this was a fixed near-black, and every word
            // on it is drawn in the page's ink. The day the app grew a light side
            // the first screen anyone sees became dark grey letters on a black
            // page — the setting failing in front of the person before they had
            // even been offered it.
            .background(dev.lelonio.square.ui.theme.pageFloor)
            // Nothing behind this is meant to be reachable while it is up.
            .clickable(interactionSource = null, indication = null) {},
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = statusBar, bottom = navBar),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    // Where every other page has its bar: the arrow at the window's edge, on a tablet too.
                    .heightIn(min = FluidScreenDefaults.ControlRowHeight)
                    .padding(horizontal = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (step > 0) {
                    FluidGlassIconButton(
                        onClick = { back() },
                        backdrop = LocalFluidCanvasBackdrop.current ?: currentGlassBackdrop(),
                    ) {
                        // The point every other page goes back with, in the middle of its circle: `ArrowBackIos` is not (G3b-21).
                        FluidIcon(FluidIcons.ArrowBackIosNew, contentDescription = stringResource(R.string.back),
                            tint = Ink, size = 25.dp)
                    }
                }
                Spacer(Modifier.weight(1f))
                FluidButton(
                    text = stringResource(if (step == last) R.string.close else R.string.skip),
                    onClick = finish,
                    style = FluidButtonStyle.Plain,
                )
            }

            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    val forward = targetState > initialState
                    val width = { w: Int -> if (forward) w / 5 else -w / 5 }
                    (slideInHorizontally(FluidMotion.intOffset(), width) + fadeIn(FluidMotion.fadeIn(200)))
                        .togetherWith(
                            slideOutHorizontally(FluidMotion.intOffset()) { w -> -width(w) } +
                                fadeOut(FluidMotion.fadeOut(140)),
                        )
                },
                label = "onboarding",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) { current ->
                val scroll = rememberScrollState()
                Column(
                    Modifier
                        .fillMaxSize()
                        // Words cut in half under the bar and over the buttons looked like a mistake (G3b-09).
                        .fadeWhereItScrolls(scroll, dev.lelonio.square.ui.theme.pageFloor)
                        .verticalScroll(scroll)
                        .settingsColumn()
                        .padding(horizontal = SettingsMargin),
                ) {
                    when (current) {
                        0 -> Welcome(language, onLanguage)
                        1 -> LogIn(
                            loggedIn = loggedIn,
                            connecting = loginWaiting,
                            error = (state as? MainViewModel.UiState.Failed)?.message,
                            onCancel = onCancelLogIn,
                            onLogIn = onLogIn,
                        )
                        2 -> Dashboard(redirectUri = webApi.redirectUri, connected = webApi.connected, onSkip = skipKey)
                        3 -> ClientId(webApi, onClientIdChange, onConnectWebApi, onCancelWebApi, onSkip = skipKey)
                        else -> if (signedIn) Done() else MissingLogIn(
                            connecting = loginWaiting,
                            error = (state as? MainViewModel.UiState.Failed)?.message,
                            onCancel = onCancelLogIn,
                            onLogIn = onLogIn,
                        )
                    }
                    Spacer(Modifier.height(28.dp))
                }
            }

            // The page's own way on is the one to press: until it is done, «Next» steps back (G3-31).
            val ownAction = step == LOG_IN && !loggedIn || step == KEY && !webApi.connected || step == last && !signedIn
            val dots = @Composable {
                // The engine's dots: the active one is longer and slides to the next as the step changes. It
                // dims the others itself: an ink already dimmed here left them at 1.2:1 (G3b-04).
                val stepLabelResources = androidx.compose.ui.platform.LocalResources.current
                FluidPagerDots(
                    pageCount = STEP_COUNT,
                    position = { step.toFloat() },
                    color = Ink,
                    pageLabel = { page, count -> stepLabelResources.getString(R.string.onboarding_step_of, page, count) },
                )
            }
            // Beside the button the dots leave no room for large words (G3b-11).
            val stacked = LocalDensity.current.fontScale >= 1.3f
            val next = @Composable { modifier: Modifier ->
                FluidButton(
                    text = stringResource(when {
                        step != last -> R.string.next_step
                        signedIn -> R.string.onboarding_start
                        else -> R.string.onboarding_later
                    }),
                    onClick = { leaveStep(); if (step == last) onFinish() else step++ },
                    style = when {
                        !ownAction -> FluidButtonStyle.Filled
                        step == last -> FluidButtonStyle.Plain
                        else -> FluidButtonStyle.Tinted
                    },
                    size = FluidButtonSize.Large,
                    modifier = modifier,
                    fillWidth = stacked,
                )
            }
            Column(
                Modifier.fillMaxWidth().settingsColumn().padding(horizontal = SettingsMargin, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // At the end, with everything else done, and not under every step.
                if (step == last) FluidButton(
                    text = stringResource(R.string.airpods_entry_settings),
                    onClick = { leaveStep(); onOpenAirPods() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("onboarding-airpods-entry"),
                    style = FluidButtonStyle.Plain,
                )
                if (stacked) {
                    dots()
                    next(Modifier.fillMaxWidth())
                } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    dots()
                    Spacer(Modifier.weight(1f))
                    next(Modifier)
                }
            }
        }
    }
}

/** The end that has more under it fades into the page, on either side. Read while drawing: scrolling composes nothing. */
private fun Modifier.fadeWhereItScrolls(scroll: ScrollState, page: Color): Modifier = drawWithCache {
    val band = 28.dp.toPx().coerceAtMost(size.height / 2)
    val top = Brush.verticalGradient(listOf(page, page.copy(alpha = 0f)), startY = 0f, endY = band)
    val bottom = Brush.verticalGradient(listOf(page.copy(alpha = 0f), page), startY = size.height - band, endY = size.height)
    onDrawWithContent {
        drawContent()
        if (scroll.canScrollBackward) drawRect(top, size = Size(size.width, band))
        if (scroll.canScrollForward) drawRect(bottom, Offset(0f, size.height - band), Size(size.width, band))
    }
}

private const val LOG_IN = 1
private const val KEY = 3
private const val STEP_COUNT = 5
private const val NONE = -1

@Composable
private fun Welcome(language: String, onLanguage: (String) -> Unit) {
    Spacer(Modifier.height(24.dp))
    AppIcon(104.dp)
    Spacer(Modifier.height(22.dp))
    FluidifyWordmark(height = 34.dp)
    Body(stringResource(R.string.onboarding_welcome_1))
    Note(stringResource(R.string.onboarding_welcome_2))
    Body(stringResource(R.string.onboarding_welcome_3))

    // First screen, before a word of the setup: someone who cannot read this
    // page is exactly the person who needs the picker, and asking them to
    // finish the tutorial first to find it would be the wrong way round.
    LanguageChips(language, onLanguage)
}

@Composable
private fun LogIn(
    loggedIn: Boolean,
    connecting: Boolean,
    error: String?,
    onCancel: () -> Unit,
    onLogIn: () -> Unit,
) {
    StepTitle(stringResource(R.string.onboarding_login_title))
    Body(stringResource(R.string.onboarding_login_1))
    Note(stringResource(R.string.onboarding_login_2))
    if (!loggedIn) Note(stringResource(R.string.spotify_login_browser_hint))

    Spacer(Modifier.height(20.dp))
    if (loggedIn) {
        DoneRow(stringResource(R.string.onboarding_login_done))
    } else {
        LogInButton(connecting, error, onCancel, onLogIn)
    }
}

/** The way in, with what went wrong the last time and the way out of a browser left waiting. */
@Composable
private fun LogInButton(connecting: Boolean, error: String?, onCancel: () -> Unit, onLogIn: () -> Unit) {
    if (error != null) {
        Text(error, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 12.dp))
    }
    FluidButton(
        text = stringResource(R.string.log_in_with_spotify),
        onClick = onLogIn,
        style = FluidButtonStyle.Filled,
        size = FluidButtonSize.Large,
        // Only `loading`, which already blocks a second tap: with `enabled = false`
        // as well the main button went pale while the browser was opening.
        loading = connecting,
    )
    if (connecting) {
        EdgeButton(text = stringResource(R.string.wf_i10_cancel_wait), onClick = onCancel)
    }
}

@Composable
private fun Dashboard(redirectUri: String, connected: Boolean, onSkip: () -> Unit) {

    StepTitle(stringResource(R.string.onboarding_key_title))
    if (!connected) KeyIsOptional(onSkip)
    Body(stringResource(R.string.onboarding_key_intro))

    DashboardLink(Modifier.padding(top = 16.dp))

    Numbered(1, stringResource(R.string.onboarding_step_login))
    Numbered(2, stringResource(R.string.onboarding_step_create))
    Numbered(3, stringResource(R.string.onboarding_step_names))
    Numbered(4, stringResource(R.string.onboarding_step_redirect))

    AddressToCopy(redirectUri, Modifier.padding(top = 10.dp, start = numberSize() + 12.dp))

    Numbered(5, stringResource(R.string.onboarding_step_api))
    Numbered(6, stringResource(R.string.onboarding_step_terms))
    Numbered(7, stringResource(R.string.onboarding_step_client_id))
    Note(stringResource(R.string.onboarding_step_secret))
}

/** Said before the seven things to do, not after: the key is optional, and this is the way past it (F-1). */
@Composable
private fun KeyIsOptional(onSkip: () -> Unit) {
    Body(stringResource(R.string.onboarding_key_optional))
    FluidButton(
        text = stringResource(R.string.onboarding_key_skip),
        onClick = onSkip,
        modifier = Modifier.padding(top = 12.dp).testTag("onboarding-skip-key"),
        style = FluidButtonStyle.Tinted,
    )
}

@Composable
private fun ClientId(
    webApi: MainViewModel.WebApiState,
    onClientIdChange: (String) -> Unit,
    onConnectWebApi: () -> Unit,
    onCancelWebApi: () -> Unit,
    onSkip: () -> Unit,
) {
    StepTitle(stringResource(R.string.onboarding_paste_title))
    if (!webApi.connected) KeyIsOptional(onSkip)
    if (webApi.connected) {
        Body(stringResource(R.string.listening_stats_no_imports_detail))
        Spacer(Modifier.height(16.dp))
        DoneRow(stringResource(R.string.onboarding_key_linked))
    } else {
        Body(stringResource(R.string.onboarding_paste_hint))
        // The same form the settings screen shows, so what is learned here is
        // where it stays.
        Box(Modifier.padding(top = 8.dp, start = 0.dp)) {
            WebApiSetupInline(webApi, onClientIdChange, onConnectWebApi, onCancelWebApi)

        }
        Note(stringResource(R.string.onboarding_paste_error))
    }
}

/** The last page for whoever got there without signing in: it used to say «All set» (G3b-06). */
@Composable
private fun MissingLogIn(connecting: Boolean, error: String?, onCancel: () -> Unit, onLogIn: () -> Unit) {
    Spacer(Modifier.height(16.dp))
    AppIcon(72.dp)
    StepTitle(stringResource(R.string.onboarding_missing_title))
    Body(stringResource(R.string.onboarding_missing_body))
    Spacer(Modifier.height(20.dp))
    LogInButton(connecting, error, onCancel, onLogIn)
}

@Composable
private fun Done() {
    Spacer(Modifier.height(16.dp))
    AppIcon(72.dp)
    StepTitle(stringResource(R.string.onboarding_done_title))
    Body(stringResource(R.string.onboarding_done_1))
    Body(stringResource(R.string.onboarding_done_2))
    Note(stringResource(R.string.onboarding_done_3))
}

/**
 * The languages, as a row of pills.
 *
 * Chips rather than the list the settings screen uses: this is one line of a
 * page that is mostly prose, and a seven-row list here would read as the first
 * task rather than as a choice already made for most people.
 */
@Composable
private fun LanguageChips(language: String, onLanguage: (String) -> Unit) {
    // From the window and not from the column, which on a tablet ends well before it.
    val window = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val side = fluidScreenPadding(window, SettingsMargin, FluidScreenDefaults.ContentMaxWidth)
    Row(
        Modifier
            .padding(top = 14.dp)
            // To the edges of the page, and with room for the chips' shadow: inside the page's margin the row was
            // cut before the edge, and the shadow ended in a grey rectangle (G3b-10).
            .layout { measurable, constraints ->
                val margin = side.roundToPx()
                val row = measurable.measure(constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth + margin * 2))
                layout(constraints.maxWidth, row.height) { row.place(-margin, 0) }
            }
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = side, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AppLanguages.forEach { (tag, name) ->
            FluidChip(
                label = name.ifEmpty { stringResource(R.string.system_language) },
                selected = tag == language,
                onClick = { onLanguage(tag) },
            )
        }
    }
}

/* ---- pieces ---- */

@Composable
private fun StepTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.displayLarge,
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() },
    )
}

@Composable
private fun Body(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = InkDim,
        modifier = Modifier.padding(top = 12.dp),
    )
}

/** The disc a step's number stands in: as large as the letters, so that they are never cut in it (G3-09). */
@Composable
private fun numberSize() = 24.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)

/** A step of the dashboard walkthrough: the number stays out of the text column. */
@Composable
private fun Numbered(index: Int, text: String) {
    Row(Modifier.padding(top = 14.dp)) {
        Box(
            Modifier.size(numberSize()).background(Ink.copy(alpha = 0.10f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "$index",
                style = MaterialTheme.typography.titleSmall,
                color = actionAccent(word = true),
                fontWeight = FontWeight.Bold,
            )
        }
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = InkDim,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

/** Something that will cost the user time if skipped, rather than mere prose. */
@Composable
private fun Note(text: String) {
    FluidInlineMessage(
        message = text,
        tone = FluidTone.Info,
        modifier = Modifier
            .padding(top = 16.dp)
            .fillMaxWidth(),
    )
}

@Composable
private fun DoneRow(label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            PhosphorIcons.Regular.Check,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(end = 10.dp).size(20.dp),
        )
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}


