package com.werebug.anmapwrapper

import org.junit.Assert.assertEquals
import org.junit.Test

class CommandHistoryTest {

  @Test
  fun `new command is added at the front`() {
    val history = CommandHistory.withCommand(listOf("nmap a", "nmap b"), "nmap c")

    assertEquals(listOf("nmap c", "nmap a", "nmap b"), history)
  }

  @Test
  fun `repeated command moves to the front without duplicating`() {
    val history = CommandHistory.withCommand(listOf("nmap a", "nmap b", "nmap c"), "nmap b")

    assertEquals(listOf("nmap b", "nmap a", "nmap c"), history)
  }

  @Test
  fun `command is trimmed before being stored and compared`() {
    val history = CommandHistory.withCommand(listOf("nmap a", "nmap b"), "  nmap b\n")

    assertEquals(listOf("nmap b", "nmap a"), history)
  }

  @Test
  fun `blank command leaves history unchanged`() {
    val original = listOf("nmap a")

    assertEquals(original, CommandHistory.withCommand(original, "   \n"))
  }

  @Test
  fun `history is capped and drops the oldest entries`() {
    val full = List(CommandHistory.MAX_ENTRIES) { "nmap $it" }

    val history = CommandHistory.withCommand(full, "nmap new")

    assertEquals(CommandHistory.MAX_ENTRIES, history.size)
    assertEquals("nmap new", history.first())
    assertEquals("nmap ${CommandHistory.MAX_ENTRIES - 2}", history.last())
  }
}
