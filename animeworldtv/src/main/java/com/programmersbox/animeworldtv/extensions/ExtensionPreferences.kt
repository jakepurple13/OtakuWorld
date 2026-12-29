package com.programmersbox.animeworldtv.extensions

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.text.InputType
import android.util.Log
import android.view.ContextThemeWrapper
import android.widget.EditText
import androidx.compose.ui.text.input.KeyboardType
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.MultiSelectListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceManager
import androidx.preference.TwoStatePreference
import eu.kanade.tachiyomi.animesource.ConfigurableAnimeSource
import eu.kanade.tachiyomi.animesource.preferenceKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration

private const val TAG = "ExtensionPreferences"

/** What the page shows of a preference of an extension. */
internal sealed interface PreferenceEntry {
    val key: String
    val title: String
    val detail: String?
    val enabled: Boolean

    class Toggle(
        override val key: String,
        override val title: String,
        override val detail: String?,
        override val enabled: Boolean,
        val on: Boolean,
        val preference: TwoStatePreference,
    ) : PreferenceEntry

    /** @param options the values with their names. More than one can be [selected] if [isSeveral]. */
    class Options(
        override val key: String,
        override val title: String,
        override val detail: String?,
        override val enabled: Boolean,
        val panelTitle: String,
        val panelText: String?,
        val options: List<Pair<String, String>>,
        val selected: Set<String>,
        val isSeveral: Boolean,
        val preference: Preference,
    ) : PreferenceEntry

    /** @param text null if it must not be shown. [isSet] says whether there is one. */
    class Text(
        override val key: String,
        override val title: String,
        override val detail: String?,
        override val enabled: Boolean,
        val panelTitle: String,
        val panelText: String?,
        val text: String?,
        val isSet: Boolean,
        val keyboard: KeyboardType,
        val isSingleLine: Boolean,
        val preference: EditTextPreference,
    ) : PreferenceEntry

    /** Only to read. */
    class Note(override val key: String, override val title: String, override val detail: String?) : PreferenceEntry {
        override val enabled = true
    }
}

/**
 * The preferences that an extension has built, stored as the phone's `AniyomiPreferenceFragment` does.
 *
 * All of the extension's code runs on a thread of its own, because it can be slow or never end. It has a looper, which that
 * code can count on.
 *
 * @param patience how long the extension may take for one thing until it is [stuck]
 */
@SuppressLint("RestrictedApi")
internal class ExtensionPreferences(context: Context, private val source: ConfigurableAnimeSource, private val patience: Duration) : AutoCloseable {
    private val _entries = MutableStateFlow<Result<List<PreferenceEntry>>?>(null)
    private val context = ContextThemeWrapper(context.applicationContext, androidx.preference.R.style.PreferenceThemeOverlay)
    private val thread = HandlerThread(TAG).apply {
        // What an extension runs later, outside of the calls below, would end the app. It still ends this thread.
        setUncaughtExceptionHandler { _, e ->
            Log.w(TAG, "An extension failed: ${e::class.simpleName}")
            _entries.value = Result.failure(e)
        }
        start()
    }
    private val scope = CoroutineScope(SupervisorJob() + Handler(thread.looper).asCoroutineDispatcher())
    private var screen: PreferenceGroup? = null

    /** Null until the extension has built them. Failed if it can't. */
    val entries: StateFlow<Result<List<PreferenceEntry>>?> = _entries.asStateFlow()

    private val _stuck = MutableStateFlow(0)

    /** How many things the extension has taken too long for. It can still be done with them later. */
    val stuck: StateFlow<Int> = _stuck.asStateFlow()

    suspend fun load() = run {
        _entries.value = attempt {
            val manager = PreferenceManager(context)
            manager.sharedPreferencesName = source.preferenceKey()
            val screen = manager.createPreferenceScreen(context)
            source.setupPreferenceScreen(screen)
            // As the fragment does, for listeners that look up other preferences
            manager.setPreferences(screen)
            screen.onAttached()
            this@ExtensionPreferences.screen = screen
            screen.read()
        }
    }

    suspend fun set(entry: PreferenceEntry.Toggle, on: Boolean) = change {
        // What a press does on the phone, with the listener and without a change if that refuses
        if (entry.preference.isChecked != on) entry.preference.performClick()
        entry.preference.isChecked == on
    }

    suspend fun choose(entry: PreferenceEntry.Options, value: String) = change {
        when (val preference = entry.preference) {
            is ListPreference -> preference.callChangeListener(value).also { if (it) preference.value = value }
            is MultiSelectListPreference -> {
                val values = preference.values.let { if (value in it) it - value else it + value }
                preference.callChangeListener(values).also { if (it) preference.values = values }
            }

            else -> false
        }
    }

    suspend fun type(entry: PreferenceEntry.Text, text: String) = change {
        entry.preference.callChangeListener(text).also { if (it) entry.preference.text = text }
    }

    /** False if the extension refuses the change. It can change others at that. */
    private suspend fun change(block: () -> Boolean): Boolean = run {
        val isAccepted = attempt(block).getOrDefault(false)
        screen?.let { screen -> _entries.value = attempt { screen.read() } }
        isAccepted
    } ?: false

    /** Null if it takes too long. */
    private suspend fun <T> run(block: () -> T): T? {
        // Not a child of the caller, which would have to wait for its end
        val work = scope.async { block() }
        val result = withContext(Dispatchers.Default) { withTimeoutOrNull(patience) { work.await() } }
        if (result == null) {
            _stuck.update { it + 1 }
            work.invokeOnCompletion { _stuck.update { it - 1 } }
        }
        return result
    }

    /** What an extension throws can be an error too, such as for something that this app doesn't have. */
    private inline fun <T> attempt(block: () -> T): Result<T> = runCatching(block).onFailure {
        // Without its message, which can have what the user typed
        Log.w(TAG, "An extension failed: ${it::class.simpleName}")
    }

    /** It ends when the extension is done. */
    override fun close() {
        thread.quitSafely()
    }

    private fun PreferenceGroup.read(): List<PreferenceEntry> {
        // The extension's key can be there twice. Without the place in the list, which changes with what is shown above.
        val counts = HashMap<String, Int>()
        return shown().map { preference ->
            val name = preference.key ?: preference.title.toString()
            val count = counts.getOrDefault(name, 0)
            counts[name] = count + 1
            val key = "$name:$count"
            attempt { preference.read(key) }
                .getOrElse { PreferenceEntry.Note(key, preference.title?.toString().orEmpty(), ON_PHONE) }
        }
    }

    private fun PreferenceGroup.shown(): List<Preference> = (0 until preferenceCount).map(::getPreference)
        .filter { it.isVisible }
        .flatMap {
            when {
                it !is PreferenceGroup -> listOf(it)
                it.title.isNullOrBlank() -> it.shown()
                else -> listOf(it) + it.shown()
            }
        }

    private fun Preference.read(key: String): PreferenceEntry {
        val title = title?.toString()?.ifBlank { null } ?: this.key.orEmpty()
        val summary = summary?.toString()?.ifBlank { null }
        return when (this) {
            is TwoStatePreference -> PreferenceEntry.Toggle(
                key, title, (if (isChecked) summaryOn else summaryOff)?.toString()?.ifBlank { null } ?: summary, isEnabled, isChecked, this,
            )

            is ListPreference -> {
                val options = options(entries, entryValues)
                PreferenceEntry.Options(
                    key, title, summary, isEnabled, dialogTitle?.toString() ?: title, dialogMessage?.toString(),
                    options, setOfNotNull(value), isSeveral = false, this,
                )
            }

            is MultiSelectListPreference -> PreferenceEntry.Options(
                key, title, summary, isEnabled, dialogTitle?.toString() ?: title, dialogMessage?.toString(),
                options(entries, entryValues), values.orEmpty().toSet(), isSeveral = true, this,
            )

            is EditTextPreference -> {
                val inputType = inputType()
                val text = text.orEmpty()
                val isSecret = inputType.isPassword || SecretName.containsMatchIn("${this.key} $title $dialogTitle")
                val isShown = { it: String? -> !isSecret || text.isEmpty() || it == null || text !in it }
                PreferenceEntry.Text(
                    key = key,
                    title = title,
                    detail = summary?.takeIf(isShown),
                    enabled = isEnabled,
                    panelTitle = dialogTitle?.toString() ?: title,
                    panelText = dialogMessage?.toString()?.takeIf(isShown),
                    text = text.takeIf { !isSecret },
                    isSet = text.isNotEmpty(),
                    keyboard = if (isSecret) KeyboardType.Password else inputType.keyboard,
                    isSingleLine = isSecret || inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE == 0 && '\n' !in text,
                    preference = this,
                )
            }

            is PreferenceGroup -> PreferenceEntry.Note(key, title, summary)
            else -> {
                // One that does nothing is only there to be read
                val doesNothing = this::class == Preference::class && onPreferenceClickListener == null && intent == null
                PreferenceEntry.Note(key, title, if (doesNothing) summary else listOfNotNull(summary, ON_PHONE).joinToString(" · "))
            }
        }
    }

    private fun options(names: Array<CharSequence>?, values: Array<CharSequence>?): List<Pair<String, String>> =
        values.orEmpty().map { it.toString() }.zip(names.orEmpty().map { it.toString() }).distinctBy { it.first }

    /** What the extension sets up for the text field of the phone's dialog, which is the only way to tell a password. */
    private fun EditTextPreference.inputType(): Int = runCatching {
        // By type, because the name is another one in a release
        val field = EditTextPreference::class.java.declaredFields
            .first { it.type == EditTextPreference.OnBindEditTextListener::class.java }
            .apply { isAccessible = true }
        val listener = field.get(this) as EditTextPreference.OnBindEditTextListener? ?: return 0
        EditText(context).also(listener::onBindEditText).inputType
    }.getOrDefault(0)

    private val Int.isPassword: Boolean
        get() {
            val variation = this and InputType.TYPE_MASK_VARIATION
            return when (this and InputType.TYPE_MASK_CLASS) {
                InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD

                InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
                else -> false
            }
        }

    private val Int.keyboard: KeyboardType
        get() = when {
            this and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_NUMBER -> KeyboardType.Decimal
            this and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT -> KeyboardType.Text
            this and InputType.TYPE_MASK_VARIATION == InputType.TYPE_TEXT_VARIATION_URI -> KeyboardType.Uri
            this and InputType.TYPE_MASK_VARIATION == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS -> KeyboardType.Email
            else -> KeyboardType.Text
        }

    private companion object {
        const val ON_PHONE = "Can be changed in the app on your phone"

        /** For the many extensions that don't mark the field. */
        val SecretName = Regex("passwor|passwd|passcode|token|secret|api.?key|cookie|credential|\\bpin\\b", RegexOption.IGNORE_CASE)
    }
}
