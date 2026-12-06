package com.werebug.anmapwrapper

import android.content.Context
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.core.graphics.ColorUtils
import com.google.android.material.color.MaterialColors

class CommandHistoryAdapter(context: Context, entries: List<String>) :
  ArrayAdapter<String>(context, R.layout.command_history_entry, entries) {

  companion object {
    private const val ALTERNATE_ROW_ALPHA = 0.06f
  }

  private val alternateRowColor = ColorUtils.setAlphaComponent(
    MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, Color.GRAY),
    (ALTERNATE_ROW_ALPHA * 255).toInt(),
  )

  override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
    super.getView(position, convertView, parent).apply {
      setBackgroundColor(if (position % 2 == 1) alternateRowColor else Color.TRANSPARENT)
    }
}
