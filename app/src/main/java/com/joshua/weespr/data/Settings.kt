package com.joshua.weespr.data

import android.content.Context
import com.joshua.weespr.core.DefaultRules
import com.joshua.weespr.core.SpokenRule
import com.joshua.weespr.core.TextOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class AppSettings(
    val text: TextOptions = TextOptions(),
    val modelId: String = "parakeet-unified-en-0.6b",
    /** Silence added after speech before decoding; less can lose the last word. */
    val paddingMs: Int = 600,
    /** 0 = never stop by itself. */
    val autoStopSilenceMs: Int = 0,
    /** Decode at pauses while still speaking, so the final wait is short. */
    val decodeAtPauses: Boolean = true,
    /** 0 = keep loaded. */
    val unloadAfterMinutes: Int = 5,
    /** Free the model as soon as another keyboard is chosen. */
    val unloadOnSwitch: Boolean = true,
    val startListeningOnOpen: Boolean = false,
    /** Go back to the previous keyboard after each dictation. */
    val returnAfterDictation: Boolean = false,
    val addSpaceBetween: Boolean = true,
    val haptics: Boolean = true,
    val symbolKeys: List<String> = listOf(".", ",", "?", "!", "/", "%", "$"),
    val theme: ThemeMode = ThemeMode.SYSTEM,
    /** Mirrors the top row of the keyboard. */
    val micOnRight: Boolean = false,
    /** Enter starts a new line wherever the field allows one, instead of the app's own action. */
    val enterNewLine: Boolean = true,
)

/** The one place settings live. Read [flow]; change with [update]. */
class SettingsStore private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())
    val flow: StateFlow<AppSettings> = state

    @Synchronized
    fun update(change: (AppSettings) -> AppSettings) {
        val next = change(state.value)
        prefs.edit().putString("json", toJson(next).toString()).apply()
        state.value = next
    }

    fun reset() = update { AppSettings() }

    private fun load(): AppSettings = try {
        prefs.getString("json", null)?.let { fromJson(JSONObject(it)) } ?: AppSettings()
    } catch (_: Exception) {
        AppSettings()
    }

    companion object {
        @Volatile private var instance: SettingsStore? = null
        fun get(context: Context): SettingsStore = instance ?: synchronized(this) {
            instance ?: SettingsStore(context.applicationContext).also { instance = it }
        }

        private fun toJson(s: AppSettings) = JSONObject().apply {
            put("strict", s.text.strictPunctuation); put("spoken", s.text.spokenPunctuation)
            put("removeFillers", s.text.removeFillers); put("fillers", JSONArray(s.text.fillers))
            put("numbers", s.text.numbersAsFigures); put("capital", s.text.capitaliseFirst)
            put("rules", JSONArray(s.text.rules.map {
                JSONObject().put("p", it.phrase).put("o", it.output).put("e", it.enabled)
            }))
            put("model", s.modelId); put("padding", s.paddingMs); put("autoStop", s.autoStopSilenceMs)
            put("pauses", s.decodeAtPauses); put("unload", s.unloadAfterMinutes); put("autoStart", s.startListeningOnOpen)
            put("return", s.returnAfterDictation); put("space", s.addSpaceBetween); put("haptics", s.haptics)
            put("symbols", JSONArray(s.symbolKeys)); put("theme", s.theme.name)
            put("micRight", s.micOnRight); put("enterNewLine", s.enterNewLine); put("unloadSwitch", s.unloadOnSwitch)
            put("v", 3)
        }

        private fun fromJson(j: JSONObject): AppSettings {
            val d = AppSettings()
            fun strings(key: String, default: List<String>) =
                j.optJSONArray(key)?.let { a -> List(a.length()) { a.getString(it) } } ?: default
            return AppSettings(
                text = TextOptions(
                    strictPunctuation = j.optBoolean("strict", true),
                    spokenPunctuation = j.optBoolean("spoken", true),
                    removeFillers = j.optBoolean("removeFillers", true),
                    fillers = strings("fillers", DefaultRules.fillers),
                    numbersAsFigures = j.optBoolean("numbers", true),
                    capitaliseFirst = j.optBoolean("capital", true),
                    rules = j.optJSONArray("rules")?.let { a ->
                        List(a.length()) { i ->
                            val r = a.getJSONObject(i)
                            SpokenRule(r.getString("p"), r.getString("o"), r.getBoolean("e"))
                        }
                    }?.let { saved ->
                        // Version 3: "line break" replaced "new line", which is common in ordinary speech.
                        if (j.optInt("v", 1) >= 3) saved
                        else saved.filterNot { it.phrase in listOf("new line", "newline", "line break", "linebreak") } +
                            SpokenRule("line break", "\n") + SpokenRule("linebreak", "\n")
                    } ?: DefaultRules.rules,
                ),
                modelId = j.optString("model", d.modelId),
                paddingMs = j.optInt("padding", d.paddingMs),
                autoStopSilenceMs = j.optInt("autoStop", d.autoStopSilenceMs),
                decodeAtPauses = j.optBoolean("pauses", d.decodeAtPauses),
                unloadAfterMinutes = j.optInt("unload", d.unloadAfterMinutes),
                startListeningOnOpen = j.optBoolean("autoStart", d.startListeningOnOpen),
                returnAfterDictation = j.optBoolean("return", d.returnAfterDictation),
                addSpaceBetween = j.optBoolean("space", d.addSpaceBetween),
                haptics = j.optBoolean("haptics", d.haptics),
                symbolKeys = strings("symbols", d.symbolKeys),
                theme = runCatching { ThemeMode.valueOf(j.optString("theme")) }.getOrDefault(d.theme),
                micOnRight = j.optBoolean("micRight", d.micOnRight),
                enterNewLine = j.optBoolean("enterNewLine", d.enterNewLine),
                unloadOnSwitch = j.optBoolean("unloadSwitch", d.unloadOnSwitch),
            )
        }
    }
}
