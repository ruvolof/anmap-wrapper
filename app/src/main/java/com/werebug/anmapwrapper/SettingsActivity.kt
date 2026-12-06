package com.werebug.anmapwrapper

import android.os.Bundle
import android.view.MenuItem
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class SettingsActivity : AppCompatActivity() {

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    setContentView(R.layout.settings_activity)
    if (savedInstanceState == null) {
      supportFragmentManager
        .beginTransaction()
        .replace(R.id.settings_frame, SettingsFragment())
        .commit()
    }
    supportActionBar?.setDisplayHomeAsUpEnabled(true)
  }

  class SettingsFragment : PreferenceFragmentCompat() {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
      setPreferencesFromResource(R.xml.root_preferences, rootKey)
      val commandHistory = CommandHistory(requireContext())
      findPreference<Preference>("clear_command_history")?.apply {
        isEnabled = commandHistory.entries().isNotEmpty()
        setOnPreferenceClickListener { preference ->
          MaterialAlertDialogBuilder(requireContext())
            .setMessage(R.string.clear_command_history_confirm)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.clear_command_history_confirm_button) { _, _ ->
              commandHistory.clear()
              preference.isEnabled = false
              Toast.makeText(context, R.string.command_history_cleared, Toast.LENGTH_SHORT).show()
            }
            .show()
          true
        }
      }
    }
  }

  override fun onOptionsItemSelected(item: MenuItem): Boolean {
    return when (item.itemId) {
      android.R.id.home -> {
        onBackPressedDispatcher.onBackPressed()
        true
      }

      else -> super.onOptionsItemSelected(item)
    }
  }
}