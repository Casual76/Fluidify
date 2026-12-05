// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.soloistprobe

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import dev.lelonio.square.FluidifyExperiments
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.playback.soloist.Soloist
import dev.lelonio.square.playback.soloist.SoloistRenewal
import dev.lelonio.square.playback.soloist.SoloistRenewalWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Soloist's test page, in the test builds only (`debug`, `dev`: `.e4`), never
 * in a release: switch it on, paste the key, fetch the build, pair, and see
 * where it stands. Plain on purpose: S6 replaces it with the guide and the
 * Soloist page of the engine 4.0 interface.
 *
 * The key is typed (or pasted) here on the phone, sent to the vault and the
 * field emptied: it is never shown again.
 */
class SoloistProbeActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var ticker: Job? = null
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val soloist = Soloist.get(this)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 64, 48, 64)
        }
        fun add(view: android.view.View) = column.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        fun button(text: Int, action: suspend () -> Unit) = Button(this).apply {
            setText(text)
            setOnClickListener { scope.launch { withContext(Dispatchers.IO) { runCatching { action() } } } }
        }

        add(TextView(this).apply { setText(R.string.soloist_probe_title); textSize = 22f })
        // The Lab's switch (Settings -> App -> Experimental features), not one of
        // this page's own: the same choice, read and written in the same place.
        val lab = (application as SquareApplication).experimentLab
        add(Switch(this).apply {
            setText(R.string.soloist_probe_switch)
            isChecked = FluidifyExperiments.soloistChoice(lab.state.value).wanted
            setOnCheckedChangeListener { button, on ->
                val shown = FluidifyExperiments.soloistChoice(lab.state.value).wanted
                if (on == shown) return@setOnCheckedChangeListener
                if (!on) {
                    FluidifyExperiments.setSoloist(lab, false)
                    scope.launch(Dispatchers.IO) { soloist.engine.stopPairing() }
                    return@setOnCheckedChangeListener
                }
                // As the Lab's own row does: the warning first, then the choice.
                button.isChecked = false
                val experiment = lab.experiment(FluidifyExperiments.SOLOIST_KEY)
                val italian = resources.configuration.locales[0].language == "it"
                val language = if (italian) dev.antigravity.fluidengine.foundation.FluidLanguage.Italian
                    else dev.antigravity.fluidengine.foundation.FluidLanguage.English
                android.app.AlertDialog.Builder(this@SoloistProbeActivity)
                    .setTitle(experiment?.title(language) ?: "Soloist")
                    .setMessage(experiment?.warning(language))
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        FluidifyExperiments.setSoloist(lab, true)
                        // The Lab refuses what it cannot (a missing requirement, off from
                        // afar): the switch shows what it really is.
                        button.isChecked = FluidifyExperiments.soloistChoice(lab.state.value).wanted
                    }
                    .show()
            }
        })
        val key = EditText(this).apply {
            setHint(R.string.soloist_probe_key_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            // Never offered to an autofill service, nor saved by one.
            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }
        add(key)
        add(Button(this).apply {
            setText(R.string.soloist_probe_key_save)
            setOnClickListener {
                val typed = key.text.toString()
                key.text.clear()
                val accounts = (application as dev.lelonio.square.SquareApplication).accountLocalData
                val access = accounts.captureOnline()
                if (access != null) scope.launch(Dispatchers.IO) {
                    runCatching { soloist.engine.setKey(typed) { accounts.isOnlineCurrent(access) } }
                }
            }
        })
        add(button(R.string.soloist_probe_download) { SoloistRenewalWorker.runNow(this, accept = true) })
        add(button(R.string.soloist_probe_start) { soloist.engine.start() })
        add(button(R.string.soloist_probe_pair) { soloist.engine.startPairing() })
        add(button(R.string.soloist_probe_pair_cancel) { soloist.engine.stopPairing() })
        add(button(R.string.soloist_probe_stop) { soloist.engine.stop() })
        status = TextView(this).apply { setTextIsSelectable(true); setPadding(0, 32, 0, 0) }
        add(status)
        setContentView(ScrollView(this).apply { addView(column) })
    }

    override fun onStart() {
        super.onStart()
        ticker = scope.launch {
            while (isActive) {
                status.text = withContext(Dispatchers.IO) { describe() }
                delay(1_000)
            }
        }
    }

    override fun onStop() {
        ticker?.cancel()
        super.onStop()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun describe(): String {
        val soloist = Soloist.get(this)
        val engine = soloist.engine
        val now = engine.status.value
        val build = soloist.store.read().current
        val decision = runCatching { engine.decision() }.getOrNull()
        val days = build?.let { SoloistRenewal.daysLeft(System.currentTimeMillis(), it.expiry()) }
        val audio = soloist.audioBridge.state.value
        return getString(
            R.string.soloist_probe_status,
            build?.sha256?.take(12) ?: "—",
            days?.toString() ?: "—",
            now.account ?: "—",
            if (decision?.soloist == true && now.loggedIn) "Soloist" else "librespot (${decision?.reason ?: "—"})",
            "${now.running}/${now.loggedIn}/${now.pairing}/${now.announced}",
            now.connectName ?: "—",
            "${audio.source ?: "—"} ${audio.rate} Hz → ${audio.output ?: "—"}${if (audio.bitPerfect) " bit-perfect" else ""}, ${audio.lattice ?: "—"}",
            now.lastError ?: "—",
        ) + "\n\n" + engine.diagnostics.dump().lines().takeLast(25).joinToString("\n")
    }
}
