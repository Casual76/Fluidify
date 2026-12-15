package dev.lelonio.square.ui.theme

import android.content.res.Resources
import androidx.compose.runtime.Composable
import dev.antigravity.fluidengine.ui.fluid.FluidUpdateStrings
import dev.antigravity.fluidengine.ui.fluid.FluidUpdateUiState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.lelonio.square.R
import dev.lelonio.square.ui.components.rememberAppWords

/** The launch prompt and the About page share the same words, including progress and elapsed time. */
@Composable
internal fun rememberFluidifyUpdateStrings(): FluidUpdateStrings {
    val settings = LocalFluidLabels.current.contentStates.openSettings
    return rememberAppWords {
        FluidUpdateStrings(
            promptTitle = { getString(R.string.component_update_title, it) },
            availableMessage = { size ->
                if (size == null) getString(R.string.update_prompt) else getString(R.string.update_prompt_size, size)
            },
            whatsNew = getString(R.string.update_whats_new),
            install = getString(R.string.update_install),
            retry = getString(R.string.retry),
            later = getString(R.string.update_later),
            skip = getString(R.string.component_update_skip),
            close = getString(R.string.close),
            updating = getString(R.string.component_update_working),
            openSettings = settings,
            permission = getString(R.string.component_update_permission),
            installed = getString(R.string.component_update_installed),
            failedTitle = getString(R.string.component_update_failed),
            verifying = getString(R.string.component_update_verifying),
            installing = getString(R.string.component_update_installing),
            awaitingUser = getString(R.string.update_installing),
            downloading = { percent, downloaded, total ->
                when {
                    percent == null -> getString(R.string.update_downloading)
                    downloaded == null || total == null -> getString(R.string.component_update_progress, percent)
                    else -> getString(R.string.component_update_bytes, downloaded, total, percent)
                }
            },
            sectionTitle = getString(R.string.update_section_title),
            currentVersion = getString(R.string.component_update_current),
            channelTitle = getString(R.string.update_channel),
            channelStable = getString(R.string.update_channel_stable),
            channelStableDetail = getString(R.string.component_update_stable),
            channelBeta = getString(R.string.update_channel_beta),
            channelBetaDetail = getString(R.string.component_update_beta),
            checkNow = getString(R.string.check_for_updates),
            checking = getString(R.string.update_checking),
            upToDate = getString(R.string.update_none),
            upToDateDetail = getString(R.string.component_update_latest),
            checkFailed = getString(R.string.component_update_check_failed),
            checkFailedDetail = getString(R.string.component_update_check_detail),
            available = { getString(R.string.update_available, it) },
            installVersion = { getString(R.string.component_update_install_version, it) },
            newBadge = getString(R.string.component_update_badge),
            lastCheckedNever = getString(R.string.component_update_never),
            lastCheckedNow = getString(R.string.component_update_now),
            lastCheckedMinutes = { getString(R.string.component_update_minutes, it) },
            lastCheckedHours = { getQuantityString(R.plurals.component_update_hours, it, it) },
            lastCheckedDays = { getQuantityString(R.plurals.component_update_days, it, it) },
            unknownError = getString(R.string.component_update_error),
            costlyNetwork = getString(R.string.component_update_wait),
            installAnyway = getString(R.string.component_update_anyway),
        )
    }
}

/**
 * R38 gives a non-empty installer message precedence over the translated stage. Use the
 * stage for progress. For errors R38 passes only text, so translate its known messages
 * and keep any other detail supplied by Android. The controller's state is untouched.
 */
internal fun FluidUpdateUiState.withAppWords(resources: Resources): FluidUpdateUiState = when (this) {
    is FluidUpdateUiState.Working -> copy(message = "")
    // A failed check carries the exception's own words (EngineHttp's are Italian, the network's
    // English): the reader gets the app's sentence instead. No message stays no message.
    is FluidUpdateUiState.CheckFailed ->
        if (message == null) this else copy(message = resources.getString(R.string.component_update_check_detail))
    is FluidUpdateUiState.Failed -> {
        val id = when (message) {
            "Download aggiornamento non riuscito.",
            // EngineHttp's own failures while the APK downloads.
            "Risposta troppo grande.",
            "Impossibile finalizzare il file scaricato." -> R.string.component_update_download_error
            "Impossibile avviare la sessione di installazione.",
            "Installazione non riuscita." -> R.string.component_update_install_error
            "Android non riesce a leggere l'APK scaricato.",
            "Android considera l'APK non valido o non installabile." -> R.string.component_update_invalid
            "Il file ricevuto non corrisponde a quello pubblicato.",
            "L'APK scaricato non appartiene a questa app." -> R.string.component_update_mismatch
            "Installazione interrotta: annullata, oppure bloccata da Play Protect." -> R.string.component_update_aborted
            "Android ha bloccato l'installazione dell'APK." -> R.string.component_update_blocked
            "Conflitto di firma o versione con l'app installata." -> R.string.component_update_conflict
            "L'APK non è compatibile con questo dispositivo." -> R.string.component_update_incompatible
            "Spazio insufficiente per completare l'installazione." -> R.string.component_update_storage
            else -> when {
                message.startsWith("Versione APK inattesa: ") -> R.string.component_update_mismatch
                message.startsWith("Richiesta non riuscita") || message.startsWith("File incompleto: ") ->
                    R.string.component_update_download_error
                else -> null
            }
        }
        if (id == null) this else copy(message = resources.getString(id))
    }
    else -> this
}
