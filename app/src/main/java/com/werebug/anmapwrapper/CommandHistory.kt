package com.werebug.anmapwrapper

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONException

/**
 * Persists the commands the user has started, most recent first, so they can be
 * picked again from the history overlay in [MainActivity].
 */
class CommandHistory(context: Context) {

  companion object {
    const val MAX_ENTRIES = 50
    private const val PREFS_FILE = "command_history"
    private const val KEY_COMMANDS = "commands"

    fun withCommand(history: List<String>, command: String, max: Int = MAX_ENTRIES): List<String> {
      val trimmed = command.trim()
      if (trimmed.isEmpty()) return history
      return (listOf(trimmed) + history.filter { it != trimmed }).take(max)
    }
  }

  private val prefs: SharedPreferences =
    context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)

  fun entries(): List<String> {
    val raw = prefs.getString(KEY_COMMANDS, null) ?: return emptyList()
    return try {
      val array = JSONArray(raw)
      List(array.length()) { array.getString(it) }
    } catch (e: JSONException) {
      emptyList()
    }
  }

  fun add(command: String) {
    val updated = withCommand(entries(), command)
    prefs.edit { putString(KEY_COMMANDS, JSONArray(updated).toString()) }
  }

  fun clear() {
    prefs.edit { remove(KEY_COMMANDS) }
  }
}
