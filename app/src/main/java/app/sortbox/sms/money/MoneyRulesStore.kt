package app.sortbox.sms.money

import android.content.Context
import app.sortbox.core.MoneyOverrides
import app.sortbox.core.MoneyOverridesCodec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The user's own money rules (payee rules and per-transaction categories). Kept in a small file of
 * its own, not in the Room database, because that database is reset on schema changes while a
 * rule someone took the time to make should not be lost. Included in backups.
 */
class MoneyRulesStore(context: Context) {
    private val prefs = context.getSharedPreferences("money_rules", Context.MODE_PRIVATE)

    private val _overrides = MutableStateFlow(MoneyOverridesCodec.decode(prefs.getString(KEY, null)))
    val overrides: StateFlow<MoneyOverrides> = _overrides.asStateFlow()

    /** Applies [change] to the current rules and saves the result. */
    @Synchronized
    fun update(change: (MoneyOverrides) -> MoneyOverrides) {
        val next = change(_overrides.value)
        prefs.edit().putString(KEY, MoneyOverridesCodec.encode(next)).apply()
        _overrides.value = next
    }

    private companion object {
        const val KEY = "overrides"
    }
}
