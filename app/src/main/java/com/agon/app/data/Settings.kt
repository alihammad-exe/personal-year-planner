package com.agon.app.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.DayOfWeek

data class Prefs(
    val dark: Boolean = false,
    val sundayStart: Boolean = false,
    val activeWorkspace: String = "",
    val linkedFolder: String = "",
    val reminders: Boolean = false,
    val remindTasks: Boolean = true,
    val remindDeadlines: Boolean = true,
    val remindOverdue: Boolean = true,
    val remindPlanning: Boolean = true,
    /** Minutes after midnight for the daily summary. */
    val reminderMinute: Int = 8 * 60,
    /** How many days ahead deadlines are announced. */
    val deadlineLead: Int = 2,
) {
    val firstDay: DayOfWeek get() = if (sundayStart) DayOfWeek.SUNDAY else DayOfWeek.MONDAY
}

/** Read synchronously at start so the first frame already has the right theme. */
class Settings(context: Context) {
    private val store = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _prefs = MutableStateFlow(Prefs().let { d ->
        Prefs(
            store.getBoolean("dark", d.dark), store.getBoolean("sunday", d.sundayStart), store.getString("workspace", "")!!, store.getString("linked", "")!!,
            store.getBoolean("reminders", d.reminders), store.getBoolean("r_tasks", d.remindTasks), store.getBoolean("r_deadlines", d.remindDeadlines),
            store.getBoolean("r_overdue", d.remindOverdue), store.getBoolean("r_planning", d.remindPlanning),
            store.getInt("r_minute", d.reminderMinute), store.getInt("r_lead", d.deadlineLead),
        )
    })
    val prefs: StateFlow<Prefs> = _prefs

    @Synchronized
    fun update(change: (Prefs) -> Prefs) {
        val p = change(_prefs.value)
        store.edit {
            putBoolean("dark", p.dark); putBoolean("sunday", p.sundayStart); putString("workspace", p.activeWorkspace); putString("linked", p.linkedFolder)
            putBoolean("reminders", p.reminders); putBoolean("r_tasks", p.remindTasks); putBoolean("r_deadlines", p.remindDeadlines)
            putBoolean("r_overdue", p.remindOverdue); putBoolean("r_planning", p.remindPlanning)
            putInt("r_minute", p.reminderMinute); putInt("r_lead", p.deadlineLead)
        }
        _prefs.value = p
    }
}
