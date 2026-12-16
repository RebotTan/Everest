package io.github.marckuku.listentime.settings

import android.content.Context
import io.github.marckuku.listentime.core.model.ContentKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Which of the content kinds the app puts first. */
enum class ContentPreference(val kind: ContentKind) {
    Listen(ContentKind.Episode), Music(ContentKind.Song), Book(ContentKind.Narration)
}

/** Visibility and the leading tab change together, including when restoring an older backup. */
data class ContentModules(
    val first: ContentPreference = ContentPreference.Listen,
    val enabled: Set<ContentPreference> = ContentPreference.entries.toSet(),
) {
    init { require(first in enabled) }

    fun shows(kind: ContentKind) = enabled.any { it.kind == kind }

    fun toggle(module: ContentPreference): ContentModules {
        val next = if (module in enabled) enabled - module else enabled + module
        if (next.isEmpty()) return this
        return ContentModules(first.takeIf { it in next } ?: ContentPreference.entries.first { it in next }, next)
    }

    companion object {
        fun restore(first: ContentPreference, names: Collection<String>?): ContentModules {
            val enabled = ContentPreference.entries.filter { names?.contains(it.name) == true }.toSet()
            if (enabled.isEmpty()) return ContentModules(first)
            return ContentModules(first.takeIf { it in enabled } ?: enabled.first(), enabled)
        }
    }
}

class ContentPreferenceSettings(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("content", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(ContentModules.restore(
        preferences.read(), preferences.getStringSet(EnabledKey, null),
    ))

    val state: StateFlow<ContentModules> = mutable.asStateFlow()

    fun set(preference: ContentModules) {
        mutable.value = preference
        preferences.edit().putString(ContentPreferenceKey, preference.first.name)
            .putStringSet(EnabledKey, preference.enabled.mapTo(mutableSetOf()) { it.name }).apply()
    }

    /** The tab the app was last on, so the next launch returns there; null until there is one. */
    fun lastTab(): String? = preferences.getString(LastTabKey, null)

    fun setLastTab(destination: String) {
        preferences.edit().putString(LastTabKey, destination).apply()
    }

    private fun android.content.SharedPreferences.read(): ContentPreference =
        getString(ContentPreferenceKey, null)?.let { name -> ContentPreference.entries.firstOrNull { it.name == name } }
            ?: ContentPreference.Listen

    private companion object {
        const val EnabledKey = "enabled-content"
        const val ContentPreferenceKey = "content-preference"
        const val LastTabKey = "last-tab"
    }
}
