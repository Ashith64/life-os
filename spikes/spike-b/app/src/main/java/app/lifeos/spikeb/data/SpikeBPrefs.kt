package app.lifeos.spikeb.data

import android.content.Context
import android.content.SharedPreferences
import app.lifeos.spikeb.domain.PendingIntentMode
import app.lifeos.spikeb.domain.ReceiverHandoffMode

class SpikeBPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isRegistered(): Boolean = prefs.getBoolean(KEY_IS_REGISTERED, false)

    fun setRegistered(registered: Boolean) {
        prefs.edit().putBoolean(KEY_IS_REGISTERED, registered).apply()
    }

    fun getPendingIntentMode(): PendingIntentMode {
        val raw = prefs.getString(KEY_PENDING_INTENT_MODE, PendingIntentMode.MUTABLE.name)
        return PendingIntentMode.entries.firstOrNull { it.name == raw }
            ?: PendingIntentMode.MUTABLE
    }

    fun setPendingIntentMode(mode: PendingIntentMode) {
        prefs.edit().putString(KEY_PENDING_INTENT_MODE, mode.name).apply()
    }

    fun getHandoffMode(): ReceiverHandoffMode {
        val raw = prefs.getString(KEY_HANDOFF_MODE, ReceiverHandoffMode.GO_ASYNC.name)
        return ReceiverHandoffMode.entries.firstOrNull { it.name == raw }
            ?: ReceiverHandoffMode.GO_ASYNC
    }

    fun setHandoffMode(mode: ReceiverHandoffMode) {
        prefs.edit().putString(KEY_HANDOFF_MODE, mode.name).apply()
    }

    private companion object {
        const val PREFS_NAME = "spike_b_prefs"
        const val KEY_IS_REGISTERED = "is_registered"
        const val KEY_PENDING_INTENT_MODE = "pending_intent_mode"
        const val KEY_HANDOFF_MODE = "handoff_mode"
    }
}
