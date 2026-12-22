package dev.lelonio.square.ui.settings

import dev.antigravity.fluidengine.ui.fluid.fluidOverscrollContent
import dev.antigravity.fluidengine.ui.fluid.fluidOverscrollEdge
import dev.antigravity.fluidengine.ui.fluid.rememberFluidEdgeOverscroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidDisclosureGroup
import dev.antigravity.fluidengine.ui.fluid.FluidRowValue
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.fluid.FluidChoiceRow
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.annotation.StringRes
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.graphicsLayer
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import androidx.compose.foundation.lazy.rememberLazyListState
import dev.antigravity.fluidengine.ui.fluid.FluidCollapsingTitle
import dev.antigravity.fluidengine.ui.fluid.FluidCollapsingTopBar
import dev.antigravity.fluidengine.ui.fluid.fluidTitleCollapseOrigin
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidTitleCollapse
import dev.antigravity.fluidengine.ui.fluid.rememberFluidTitleSnapFling
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.ui.fluid.fluidLicensesSection
import dev.antigravity.fluidengine.ui.fluid.fluidAppearanceSection
import dev.antigravity.fluidengine.ui.fluid.lab.FluidExperimentsGroup
import dev.antigravity.fluidengine.ui.fluid.lab.fluidLabLabels
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.foundation.lab.FluidExperimentStatus
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.ui.fluid.fluidUpdateSection
import dev.antigravity.fluidengine.ui.fluid.release
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.update.LocalUpdateController
import dev.lelonio.square.ui.theme.rememberFluidifyUpdateStrings
import dev.lelonio.square.ui.theme.withAppWords
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.ArrowLeft
import com.adamglin.phosphoricons.regular.Check
import com.adamglin.phosphoricons.regular.ArrowUpRight
import com.adamglin.phosphoricons.regular.CaretDown
import com.adamglin.phosphoricons.regular.CaretRight
import com.adamglin.phosphoricons.regular.CaretUp
import dev.lelonio.square.BuildConfig
import dev.lelonio.square.R
import dev.lelonio.square.data.AppThemeMode
import dev.lelonio.square.data.AppLanguages
import dev.lelonio.square.data.CrossfadeSteps
import dev.lelonio.square.data.CrossfadeStore
import dev.lelonio.square.playback.SoloistFront
import dev.lelonio.square.ui.player.SoloistPlayerEffects
import dev.lelonio.square.data.Quality
import dev.lelonio.square.data.QualityStore
import dev.lelonio.square.ui.MainViewModel
import dev.lelonio.square.ui.components.Artwork
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import dev.antigravity.fluidengine.account.AccountClientConfig
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.account.PampaAccount
import dev.antigravity.fluidengine.account.PampaStoreLinks
import dev.antigravity.fluidengine.account.StoreLocator
import dev.antigravity.fluidengine.account.ui.PampaAccountAction
import dev.antigravity.fluidengine.account.ui.PampaAccountAvatar
import dev.antigravity.fluidengine.account.ui.PampaAccountRow
import dev.antigravity.fluidengine.account.ui.openPampaAccountAction
import dev.lelonio.square.ui.components.appAccountLabels
import dev.lelonio.square.ui.theme.Ink
import dev.lelonio.square.FluidifyExperiments
import dev.lelonio.square.ui.theme.TintedEngineGroup
import dev.lelonio.square.ui.theme.softShadow
import dev.lelonio.square.ui.navigation.FluidifyPageHost

/**
 * Everything that is configuration rather than listening.
 *
 * Reached from the avatar in the home header, not from the tab bar. The bar has
 * three places you go to play something and settings is not one of them — it is
 * somewhere you visit twice a year, and giving it a permanent quarter of the
 * navigation would say otherwise.
 *
 * Deliberately short. Most of what a music app usually puts here is decided by
 * the account or by the engine and is not ours to offer: bitrate comes from
 * Premium, the device name from the phone. What is left is the account itself,
 * the Web API application the user has to register for search, and the licences
 * this app owes attribution to.
 */
@Composable
fun SettingsScreen(
    state: MainViewModel.UiState,
    webApi: MainViewModel.WebApiState,
    contentPadding: PaddingValues,
    /**
     * The artwork wash on its own.
     *
     * Combined here with a recording of this page's own list, which is what the
     * docked title's bar refracts. It cannot be the app's page-wide recording:
     * that one contains this bar.
     */
    ground: dev.antigravity.fluidengine.ui.fluid.GlassBackdropState,
    deviceName: String,
    onClientIdChange: (String) -> Unit,
    onConnectWebApi: () -> Unit,
    onCancelWebApi: () -> Unit = {},
    onDisconnectWebApi: () -> Unit,
    onLogOut: () -> Unit,
    onShowTutorial: () -> Unit,
    /** The chosen language tag, empty for the phone's own. */
    language: String,
    onLanguage: (String) -> Unit,
    /** Whether the phone's own music gets a shelf in the library. */
    showLocalFiles: Boolean,
    onShowLocalFiles: (Boolean) -> Unit,
    onBack: () -> Unit,
    onOpenAirPods: (() -> Unit)? = null,
    onOpenDiagnostics: (() -> Unit)? = null,
    /**
     * Signed in to Spotify, whether or not the library has arrived. It is what the way out goes by: with
     * the library refused, this page is the only place that has it (CA-1).
     */
    signedIn: Boolean = state is MainViewModel.UiState.Ready,
) {
    val ready = state as? MainViewModel.UiState.Ready
    val context = LocalContext.current
    val app = remember(context) {
        context.applicationContext as dev.lelonio.square.SquareApplication
    }
    /**
     * Which page is open, or null for the list of them.
     *
     * One screen with a page inside it rather than a second destination: every
     * page here reads the same state and the same stores, and threading all of
     * it through a navigation graph would buy nothing but the plumbing.
     * Remembered across a rotation, since coming back to the top of the
     * settings after turning the phone is not what anyone meant to do.
     */
    var open by rememberSaveable { mutableStateOf<SettingsPage?>(null) }

    // A page asked for from outside (the watch's notifications, the statistics): taken here,
    // whether the screen was already showing or has only now been reached.
    val pageRequested by SettingsPageRequest.pending.collectAsStateWithLifecycle()
    LaunchedEffect(pageRequested) {
        pageRequested?.let {
            open = it
            SettingsPageRequest.consume()
        }
    }
    // The same for the Soloist page (the renewal notification's tap, S6).
    val soloistPageRequested by dev.lelonio.square.ui.soloist.SoloistSetup.pageRequested.collectAsStateWithLifecycle()
    val soloistOn = soloistOn()
    LaunchedEffect(soloistPageRequested, soloistOn) {
        if (soloistPageRequested && soloistOn) {
            open = SettingsPage.Soloist
            dev.lelonio.square.ui.soloist.SoloistSetup.pageTaken()
        }
    }

    // Resolved here because fluidLicensesSection is a LazyListScope extension,
    // where composable calls like stringResource are out of reach.
    val update = LocalUpdateController.current
    val updateStrings = rememberFluidifyUpdateStrings()
    val updateChannelNote = stringResource(R.string.update_channel_note)
    val chooseUpdateChannel = rememberChooseUpdateChannel()
    val updateContext = LocalContext.current
    val updateApp = remember(updateContext) { updateContext.applicationContext as SquareApplication }
    val prefs = updateApp.preferences
    val updateChannel by prefs.updateChannel.collectAsStateWithLifecycle()
    val keepPlayerScreenOn by prefs.keepPlayerScreenOn.collectAsStateWithLifecycle()
    val themeMode by prefs.themeMode.collectAsStateWithLifecycle()
    val themeTitle = stringResource(R.string.theme)
    val themeWords = dev.antigravity.fluidengine.ui.fluid.FluidAppearanceStrings
        .fromResources(androidx.compose.ui.platform.LocalResources.current)
        .copy(themeSystemDetail = "", pureBlackDetail = "")
    // VETRO: the engine's glass slider shared by the Pampa apps, shown in Appearance. Collected only on
    // the App page, and read inside the list (SharedGlassControl), so moving it does not run this body.
    val sharedGlass = if (open == SettingsPage.App) rememberSharedGlass() else null
    val engineLicencesTitle = stringResource(R.string.engine_licences_title)
    val engineLicencesFootnote = stringResource(
        R.string.engine_licences_footnote,
        dev.antigravity.fluidengine.foundation.EngineBuild.VERSION,
    )

    // The back gesture closes the page first and leaves the settings second,
    // which is the order the screen is read in. The pages are the engine's
    // (3.0): a page comes in from the side over the list of them, and the back
    // holds it under the finger. The hand-made preview that scaled the whole
    // page -- glass bar included, which glass must never be -- is gone with it.
    val stack = remember(open) { listOf(RootPageKey) + listOfNotNull(open?.name) }
    val openPage: (SettingsPage) -> Unit = { open = it }
    val onClosePage: () -> Unit = { open = null }
    // Soloist's long work (the download, the pairing) in the engine's activity pill (S6), on the
    // settings' bars; an activity host of the app's, if one comes, is used instead.
    MaterialTheme(colorScheme = settingsColors()) {
    dev.lelonio.square.ui.soloist.SoloistActivityScope {
    dev.lelonio.square.ui.soloist.SoloistActivities()
    FluidifyPageHost(
        stack = stack,
        onBack = { open = null },
        modifier = Modifier.fillMaxSize(),
        // Each nested page carries the shared wash over its own opaque floor.
    ) { key ->
    @Suppress("NAME_SHADOWING")
    val open = SettingsPage.entries.firstOrNull { it.name == key }

    // The heading belongs to the page, not to the window.
    //
    // It used to be a row inside the list that simply scrolled away and left
    // nothing behind, so a page scrolled down had no name at all. Now it is the
    // list's first item and the bar takes it over as it goes: one piece of type
    // travelling from one home to the other, which is the engine's own handover
    // rather than an imitation of it.
    val listState = rememberLazyListState()

    // The elastic edge every page in the family has; see the engine's
    // FluidOverscroll. Two modifiers on purpose: only the content travels.
    // The bottom edge gives only when the list can scroll, as in FluidScreen:
    // on a page shorter than the window (the root list, App) a pull past the
    // end carried the rows up under the title, which stays below the bar, and
    // the first row ran over it (AC-V1 on the Tab S9). The top edge always gives.
    val overscroll = rememberFluidEdgeOverscroll(
        canScroll = { listState.canScrollForward || listState.canScrollBackward },
    )
    val title = stringResource(open?.title ?: R.string.settings)
    val collapse = rememberFluidTitleCollapse(title, listState)
    // What this page's own body looks like, recorded on its own. Combined with
    // the ground it makes an opaque image with no chrome in it, which is the
    // one thing the bar above is allowed to blur.
    val bodyGlass = dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop()
    val barBackdrop = dev.antigravity.fluidengine.ui.fluid.rememberCombinedGlassBackdrop(
        ground,
        bodyGlass,
    )

    Box(
        Modifier
            .fillMaxSize()
            .settingsPageWash()
            .fluidTitleCollapseOrigin(collapse),
    ) {
    LazyColumn(
        Modifier
            .fillMaxSize()
            .fluidOverscrollEdge(overscroll)
            .glassBackdropSource(bodyGlass)
            .fluidOverscrollContent(overscroll),
        state = listState,
        flingBehavior = rememberFluidTitleSnapFling(collapse),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults.topBarHeight(),
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        overscrollEffect = null,
    ) {
        item("top") {
            // Inside the list's 20 dp, like the groups: it is the margin the collapse computes the
            // title's anchor from (rememberFluidTitleCollapse, FluidScreenDefaults.HorizontalPadding).
            // The bar's copy, which is the one seen while the title morphs, already stood there; this
            // copy is the one seen when it does not (text at 130% and more, Remove animations, a title
            // on two lines), and stretched to the page's edges it lost its margin (AC-V2 on the Tab S9).
            FluidCollapsingTitle(title, collapse)
        }

        if (open == null) item("pages") {
            Section(null) {
                if (onOpenAirPods != null) {
                    PageRow(stringResource(R.string.airpods_feature_title), onClick = onOpenAirPods)
                    FluidListDivider()
                }
                // Soloist's page is listed only while Soloist is on (S6).
                SettingsPage.entries.filter { it != SettingsPage.Soloist || soloistOn }.forEachIndexed { index, page ->
                    if (index > 0) FluidListDivider()
                    PageRow(stringResource(page.title),
                        subtitle = if (page == SettingsPage.Soloist) stringResource(R.string.soloist_page_summary) else "") {
                        openPage(page)
                    }
                }
            }
        }

        if (open == null) item("pampa-account") {
            Section(null) {
                val availability = rememberStoreAvailability()
                val account by PampaAccount.state(context).collectAsStateWithLifecycle()
                LaunchedEffect(availability) {
                    if (availability == GlassStoreAvailability.Installed) PampaAccount.refresh(context)
                }
                StoreAccountRow(availability, account) { action ->
                    if (availability == GlassStoreAvailability.NoProvider) {
                        // R38 cannot build an account intent without the provider. Open
                        // the installed Store itself, without sending any account data.
                        val locator = StoreLocator(AccountClientConfig(), StoreLocator.isDebuggable(context),
                            StoreLocator.systemProbe(context))
                        val intents = locator.candidates().mapNotNull { context.packageManager.getLaunchIntentForPackage(it) }
                        PampaStoreLinks.open(context, intents)
                    } else openPampaAccountAction(context, action,
                        downloadPage = PampaStoreLinks.DOWNLOAD_PAGE.takeIf { availability == GlassStoreAvailability.Absent })
                }
            }
        }

        if (open == SettingsPage.Account) item("account") {
            Section(stringResource(R.string.account)) {
                FluidListRow(
                    title = ready?.displayName?.ifBlank { stringResource(R.string.backend_spotify) }
                        ?: stringResource(if (signedIn) R.string.backend_spotify else R.string.not_connected),
                    subtitle = when {
                        ready != null ->
                            pluralStringResource(R.plurals.playlist_count, ready.playlists.size, ready.playlists.size)
                        // In, and the library did not come: why, not an invitation to sign in again.
                        signedIn -> (state as? MainViewModel.UiState.Failed)?.message.orEmpty()
                        else -> stringResource(R.string.log_in_to_resume)
                    },
                    titleMaxLines = 1,
                    leading = {
                        Artwork(
                            url = ready?.avatarUrl,
                            profile = true,
                            title = ready?.displayName.orEmpty(),
                            modifier = Modifier
                                .size(54.dp)
                                .softShadow(CircleShape, elevation = 10.dp),
                            corner = 27.dp,
                            decodeSize = 54.dp,
                        )
                    },
                    leadingTile = false,
                    disclosure = false,
                )

                FluidListDivider()
                InfoRow(stringResource(R.string.connect_device), deviceName)
            }
        }

        if (open == SettingsPage.Account) item("listening-history") {
            ListeningHistorySection(app)
        }

        if (open == SettingsPage.Account) item("webapi") {
            Section(
                title = stringResource(R.string.web_api),
                footnote = if (webApi.connected && webApi.incomplete) stringResource(R.string.web_api_regrant_why) else null,
            ) {
                if (webApi.connected && !webApi.connecting) {
                    InfoRow(stringResource(R.string.application), stringResource(R.string.connected))
                    FluidListDivider()
                    InfoRow(
                        stringResource(R.string.client_id),
                        webApi.clientId.take(8) + if (webApi.clientId.length > 8) "…" else "",
                    )
                    // Only when there is something to gain by it. Offering a
                    // sign-in to someone whose application already has every
                    // permission is an invitation to break what works.
                    if (webApi.incomplete) {
                        FluidListDivider()
                        ActionRow(
                            stringResource(R.string.web_api_regrant),
                            destructive = false,
                            onClick = onConnectWebApi,
                        )
                    }
                    // A new sign-in that did not go through: the key above is still the one in use.
                    webApi.error?.let { SectionNote(it) }
                    FluidListDivider()
                    AskedActionRow(
                        label = stringResource(R.string.disconnect),
                        question = stringResource(R.string.disconnect_key_question),
                        what = stringResource(R.string.disconnect_key_keeps),
                        onConfirm = onDisconnectWebApi,
                    )
                } else {
                    // The full explanation, because with no application
                    // connected search does not work at all and the reason is
                    // not something anyone would guess.
                    WebApiSetup(webApi, onClientIdChange, onConnectWebApi, onCancelWebApi)
                }
            }
        }

        if (open == SettingsPage.Account) item("tutorial") {
            Section(stringResource(R.string.guide)) {
                ActionRow(stringResource(R.string.see_setup_again), destructive = false) {
                    onShowTutorial()
                }
            }
        }

        // Soloist's own quality, for Wi-Fi and mobile data, only while Soloist is on (S6).
        if (open == SettingsPage.Playback && soloistOn) item("soloist-quality") {
            SoloistQualitySection()
        }

        if (open == SettingsPage.Playback) item("quality") {
            QualitySection(app.quality, app.experimentLab, soloistOn)

            DownloadsSection()
        }

        // Also librespot's: the crossfade is mixed by the engine's own player.
        if (open == SettingsPage.Playback) item("crossfade") {
            CrossfadeSection(app.crossfade, soloistOn)
        }

        // Under Playback and not in the player, which is where the app this fork
        // comes from put it. That player has a panel of things that change how it
        // sounds and this fits at the end of it; ours does not, and inventing one
        // for a single row would have been a panel with one thing in it. What
        // matters is that it is set before sleep and that it survives the screen
        // going off, and both of those are true wherever the row lives.
        if (open == SettingsPage.Playback) item("sleep") {
            SleepTimerSection()
        }

        if (open == SettingsPage.Playback) item("canvas") {
            CanvasSection()
        }

        // R10 (Square 951f8bf1): off by default; see PlaybackService.onTaskRemoved.
        if (open == SettingsPage.Playback) item("keep-playing-on-close") {
            val keepPlaying by prefs.keepPlayingOnClose.collectAsStateWithLifecycle()
            Section(title = null) {
                FluidToggleRow(
                    title = stringResource(R.string.keep_playing_on_close),
                    checked = keepPlaying,
                    onCheckedChange = prefs::setKeepPlayingOnClose,
                )
            }
        }

        if (open == SettingsPage.Playback) item("wf_i13_player_screen_on") {
            Section(title = null) {
                FluidToggleRow(
                    title = stringResource(R.string.wf_i13_screen_on),
                    subtitle = stringResource(R.string.wf_i13_screen_on_note),
                    checked = keepPlayerScreenOn,
                    onCheckedChange = prefs::setKeepPlayerScreenOn,
                )
            }
        }

        // First under App, and deliberately above the glass: this is the one
        // choice that changes every screen at once, and the glass numbers below
        // it are read against whichever side it has chosen.
        if (open == SettingsPage.App && sharedGlass != null) {
            themeSection(themeMode, prefs::setThemeMode, themeTitle, themeWords)
            item("shared-glass") {
                SharedGlassRow(sharedGlass, Modifier.padding(top = 16.dp))
            }
        }

        // How the app looks and what that costs, so under the app rather than
        // under playback: nothing here touches a note of audio.
        if (open == SettingsPage.App) item("glass") {
            GlassSection()

        }

        // Soloist is the only experiment in this section. Keep it registered on every build
        // so the Lab can retain the choice even when there is no row to show.
        if (open == SettingsPage.App &&
            app.experimentLab.experiments.any(FluidifyExperiments::isOffered)
        ) {
            // Switched on, Soloist's own row links to its page («Soloist settings ›», engine F8.99):
            // the app's own «Soloist ›» row under the section is gone.
            item("fluid-experiments-body") {
                SettingsExperiments(app.experimentLab) { openPage(SettingsPage.Soloist) }
            }
        }

        if (open == SettingsPage.Soloist) item("soloist-page") {
            SoloistPageContent()
        }

        // The light that follows the music, in the player and the mini player. Under the app
        // rather than under playback: it is something the screen does, and nothing in the
        // audio changes. Its section is named for where the light is (the player), because
        // the row inside is named for what it is, and one string in both places reads as a
        // heading stuck on a row.
        if (open == SettingsPage.App) item("audio-light") {
            val context = LocalContext.current
            val prefs = (context.applicationContext as dev.lelonio.square.SquareApplication).audioLightPreferences
            val enabled by prefs.enabled.collectAsStateWithLifecycle()
            Section(stringResource(R.string.audio_light_section)) {
                FluidToggleRow(title = stringResource(R.string.audio_light_title),
                    subtitle = stringResource(R.string.audio_light_when_off),
                    checked = enabled, onCheckedChange = prefs::setEnabled)
            }
        }
        if (open == SettingsPage.App) item("widget") {
            WidgetSection()
        }

        // Under the app rather than under playback for the same reason: this
        // adds a shelf to the library, it does not change what anything sounds
        // like.
        if (open == SettingsPage.App) item("local-files") {
            Section(stringResource(R.string.local_files)) {
                FluidToggleRow(
                    title = stringResource(R.string.show_local_files),
                    checked = showLocalFiles,
                    onCheckedChange = onShowLocalFiles,
                )
            }
        }

        if (open == SettingsPage.App) item("language") {
            Section(stringResource(R.string.language)) {
                AppLanguages.forEachIndexed { index, (tag, name) ->
                    if (index > 0) FluidListDivider()
                    ChoiceRow(
                        label = name.ifEmpty { stringResource(R.string.system_language) },
                        selected = tag == language,
                    ) { onLanguage(tag) }
                }
            }
        }

        if (open == SettingsPage.App && android.os.Build.VERSION.SDK_INT >= 31) {
            item("links") {
                Section(
                    title = stringResource(R.string.spotify_links),
                    footnote = stringResource(R.string.spotify_links_note),
                ) {
                    ActionRow(
                        stringResource(R.string.open_by_default),
                        destructive = false,
                    ) {
                        // Android's own screen, because this is Android's own
                        // decision: an app cannot claim a domain it does not
                        // own, and the listener granting it here is the whole
                        // point of the design.
                        runCatching {
                            context.startActivity(
                                android.content.Intent(
                                    android.provider.Settings
                                        .ACTION_APP_OPEN_BY_DEFAULT_SETTINGS,
                                    android.net.Uri.parse("package:${context.packageName}"),
                                ),
                            )
                        }
                    }
                }
            }
        }

        if (open == SettingsPage.Watch) item("watch") {
            WatchSection()
        }

        if (open == SettingsPage.About) item("permissions") {
            SpotifyPermissionsSection()
        }

        if (open == SettingsPage.About) item("author") {
            Section(stringResource(R.string.forked_by)) {
                CreditRow(name = GITHUB_USER, url = GITHUB_URL, avatarUrl = "$GITHUB_URL.png")
            }
        }

        // The app this one is forked from, with its author's face on it: the
        // fork changes the skin and the engine room, but the base is Square
        // and the credit for that stays with Lelonio.
        if (open == SettingsPage.About) item("upstream") {
            Section(stringResource(R.string.based_on)) {
                CreditRow(
                    name = "$UPSTREAM_NAME · $UPSTREAM_USER",
                    url = UPSTREAM_URL,
                    avatarUrl = "https://github.com/$UPSTREAM_USER.png",
                )
            }
        }

        if (open == SettingsPage.About) item("about") {
            Section(stringResource(R.string.about)) {
                InfoRow(stringResource(R.string.version), BuildConfig.VERSION_NAME)
            }
        }

        if (open == SettingsPage.About) item("licences") {
            Licences()
        }

        if (open == SettingsPage.About) item("soloist-licences") {
            SoloistLicencesSection()
        }

        if (open == SettingsPage.About) item("feedback") {
            Section(null) {
                dev.antigravity.fluidengine.feedback.FluidFeedbackRow(labels = problemReportLabels())
            }
        }

        if (open == SettingsPage.About && onOpenDiagnostics != null) item("diagnostics") {
            SettingsDiagnosticsGroup(app.diagnostics, onOpenDiagnostics)
        }

        // The engine's update section: what is installed, whether there is something newer, the
        // channel to follow (the same setting as on the Watch page) and the way to install it.
        if (open == SettingsPage.About) {
            fluidUpdateSection(
                glass = true,
                state = update.state.withAppWords(context.resources),
                onCheck = update::check,
                onInstall = update::install,
                lastCheckedAtMillis = update.lastCheckedAtMillis,
                channel = updateChannel,
                onChannelChange = chooseUpdateChannel,
                onSkip = { update.state.release?.version?.let { prefs.setSkippedUpdate(it) } },
                strings = updateStrings,
                footnote = updateChannelNote,
            )
        }

        // The engine's own third-party credits. The Apache-2.0 notice for the
        // glass has to travel with the APK, not sit in a Markdown in the repo.
        if (open == SettingsPage.About) {
            fluidLicensesSection(
                glass = true,
                title = engineLicencesTitle,
                footnote = engineLicencesFootnote,
                licences = dev.antigravity.fluidengine.ui.fluid.FluidEngineLicenses +
                    dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsLicenses +
                    // ZXing (Apache-2.0), with engine-qr for the Jam's QR (S7).
                    dev.antigravity.fluidengine.qr.FluidQrLicenses,
            )
        }

        if ((signedIn || ready != null) && open == SettingsPage.Account) {
            item("logout") {
                Section(null) {
                    AskedActionRow(
                        label = stringResource(R.string.log_out),
                        question = stringResource(R.string.log_out_question),
                        what = stringResource(R.string.log_out_keeps),
                        onConfirm = onLogOut,
                    )
                }
            }
        }
    }

        // Last, so it stands over the list rather than under it. Clear until
        // the heading reaches it: a bar that is already glass at the top of a
        // page is a bar the page has no reason to have.
        FluidCollapsingTopBar(
            title = title,
            collapse = collapse,
            backdrop = barBackdrop,
            // A page standing on a blurred cover, so on the dark side the
            // family's own film — which lightens by design — would make the
            // bar the brightest thing on the screen. See pageBarTint, which
            // holds the other side of that argument.
            barTint = dev.lelonio.square.ui.theme.pageBarTint(),
            modifier = Modifier.align(Alignment.TopCenter),
            onBack = { if (open != null) onClosePage() else onBack() },
            contentTranslation = { overscroll.offsetPx },
        )
    }
    }
    // The Soloist guide, over every page of the settings (S6).
    dev.lelonio.square.ui.soloist.SoloistGuideHost()
    }
    }
}

/** Mirror fluidExperimentsSection until it accepts glass (FY-85), including remote visibility. */
@Composable
internal fun SettingsExperiments(lab: FluidLab, onOpenSoloist: () -> Unit) {
    val state by lab.state.collectAsStateWithLifecycle()
    if (lab.experiments.none { state.status(it.key) != FluidExperimentStatus.Hidden }) return
    val words = fluidLabLabels(FluidifyExperiments.LabWords)
    Column {
        FluidSectionHeader(words.sectionTitle.uppercase(LocalConfiguration.current.locales[0]))
        TintedEngineGroup {
            FluidExperimentsGroup(lab, labels = words, onOpenSettings = { experiment ->
                if (experiment.key == FluidifyExperiments.SOLOIST_KEY) onOpenSoloist()
            })
        }
        if (words.sectionFootnote.isNotBlank()) FluidSectionFootnote(words.sectionFootnote)
    }
}

/** Pick the higher contrast of black and white, including for the guide's filled button. */
internal fun settingsInk(accent: Color): Color {
    val light = accent.luminance() + 0.05f
    return if (light / 0.05f >= 1.05f / light) Color.Black else Color.White
}

@Composable
internal fun StoreAccountRow(availability: GlassStoreAvailability, account: AccountState,
    onAction: (PampaAccountAction) -> Unit) {
    val labels = appAccountLabels()
    val state = when (availability) {
        GlassStoreAvailability.Absent -> AccountState.NoStore
        GlassStoreAvailability.NoProvider -> AccountState.StoreTooOld("account")
        GlassStoreAvailability.Installed -> account.takeUnless { it == AccountState.NoStore }
        GlassStoreAvailability.Unknown, GlassStoreAvailability.DifferentSignature -> null
    }
    if (state != null) {
        PampaAccountRow(state, onAction, labels = labels)
    } else {
        FluidListRow(title = labels.title,
            subtitle = if (availability == GlassStoreAvailability.Unknown) ""
                else stringResource(R.string.component_account_unavailable),
            leading = { PampaAccountAvatar(AccountState.NoStore) }, leadingTile = false, disclosure = false)
    }
}

/** The list of pages, under the pages themselves in the settings' own stack. */
private const val RootPageKey = "root"

/**
 * The pages the settings are divided into.
 *
 * Four, and no deeper: a page that holds one row is a row that was hidden, and
 * a tree that goes further than this is somewhere to lose things in.
 *
 * The order is how often they are wanted. The account is what a first launch
 * comes here for, playback is what a settled install comes back for, and the
 * rest is read once.
 */
internal enum class SettingsPage(
    @StringRes val title: Int,
) {
    Account(R.string.account),
    Playback(R.string.page_playback),
    App(R.string.page_app),
    Watch(R.string.page_watch),
    About(R.string.about),

    /** Soloist (S6): listed only while Soloist is on; also reached from the Lab's section. */
    Soloist(R.string.soloist_page_title),
}

/** A row that opens a page: the engine's own row, with its chevron. */
@Composable
private fun PageRow(title: String, subtitle: String = "", onClick: () -> Unit) {
    FluidListRow(
        title = title,
        subtitle = subtitle,
        onClick = onClick,
    )
}

/**
 * Which file the engine asks Spotify for.
 *
 * The three fixed steps are the ones the account is offered, and there is no
 * fourth: this client is served Ogg Vorbis at 320 kbps and below, never a
 * lossless file, so a "lossless" row would be a promise nothing can keep.
 */
/**
 * Whether the player shows a track's Canvas.
 *
 * Under playback rather than under the app's appearance: a Canvas is a piece
 * of the record, fetched over the network and decoded like audio, not a
 * decoration this app draws.
 */
@Composable
private fun CanvasSection() {
    val context = LocalContext.current
    val store = remember(context) {
        (context.applicationContext as dev.lelonio.square.SquareApplication).preferences
    }
    val enabled by store.canvasEnabled.collectAsStateWithLifecycle()

    Section(
        title = stringResource(R.string.canvas),
        footnote = stringResource(R.string.canvas_note),
    ) {
        FluidToggleRow(
            title = stringResource(R.string.canvas_show),
            checked = enabled,
            onCheckedChange = store::setCanvasEnabled,
        )
    }
}

private fun LazyListScope.themeSection(
    mode: AppThemeMode,
    setMode: (AppThemeMode) -> Unit,
    title: String,
    words: dev.antigravity.fluidengine.ui.fluid.FluidAppearanceStrings,
) = fluidAppearanceSection(
    glass = true,
    settings = EngineSettings(
        themeMode = when (mode) {
            AppThemeMode.System -> ThemeMode.SYSTEM
            AppThemeMode.Light -> ThemeMode.LIGHT
            AppThemeMode.Dark -> ThemeMode.DARK
            AppThemeMode.Amoled -> ThemeMode.AMOLED
        },
    ),
    onSettingsChange = { next ->
        setMode(
            when (next.themeMode) {
                ThemeMode.SYSTEM -> AppThemeMode.System
                ThemeMode.LIGHT -> AppThemeMode.Light
                ThemeMode.DARK -> if (next.amoledEnabled) AppThemeMode.Amoled else AppThemeMode.Dark
                ThemeMode.AMOLED -> AppThemeMode.Amoled
            },
        )
    },
    title = title,
    strings = words,
    pureBlack = mode == AppThemeMode.Dark || mode == AppThemeMode.Amoled,
    accent = false,
    haptics = false,
)

/**
 * When the music is to stop on its own.
 *
 * The rows say what was asked for; the line under them says what is left, and
 * they are not the same question — a lit row is a length, and a countdown is a
 * clock. What it sets lives in the playback service, which outlives this screen:
 * see [dev.lelonio.square.playback.SleepTimer].
 */
@Composable
private fun SleepTimerSection() {
    val endsAt by dev.lelonio.square.playback.SleepTimer.endsAt.collectAsStateWithLifecycle()
    val chosen by dev.lelonio.square.playback.SleepTimer.minutes.collectAsStateWithLifecycle()
    val atTrackEnd by
        dev.lelonio.square.playback.SleepTimer.atTrackEnd.collectAsStateWithLifecycle()

    // Read once a second while something is running, and not at all otherwise: a
    // clock nobody set should cost nothing.
    var left by remember { mutableStateOf(dev.lelonio.square.playback.SleepTimer.remaining()) }
    LaunchedEffect(endsAt) {
        while (endsAt != null) {
            left = dev.lelonio.square.playback.SleepTimer.remaining()
            kotlinx.coroutines.delay(1_000)
        }
        left = null
    }

    val running = left
    val sleepFootnote = when {
        atTrackEnd -> stringResource(R.string.sleep_timer_track_end_active)
        running != null -> stringResource(
            R.string.sleep_timer_left,
            dev.lelonio.square.ui.library.formatDuration(running),
        )
        else -> stringResource(R.string.sleep_timer_note)
    }
    Section(title = stringResource(R.string.sleep_timer), footnote = sleepFootnote) {
        ChoiceRow(
            label = stringResource(R.string.off),
            selected = endsAt == null && !atTrackEnd,
        ) { dev.lelonio.square.playback.SleepTimer.cancel() }
        SleepLengths.forEach { minutes ->
            FluidListDivider()
            ChoiceRow(
                label = stringResource(R.string.sleep_timer_minutes, minutes),
                selected = chosen == minutes,
            ) { dev.lelonio.square.playback.SleepTimer.inMinutes(minutes) }
        }
        FluidListDivider()
        ChoiceRow(
            label = stringResource(R.string.sleep_timer_track_end),
            selected = atTrackEnd,
        ) { dev.lelonio.square.playback.SleepTimer.atEndOfTrack() }
    }
}

/** The lengths offered, which are the ones every player offers. */
private val SleepLengths = listOf(5, 15, 30, 45, 60)

/**
 * A way to put the widget on the home screen from inside the app.
 *
 * The long press on an empty part of a home screen, then Widgets, then finding the app in an
 * alphabetical list of every app that has one — that is the path, and most people never walk it. One
 * row here and the launcher asks the question itself.
 *
 * Only where the launcher says it will honour the request. Below Android 8 there is no such request
 * at all, and above it plenty of launchers decline, so the row is only drawn when there is something
 * behind it: a row that does nothing is worse than no row.
 */
@Composable
private fun WidgetSection() {
    val context = LocalContext.current
    val manager = remember(context) { AppWidgetManager.getInstance(context) }
    val supported = remember(manager) {
        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            runCatching { manager.isRequestPinAppWidgetSupported }.getOrDefault(false)
    }
    if (!supported) return

    Section(
        title = stringResource(R.string.widget_label),
    ) {
        ActionRow(stringResource(R.string.widget_add_row), destructive = false) {
            runCatching {
                manager.requestPinAppWidget(
                    ComponentName(
                        context,
                        dev.lelonio.square.widget.media.NowPlayingWidget::class.java,
                    ),
                    null,
                    null,
                )
            }
        }
    }
}

@Composable
internal fun CrossfadeSection(store: CrossfadeStore, soloistOn: Boolean) {
    val soloistFront by SoloistFront.active.collectAsStateWithLifecycle()
    if (!SoloistPlayerEffects.available(soloistFront)) {
        // In the crossfade's place and under its heading: bare, the note read as the caption
        // of the Downloads section above it (review of 15/12).
        Column(Modifier.padding(vertical = 10.dp)) {
            FluidSectionHeader(
                title = stringResource(R.string.crossfade).uppercase(LocalConfiguration.current.locales[0]),
                modifier = Modifier.padding(bottom = 6.dp),
            )
            FluidSectionFootnote(stringResource(R.string.soloist_effects_off))
        }
        return
    }
    val chosen by store.seconds.collectAsStateWithLifecycle()

    Section(
        title = stringResource(R.string.crossfade),
        footnote = stringResource(R.string.crossfade_note) + " " +
            stringResource(R.string.crossfade_restarts),
    ) {
        CrossfadeSteps.forEachIndexed { index, seconds ->
            if (index > 0) FluidListDivider()
            ChoiceRow(
                label = if (seconds == 0) {
                    stringResource(R.string.crossfade_off)
                } else {
                    pluralStringResource(R.plurals.crossfade_seconds, seconds, seconds)
                },
                selected = seconds == chosen,
            ) { store.set(seconds) }
        }
    }
    if (soloistOn) FluidSectionFootnote(stringResource(R.string.soloist_crossfade_note))
}

@Composable
internal fun QualitySection(store: QualityStore, lab: FluidLab, soloistOn: Boolean = false) {
    val chosen by store.quality.collectAsStateWithLifecycle()

    Section(
        // Two sections in a row were called «Audio quality» while Soloist is on, whose own is just above (F-19).
        title = stringResource(if (soloistOn) R.string.quality_built_in else R.string.quality),
        footnote = stringResource(R.string.quality_restarts),
    ) {
        Quality.entries.forEachIndexed { index, quality ->
            if (index > 0) FluidListDivider()
            ChoiceRow(
                label = stringResource(quality.label),
                selected = quality == chosen,
            ) { store.set(quality) }
        }
        // What automatic is deciding, and from what. A setting that answers
        // "it depends" should say what it depends on.
        if (chosen == Quality.Auto) {
            FluidListDivider()
            val link = store.linkKbps()
            InfoRow(
                stringResource(R.string.quality_link),
                if (link > 0) {
                    stringResource(R.string.quality_link_value, link, store.automatic())
                } else {
                    stringResource(R.string.quality_link_unknown, store.automatic())
                },
            )
        }
        SoloistLosslessRow(lab)
    }
}

/**
 * Checking for, and installing, a new version.
 *
 * A button rather than something that happens on its own: the check is a
 * request to GitHub carrying the user's address, made for the app's benefit
 * rather than theirs, and nothing here needs it badly enough to make it
 * automatic.
 */
/**
 * Everything about music kept on the phone.
 *
 * Sits under the streaming quality because the two are read together and are
 * deliberately different: that one follows the connection minute by minute,
 * this one is chosen once and lives on the phone until it is deleted.
 */
@Composable
private fun DownloadsSection() {
    val context = LocalContext.current
    val app = remember(context) {
        context.applicationContext as dev.lelonio.square.SquareApplication
    }
    val store = app.downloads
    val settings = app.downloadSettings

    val files by store.files.collectAsStateWithLifecycle()
    val failures by store.failures.collectAsStateWithLifecycle()
    val quality by settings.quality.collectAsStateWithLifecycle()
    val wifiOnly by settings.wifiOnly.collectAsStateWithLifecycle()
    val likedSongs by settings.downloadLikedSongs.collectAsStateWithLifecycle()
    val offline by settings.offlineMode.collectAsStateWithLifecycle()

    var confirmingClear by remember { mutableStateOf(false) }
    var clearAccount by remember { mutableStateOf<dev.lelonio.square.data.AccountLocalDataCoordinator.Access?>(null) }
    val scope = rememberCoroutineScope()

    Section(stringResource(R.string.downloads)) {
        // The audio plus everything kept beside it. Counted rather than
        // summed from the index, because the Canvases are video and a library
        // of them is not a rounding error next to the music.
        val extrasBytes by androidx.compose.runtime.produceState(0L, files.size) {
            value = withContext(Dispatchers.IO) {
                dev.lelonio.square.download.DownloadExtras.bytes()
            }
        }
        InfoRow(
            stringResource(R.string.download_storage),
            stringResource(
                R.string.download_storage_used,
                android.text.format.Formatter.formatShortFileSize(
                    context,
                    files.values.sumOf { it.bytes } + extrasBytes,
                ),
            ),
        )
        FluidListDivider()
        InfoRow(stringResource(R.string.downloaded_tracks), files.size.toString())

        FluidListDivider()
        Text(
            stringResource(R.string.download_quality),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp),
        )
        dev.lelonio.square.data.DownloadQuality.entries.forEach { entry ->
            ChoiceRow(
                label = stringResource(entry.label),
                selected = entry == quality,
            ) { settings.setQuality(entry) }
        }
        SectionNote(stringResource(R.string.download_quality_next))

        FluidListDivider()
        FluidToggleRow(
            title = stringResource(R.string.download_wifi_only),
            subtitle = stringResource(R.string.download_wifi_only_note),
            checked = wifiOnly,
            onCheckedChange = settings::setWifiOnly,
        )

        FluidListDivider()
        FluidToggleRow(
            title = stringResource(R.string.download_liked_songs),
            subtitle = stringResource(R.string.download_liked_songs_note),
            checked = likedSongs,
            onCheckedChange = settings::setDownloadLikedSongs,
        )

        FluidListDivider()
        FluidToggleRow(
            title = stringResource(R.string.offline_mode),
            checked = offline,
            onCheckedChange = settings::setOfflineMode,
        )

        // Only when there is something to say. A row reporting zero failures is
        // a row about nothing, on a screen that is already long.
        val givenUp = store.givenUp().size
        if (givenUp > 0) {
            FluidListDivider()
            InfoRow(
                stringResource(R.string.downloads),
                pluralStringResource(R.plurals.download_failed_count, givenUp, givenUp),
            )
            ActionRow(stringResource(R.string.download_retry_failed), destructive = false) {
                val access = store.captureAccess()
                if (access != null) scope.launch {
                    store.retryFailed(access)
                    dev.lelonio.square.download.DownloadService.start(context)
                }
            }
        }

        if (files.isNotEmpty()) {
            FluidListDivider()
            ActionRow(stringResource(R.string.remove_all_downloads), destructive = true) {
                clearAccount = store.captureAccess()
                confirmingClear = clearAccount != null
            }
        }
    }

    val clearTitle = stringResource(R.string.remove_all_downloads)
    val clearMessage = stringResource(R.string.remove_all_downloads_confirm).let { said ->
        if (!likedSongs) said
        else said + " " + stringResource(R.string.download_clear_turns_off, stringResource(R.string.download_liked_songs))
    }
    val cancelLabel = stringResource(R.string.cancel)
    FluidAlert(
        item = if (confirmingClear) clearAccount else null,
        onDismissRequest = { confirmingClear = false },
        title = { clearTitle },
        message = { clearMessage },
        actions = { access ->
            listOf(
                FluidAlertAction(cancelLabel, { confirmingClear = false }),
                FluidAlertAction(
                    clearTitle,
                    {
                        confirmingClear = false
                        scope.launch {
                            try {
                                dev.lelonio.square.download.removeAllDownloads(
                                    access, store, settings, app.downloadQueue::stopAndJoin,
                                    dev.lelonio.square.nativecore.NativeBridge::removeDownload,
                                )
                            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                            catch (_: Exception) { sayFailed(context) }
                        }
                    },
                    FluidAlertAction.Emphasis.Destructive,
                ),
            )
        },
    )

}

/**
 * The third-party code this app ships, and under what.
 *
 * Not a nicety: librespot is MIT and Symphonia MPL-2.0, and both licences
 * require the notice to travel with the binary. The glass (AndroidLiquidGlass)
 * and the buttons and pages (LibrePods, GPL-3.0) come with the engine, and the
 * engine's own section below lists them. Collapsed by
 * default because it is an obligation to the authors, not a feature.
 */
@Composable
private fun Licences() {
    FluidDisclosureGroup(
        title = stringResource(R.string.licences),
        summary = LICENCES.size.toString(),
        labels = dev.lelonio.square.ui.components.appDisclosureLabels(),
        modifier = Modifier.padding(vertical = 6.dp),
    ) {
        LICENCES.forEachIndexed { index, (what, licence) ->
            if (index > 0) FluidListDivider()
            InfoRow(what, licence)
        }
    }
}

/**
 * A titled group of rows: the engine's section header over the engine's group, with an optional
 * [FluidSectionFootnote] underneath.
 *
 * One content pane per group over the artwork wash, as on the AirPods and listening stats pages.
 * Headers and notes stay on the page. Without a canvas the engine keeps its solid group fill.
 */
@Composable
internal fun Section(
    title: String?,
    footnote: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.padding(vertical = 10.dp)) {
        if (title != null) {
            FluidSectionHeader(
                // The reader's locale, not Locale.ROOT's: in Turkish a lowercase "i" capitalises
                // to a dotted "I", and the header's own uppercase() spells every heading wrongly.
                // Capitalised here, the header's second pass has nothing left to change.
                title = title.uppercase(LocalConfiguration.current.locales[0]),
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        FluidListGroup(glass = true, content = content)
        if (!footnote.isNullOrBlank()) {
            FluidSectionFootnote(
                text = footnote,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/**
 * A person or project with a face, a name and a link — the shape both credit
 * blocks share, so the fork's author and the upstream app read as peers.
 */
@Composable
private fun CreditRow(name: String, url: String, avatarUrl: String) {
    val uriHandler = LocalUriHandler.current
    FluidListRow(
        title = name,
        subtitle = url.removePrefix("https://"),
        leading = {
            // GitHub serves the account picture at `<user>.png`, so the avatar
            // follows whatever it is set to rather than being a copy checked in
            // here.
            Artwork(
                url = avatarUrl,
                title = name,
                modifier = Modifier
                    .size(54.dp)
                    .softShadow(CircleShape, elevation = 10.dp),
                corner = 27.dp,
                decodeSize = 54.dp,
            )
        },
        leadingTile = false,
        badge = {
            Icon(
                PhosphorIcons.Regular.ArrowUpRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        },
        disclosure = false,
        onClick = { uriHandler.openUri(url) },
    )
}

/**
 * A label and its value on the engine's row. Short values stay in [FluidRowValue] on the trailing
 * edge; long values or large font scales move into the subtitle so neither side clips or wraps badly.
 */
@Composable
internal fun InfoRow(label: String, value: String) {
    val stack = LocalDensity.current.fontScale >= 1.3f || value.length > 24
    FluidListRow(
        title = label,
        subtitle = if (stack) value else "",
        badge = if (stack) null else ({ FluidRowValue(value) }),
        disclosure = false,
    )
}

/** A row that does something. Destructive ones read in the error colour. */
@Composable
internal fun ActionRow(label: String, destructive: Boolean, onClick: () -> Unit) {
    val error = MaterialTheme.colorScheme.error
    FluidListRow(
        title = if (destructive) {
            AnnotatedString(label, SpanStyle(color = error))
        } else {
            AnnotatedString(label)
        },
        subtitle = "",
        onClick = onClick,
        disclosure = false,
    )
}

/** One line about the choices just above it, inside their own group: what they do not say of themselves. */
@Composable
internal fun SectionNote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 2.dp, bottom = 12.dp),
    )
}

/** A row in red that asks first, and says [what] is lost and what stays: for what cannot be put back (F-14). */
@Composable
internal fun AskedActionRow(label: String, question: String, what: String, onConfirm: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    val cancel = stringResource(R.string.cancel)
    ActionRow(label, destructive = true) { asking = true }
    FluidAlert(
        item = if (asking) Unit else null,
        onDismissRequest = { asking = false },
        title = { question },
        message = { what },
        actions = {
            listOf(
                FluidAlertAction(cancel, { asking = false }),
                FluidAlertAction(
                    label,
                    // Once: the alert is still there on its way out.
                    { if (asking) { asking = false; onConfirm() } },
                    FluidAlertAction.Emphasis.Destructive,
                ),
            )
        },
    )
}

/** One of a list where one is picked: the engine's choice row, a tick on the one that is. */
@Composable
internal fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    FluidChoiceRow(title = label, selected = selected, onSelect = onClick)
}

/**
 * What each permission of [dev.lelonio.square.auth.SpotifyOAuth.WEB_API_SCOPES] is for, in the listener's words.
 *
 * The page lists that very list: a copy of its own had been left at six of the twelve asked for (F-6).
 */
@StringRes
internal fun scopeText(scope: String): Int? = when (scope) {
    "user-top-read" -> R.string.scope_top_artists
    "user-read-recently-played" -> R.string.scope_history
    "user-read-playback-state" -> R.string.scope_devices
    "user-modify-playback-state" -> R.string.scope_transfer
    "playlist-modify-private" -> R.string.scope_private_playlists
    "playlist-modify-public" -> R.string.scope_public_playlists
    "user-follow-read" -> R.string.scope_follow_read
    "user-follow-modify" -> R.string.scope_follow_modify
    "user-library-read" -> R.string.scope_library_read
    "user-library-modify" -> R.string.scope_library_modify
    "playlist-read-private" -> R.string.scope_playlists_private
    "playlist-read-collaborative" -> R.string.scope_playlists_collaborative
    else -> null
}

@Composable
internal fun SpotifyPermissionsSection() {
    Section(
        title = stringResource(R.string.permissions_asked),
        // These are the key's; the account's own sign-in asks for others, and nothing said so.
        footnote = stringResource(R.string.permissions_note) + "\n\n" + stringResource(R.string.permissions_main_sign_in),
    ) {
        dev.lelonio.square.auth.SpotifyOAuth.WEB_API_SCOPES.forEachIndexed { index, scope ->
            if (index > 0) FluidListDivider()
            FluidListRow(
                // Give the identifier the whole row and allow a break after each hyphen.
                title = scope.replace("-", "-\u200B"),
                subtitle = scopeText(scope)?.let { stringResource(it) }.orEmpty(),
                disclosure = false,
            )
        }
    }
}

private val LICENCES = listOf(
    "LibrePods (AirPods UI and images)" to "GPL-3.0-or-later",
    "librespot" to "MIT",
    // The audio decoders of the Rust core (librespot-playback) and a queue it uses; sources in LICENSES/Rust-Core-MPL.md.
    "Symphonia, priority-queue" to "MPL-2.0",
    "Phosphor Icons" to "MIT",
    "Coil" to "Apache-2.0",
    "OkHttp / Retrofit" to "Apache-2.0",
)

private const val GITHUB_USER = "Casual76"
private const val GITHUB_URL = "https://github.com/Casual76"

/** The app this one is forked from, credited in full on the About page. */
private const val UPSTREAM_NAME = "Square"
private const val UPSTREAM_USER = "Lelonio"
private const val UPSTREAM_URL = "https://github.com/Lelonio/Square"



/** Account controls share the existing grouped settings and confirmation material. */
@Composable
private fun ListeningHistorySection(app: dev.lelonio.square.SquareApplication) {
    val context = LocalContext.current
    val history = app.listeningHistory
    val session by history.session.collectAsStateWithLifecycle()
    val access = session.access
    val scope = rememberCoroutineScope()
    var confirming by remember { mutableStateOf<dev.lelonio.square.data.HistoryAccess?>(null) }
    var importing by remember { mutableStateOf(false) }
    var status by remember(access) { mutableStateOf<String?>(null) }
    val observed = stringResource(R.string.history_import_observed)
    val empty = stringResource(R.string.history_import_empty)
    val failed = stringResource(R.string.history_import_error)
    val partial = stringResource(R.string.history_import_partial)
    Section(stringResource(R.string.history_title)) {
        FluidToggleRow(
            title = stringResource(R.string.history_record),
            subtitle = stringResource(R.string.history_retention),
            checked = session.recording && access != null,
            onCheckedChange = { if (access != null) history.setRecording(it) },
        )
        FluidListDivider()
        if (access == null) {
            InfoRow(stringResource(R.string.history_account), stringResource(R.string.not_connected))
        } else {
            InfoRow(stringResource(R.string.history_account), access.account.id)
            FluidListDivider()
            ActionRow(stringResource(if (importing) R.string.history_importing else R.string.history_import), false) {
                if (!importing) scope.launch {
                    importing = true
                    try {
                        val result = dev.lelonio.square.data.SpotifyHistoryImport.authenticated(history, app.webApi, access).refresh(access)
                        status = when (result.status) {
                            "error" -> failed
                            "empty" -> empty
                            "partial" -> partial
                            else -> if (result.truncated) partial else observed
                        }
                    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                    catch (_: Exception) { status = failed }
                    finally { importing = false }
                }
            }
            status?.let { InfoRow(stringResource(R.string.history_import_result), it) }
            FluidListDivider()
            ActionRow(stringResource(R.string.history_delete), true) { confirming = access }
        }
    }
    val deleteTitle = stringResource(R.string.history_delete)
    val cancelLabel = stringResource(R.string.cancel)
    val deleteItem = confirming?.let { it to stringResource(R.string.history_delete_confirm, it.account.id) }
    FluidAlert(
        item = deleteItem,
        onDismissRequest = { confirming = null },
        title = { deleteTitle },
        message = { (_, msg) -> msg },
        actions = { (deleting, _) ->
            listOf(
                FluidAlertAction(cancelLabel, { confirming = null }),
                FluidAlertAction(
                    deleteTitle,
                    {
                        confirming = null
                        scope.launch {
                            try { history.deleteAccount(deleting) }
                            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                            catch (_: Exception) { sayFailed(context) }
                        }
                    },
                    FluidAlertAction.Emphasis.Destructive,
                ),
            )
        },
    )
}

/** Something of this phone's own that did not work: nothing used to be said (F-11). */
private fun sayFailed(context: android.content.Context) = dev.lelonio.square.ui.AppNotices.say(
    context,
    context.getString(R.string.action_failed_retry),
    dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone.Warning,
)
