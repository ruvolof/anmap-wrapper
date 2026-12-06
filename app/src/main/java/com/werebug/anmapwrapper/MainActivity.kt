package com.werebug.anmapwrapper

import android.content.Intent
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.os.Bundle
import android.util.Log
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.PopupWindow
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.preference.PreferenceManager
import com.google.android.material.shape.MaterialShapeDrawable
import com.werebug.anmapwrapper.MainActivity.Companion.HISTORY_MAX_HEIGHT_ROWS
import com.werebug.anmapwrapper.databinding.ActivityMainBinding
import com.werebug.anmapwrapper.parser.ParserActivity
import java.io.File

class MainActivity : AppCompatActivity(), View.OnClickListener {

  companion object {
    const val LOG_TAG = "ANMAPWRAPPER_CUSTOM_LOG"
    const val XML_OUTPUT_FILE = "tmp/scan_output.xml"
    private const val HISTORY_MAX_HEIGHT_ROWS = 6
    private const val KEYBOARD_HIDE_TIMEOUT_MS = 500L
  }

  private val viewModel: MainViewModel by viewModels()
  private lateinit var binding: ActivityMainBinding
  private lateinit var libDir: String
  private lateinit var nmapExecutablePath: String
  private lateinit var sharedPreferences: SharedPreferences
  private lateinit var commandHistory: CommandHistory
  private var historyPopup: PopupWindow? = null
  private var cancelPendingHistory: (() -> Unit)? = null
  private var displayedLen = 0

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    libDir = applicationInfo.nativeLibraryDir
    nmapExecutablePath = "$libDir/libnmap.so"
    sharedPreferences = PreferenceManager.getDefaultSharedPreferences(this)
    commandHistory = CommandHistory(this)
    binding = ActivityMainBinding.inflate(layoutInflater)
    setContentView(binding.root)
    binding.scanControlButton.setOnClickListener(this)
    binding.parseOutputButton.setOnClickListener(this)
    binding.clearOutputButton.setOnClickListener(this)
    binding.commandHistoryButton.setOnClickListener(this)
    displayedLen = viewModel.outputSnapshot().length
    syncOutputView()
    viewModel.outputLen.observe(this) { len ->
      when {
        len < displayedLen -> {
          displayedLen = 0
          syncOutputView()
        }

        len > displayedLen -> {
          binding.outputTextView.editableText.append(viewModel.outputTail(displayedLen))
          displayedLen = len
        }
      }
    }
    viewModel.isScanning.observe(this) { scanning ->
      binding.scanControlButton.setImageResource(
        if (scanning) android.R.drawable.ic_media_pause else android.R.drawable.ic_menu_send
      )
      if (scanning || displayedLen == 0) {
        hidePostScanButtons()
      } else {
        showPostScanButtons()
      }
      syncOutputView()
    }
    viewModel.toastEvent.observe(this) { message ->
      Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }
    File(filesDir, "tmp").mkdirs()
    if (savedInstanceState == null) {
      cleanTmpFiles()
    }
  }

  override fun onResume() {
    super.onResume()
    // The history can be cleared from the settings screen.
    syncCommandHistoryButton()
  }

  private fun syncOutputView() {
    binding.outputTextView.setText(
      when {
        displayedLen > 0 -> viewModel.outputSnapshot()
        viewModel.isScanning.value == true -> ""
        else -> getString(R.string.main_credits)
      },
      TextView.BufferType.EDITABLE
    )
  }

  override fun onDestroy() {
    cancelPendingHistory?.invoke()
    historyPopup?.dismiss()
    historyPopup = null
    super.onDestroy()
    if (isFinishing) {
      cleanTmpFiles()
    }
  }

  override fun onCreateOptionsMenu(menu: Menu?): Boolean {
    menuInflater.inflate(R.menu.main_menu, menu)
    return true
  }

  override fun onOptionsItemSelected(item: MenuItem): Boolean {
    return when (item.itemId) {
      R.id.action_settings -> {
        startSettingsActivity()
        true
      }

      else -> super.onOptionsItemSelected(item)
    }
  }

  private fun buildCommand(dnsServers: List<String>): NmapCommandBuilder.Result {
    val builder = NmapCommandBuilder(
      nmapExecutablePath = nmapExecutablePath,
      dataDirPath = filesDir.toString(),
      xmlOutputPath = if (isParserEnabled()) File(filesDir, XML_OUTPUT_FILE).path else null,
      defaultDnsServers = dnsServers,
    )
    return builder.build(binding.nmapCommandInput.text.toString())
  }

  private fun activeNetworkDnsServers(): List<String>? {
    val cm = getSystemService(ConnectivityManager::class.java) ?: return null
    val network = cm.activeNetwork ?: return null
    val lp = cm.getLinkProperties(network) ?: return null
    return lp.dnsServers.mapNotNull { it.hostAddress }
  }

  private fun errorMessage(error: NmapCommandBuilder.Result.Error): String =
    when (error.kind) {
      NmapCommandBuilder.ErrorKind.INVALID_SUDO_SYNTAX ->
        getString(R.string.invalid_sudo_syntax)

      NmapCommandBuilder.ErrorKind.INVALID_NMAP_SYNTAX ->
        getString(R.string.invalid_nmap_syntax)

      NmapCommandBuilder.ErrorKind.RESERVED_FLAG ->
        getString(R.string.reserved_nmap_flag_error, error.flag)
    }

  override fun onClick(view: View) {
    when (view.id) {
      R.id.scan_control_button -> {
        if (viewModel.isScanning.value == true) {
          viewModel.stopScan()
          return
        }
        val dnsServers = activeNetworkDnsServers()
        if (dnsServers == null) {
          Toast.makeText(this, R.string.no_active_network_error, Toast.LENGTH_LONG).show()
          return
        }
        val command = when (val result = buildCommand(dnsServers)) {
          is NmapCommandBuilder.Result.Success -> result.argv
          is NmapCommandBuilder.Result.Error -> {
            Toast.makeText(this, errorMessage(result), Toast.LENGTH_LONG).show()
            return
          }
        }
        commandHistory.add(binding.nmapCommandInput.text.toString())
        syncCommandHistoryButton()
        cleanTmpFiles()
        Log.d(LOG_TAG, command.toString())
        viewModel.startScan(command)
      }

      R.id.command_history_button -> {
        showCommandHistoryAfterKeyboard()
      }

      R.id.parse_output_button -> {
        startParserActivity()
      }

      R.id.clear_output_button -> {
        viewModel.clearOutput()
        cleanTmpFiles()
        hidePostScanButtons()
      }
    }
  }

  /**
   * The popup takes the focus, which closes the keyboard and resizes the layout under it, so a
   * popup shown straight away would first appear above the keyboard and then jump down. Close
   * the keyboard first and show the popup once the layout no longer reserves space for it.
   */
  private fun showCommandHistoryAfterKeyboard() {
    cancelPendingHistory?.invoke()
    val root = binding.root
    if (ViewCompat.getRootWindowInsets(root)?.isVisible(WindowInsetsCompat.Type.ime()) != true) {
      showCommandHistory()
      return
    }
    val observer = root.viewTreeObserver
    val showNow = Runnable {
      cancelPendingHistory?.invoke()
      showCommandHistory()
    }
    val layoutListener = ViewTreeObserver.OnGlobalLayoutListener {
      if (ViewCompat.getRootWindowInsets(root)?.isVisible(WindowInsetsCompat.Type.ime()) != true) {
        showNow.run()
      }
    }
    cancelPendingHistory = {
      cancelPendingHistory = null
      root.removeCallbacks(showNow)
      if (observer.isAlive) observer.removeOnGlobalLayoutListener(layoutListener)
    }
    observer.addOnGlobalLayoutListener(layoutListener)
    // Fallback for keyboards that hide without triggering a layout (e.g. floating ones).
    root.postDelayed(showNow, KEYBOARD_HIDE_TIMEOUT_MS)
    WindowCompat.getInsetsController(window, root).hide(WindowInsetsCompat.Type.ime())
  }

  private fun showCommandHistory() {
    historyPopup?.dismiss()
    val entries = commandHistory.entries()
    if (entries.isEmpty()) return
    val verticalPadding = resources.getDimensionPixelSize(R.dimen.command_history_vertical_padding)
    val elevation = resources.getDimension(R.dimen.command_history_elevation)
    val adapter = CommandHistoryAdapter(this, entries)
    val list = ListView(this).apply {
      this.adapter = adapter
      divider = null
      // Rows have their own (shaded) backgrounds, which would hide a selector drawn behind them.
      isDrawSelectorOnTop = true
      clipToPadding = false
      setPadding(0, verticalPadding, 0, verticalPadding)
    }
    val popupWidth = binding.root.width
    val popup = PopupWindow(
      list,
      popupWidth,
      historyPopupHeight(adapter, popupWidth) + 2 * verticalPadding,
      true,
    )
    popup.setBackgroundDrawable(
      MaterialShapeDrawable.createWithElevationOverlay(this, elevation).apply {
        setCornerSize(resources.getDimension(R.dimen.command_history_corner_radius))
      }
    )
    popup.elevation = elevation
    // Without an exit transition dismiss() removes the window at once, so dismissing it in
    // onDestroy (e.g. on rotation) does not leak it while the animation would still run.
    popup.exitTransition = null
    list.setOnItemClickListener { _, _, position, _ ->
      val command = entries[position]
      binding.nmapCommandInput.setText(command)
      binding.nmapCommandInput.setSelection(command.length)
      popup.dismiss()
    }
    popup.setOnDismissListener { if (historyPopup === popup) historyPopup = null }
    historyPopup = popup
    popup.showAsDropDown(binding.nmapCommandInput)
  }

  /**
   * Rows wrap long commands over several lines, so they have different heights: measure them
   * and size the popup to fit them all, up to [HISTORY_MAX_HEIGHT_ROWS] single-line rows.
   */
  private fun historyPopupHeight(adapter: CommandHistoryAdapter, width: Int): Int {
    val maxHeight =
      HISTORY_MAX_HEIGHT_ROWS * resources.getDimensionPixelSize(R.dimen.command_history_row_min_height)
    val widthSpec = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY)
    val heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
    val parent = FrameLayout(this)
    var height = 0
    for (position in 0 until adapter.count) {
      val row = adapter.getView(position, null, parent)
      row.measure(widthSpec, heightSpec)
      height += row.measuredHeight
      if (height >= maxHeight) return maxHeight
    }
    return height
  }

  private fun syncCommandHistoryButton() {
    binding.commandHistoryButton.visibility =
      if (commandHistory.entries().isEmpty()) View.GONE else View.VISIBLE
  }

  private fun hidePostScanButtons() {
    binding.parseOutputButton.visibility = View.GONE
    binding.clearOutputButton.visibility = View.GONE
  }

  private fun showPostScanButtons() {
    binding.clearOutputButton.visibility = View.VISIBLE
    val parsable = viewModel.lastScanOutcome.value == NmapScan.Outcome.COMPLETED &&
        File(filesDir, XML_OUTPUT_FILE).exists()
    if (isParserEnabled() && parsable) {
      binding.parseOutputButton.visibility = View.VISIBLE
    }
  }

  private fun startParserActivity() {
    val intent = Intent(this, ParserActivity::class.java)
    startActivity(intent)
  }

  private fun startSettingsActivity() {
    val intent = Intent(this, SettingsActivity::class.java)
    startActivity(intent)
  }

  private fun cleanTmpFiles() {
    val scanXmlOutput = File(filesDir, XML_OUTPUT_FILE)
    if (scanXmlOutput.exists()) {
      scanXmlOutput.delete()
    }
  }

  private fun isParserEnabled(): Boolean {
    return sharedPreferences.getBoolean("enable_parser", false)
  }
}
