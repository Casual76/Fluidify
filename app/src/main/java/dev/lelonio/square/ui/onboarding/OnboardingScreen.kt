package dev.lelonio.square.ui.onboarding

import dev.antigravity.fluidengine.ui.fluid.FluidBackHandler
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidCopyButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.currentGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.ArrowLeft
import com.adamglin.phosphoricons.regular.ArrowUpRight
import com.adamglin.phosphoricons.regular.Check
import dev.lelonio.square.R
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.components.AppIcon
import dev.lelonio.square.ui.components.FluidifyWordmark
import dev.lelonio.square.ui.settings.WebApiSetupInline
import dev.lelonio.square.ui.theme.Ink
import dev.lelonio.square.ui.theme.InkDim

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
    var step by remember { mutableIntStateOf(0) }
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
    var skippedFrom by remember { mutableIntStateOf(NONE) }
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
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (step > 0) {
                    FluidGlassIconButton(
                        onClick = { back() },
                        size = 48.dp,
                        backdrop = LocalFluidCanvasBackdrop.current ?: currentGlassBackdrop(),
                    ) {
                        Icon(PhosphorIcons.Regular.ArrowLeft, contentDescription = stringResource(R.string.back))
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
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 26.dp),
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

            FluidButton(
                text = stringResource(R.string.airpods_entry_settings),
                onClick = { leaveStep(); onOpenAirPods() },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 26.dp)
                    .heightIn(min = 48.dp).testTag("onboarding-airpods-entry"),
                style = FluidButtonStyle.Plain,
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 26.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // The engine's dots: the active one is longer and slides to the next as the step changes.
                val stepLabelResources = androidx.compose.ui.platform.LocalResources.current
                FluidPagerDots(
                    pageCount = STEP_COUNT,
                    position = { step.toFloat() },
                    color = Ink.copy(alpha = 0.28f),
                    activeColor = Ink,
                    pageLabel = { page, count -> stepLabelResources.getString(R.string.onboarding_step_of, page, count) },
                )
                Spacer(Modifier.weight(1f))
                FluidButton(
                    text = stringResource(when {
                        step != last -> R.string.next_step
                        signedIn -> R.string.onboarding_start
                        else -> R.string.onboarding_later
                    }),
                    onClick = { leaveStep(); if (step == last) onFinish() else step++ },
                    // Without the sign-in the page's own button is the one to press.
                    style = if (step == last && !signedIn) FluidButtonStyle.Plain else FluidButtonStyle.Filled,
                    size = FluidButtonSize.Large,
                )
            }
        }
    }
}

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
        FluidButton(
            text = stringResource(R.string.wf_i10_cancel_wait),
            onClick = onCancel,
            style = FluidButtonStyle.Plain,
        )
    }
}

@Composable
private fun Dashboard(redirectUri: String, connected: Boolean, onSkip: () -> Unit) {
    val uriHandler = LocalUriHandler.current

    StepTitle(stringResource(R.string.onboarding_key_title))
    if (!connected) KeyIsOptional(onSkip)
    Body(stringResource(R.string.onboarding_key_intro))

    FluidListGroup(Modifier.padding(top = 16.dp)) {
        FluidListRow(
            title = stringResource(R.string.onboarding_open_dashboard),
            subtitle = DASHBOARD_URL.removePrefix("https://"),
            badge = {
                Icon(
                    PhosphorIcons.Regular.ArrowUpRight,
                    contentDescription = null,
                    tint = InkDim,
                    modifier = Modifier.size(18.dp),
                )
            },
            disclosure = false,
            onClick = { uriHandler.openUri(DASHBOARD_URL) },
        )
    }

    Numbered(1, stringResource(R.string.onboarding_step_login))
    Numbered(2, stringResource(R.string.onboarding_step_create))
    Numbered(3, stringResource(R.string.onboarding_step_names))
    Numbered(4, stringResource(R.string.onboarding_step_redirect))

    Row(
        Modifier
            .padding(top = 10.dp, start = 34.dp)
            .fillMaxWidth()
            .clip(ContinuousCornerShape(14.dp))
            .background(Ink.copy(alpha = 0.08f))
            .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            redirectUri,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f),
        )
        FluidCopyButton(
            text = { redirectUri },
            label = stringResource(R.string.copy),
            expireAfter = null,
            backdrop = LocalFluidCanvasBackdrop.current ?: currentGlassBackdrop(),
        )
    }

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
        modifier = Modifier.padding(top = 4.dp).testTag("onboarding-skip-key"),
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
    Row(
        Modifier
            .padding(top = 22.dp)
            .horizontalScroll(rememberScrollState()),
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
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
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

/** A step of the dashboard walkthrough: the number stays out of the text column. */
@Composable
private fun Numbered(index: Int, text: String) {
    Row(Modifier.padding(top = 14.dp)) {
        Text(
            "$index",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(Ink.copy(alpha = 0.10f))
                .padding(top = 1.dp),
        )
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

private const val DASHBOARD_URL = "https://developer.spotify.com/dashboard"
