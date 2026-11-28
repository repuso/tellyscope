// SPDX-License-Identifier: GPL-3.0-only
package app.tellyscope

import app.tellyscope.data.Action
import app.tellyscope.data.HistoryBook
import org.junit.Assert.*
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.Rule

class LocalHistorySafetyTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun savesAndReopensWithoutCrossTvUndo() {
        val file = folder.newFile("history.tsv")
        val b = HistoryBook(file)
        val old = b.record("tv-a", 1, Action.Disable, "com.foo", "Foo", Action.Enable)
        b.record("tv-b", 2, Action.Enable, "com.foo", "Foo", Action.Disable, undoing = old.id)
        val reread = HistoryBook(file)
        assertNull(reread.entries("tv-a").single().undoneAt)
        assertEquals(1, reread.entries("tv-b").size)
    }

    @Test fun malformedLineDoesNotDestroyTheRestOfJournal() {
        val file = folder.newFile("history.tsv")
        val b = HistoryBook(file)
        b.record("tv-a", 1, Action.Disable, "com.foo", "Foo", Action.Enable)
        file.appendText("v1\te\ttv-a\t2\t2\tChange\tDNS\tBad\tChange\t\tkey=%ZZ\n")
        assertEquals(1, HistoryBook(file).entries("tv-a").size)
    }
}
