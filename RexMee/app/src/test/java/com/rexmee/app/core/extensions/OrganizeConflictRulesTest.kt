package com.rexmee.app.core.extensions

import com.rexmee.app.core.ScannedArea
import com.rexmee.app.core.ScannedCloudItem
import org.junit.Assert.assertEquals
import org.junit.Test

class OrganizeConflictRulesTest {
    private val folder = "/Media/Movies/Movie"
    private val rules = """{
        "schemaVersion":1,
        "order":["batchConflict","occupied","incomplete","sameFile","available"],
        "caseSensitive":true
    }"""

    @Test fun reportsBatchAndExistingConflictsEvenWithIncompleteInventory() {
        val targets = listOf(
            OrganizeConflictTarget("$folder/repeated.mkv", "new-a"),
            OrganizeConflictTarget("$folder/repeated.mkv", "new-b"),
            OrganizeConflictTarget("$folder/occupied.srt", "new-c"),
            OrganizeConflictTarget("$folder/unknown.mkv", "new-d")
        )
        val inventory = ScannedArea("Media", "root",
            listOf(file("existing", "occupied.srt")), false, "incomplete")
        assertEquals(listOf(OrganizeConflictStatus.BATCH_CONFLICT,
            OrganizeConflictStatus.BATCH_CONFLICT, OrganizeConflictStatus.OCCUPIED,
            OrganizeConflictStatus.INCOMPLETE),
            OrganizeConflictRules.evaluate(rules, targets, inventory))
    }

    @Test fun sameSourceAndCaseSensitiveSeparateNameDoNotReportConflict() {
        val targets = listOf(
            OrganizeConflictTarget("$folder/Title.mkv", "same"),
            OrganizeConflictTarget("$folder/title.mkv", "other")
        )
        val inventory = ScannedArea("Media", "root",
            listOf(file("same", "Title.mkv")), true, "complete")
        assertEquals(listOf(OrganizeConflictStatus.SAME_FILE, OrganizeConflictStatus.AVAILABLE),
            OrganizeConflictRules.evaluate(rules, targets, inventory))
    }

    @Test fun recheckingTheRemainingTargetsClearsTheBatchConflict() {
        val first = OrganizeConflictTarget("$folder/Title.mkv", "version-a")
        val second = OrganizeConflictTarget("$folder/Title.mkv", "version-b")
        val unrelated = OrganizeConflictTarget("$folder/Other.mkv", "other")
        val inventory = ScannedArea("Media", "root", emptyList(), true, "complete")
        assertEquals(listOf(OrganizeConflictStatus.BATCH_CONFLICT,
            OrganizeConflictStatus.BATCH_CONFLICT, OrganizeConflictStatus.AVAILABLE),
            OrganizeConflictRules.evaluate(rules, listOf(first, second, unrelated), inventory))
        assertEquals(listOf(OrganizeConflictStatus.AVAILABLE, OrganizeConflictStatus.AVAILABLE),
            OrganizeConflictRules.evaluate(rules, listOf(first, unrelated), inventory))
    }

    private fun file(id: String, name: String) =
        ScannedCloudItem("Media", id, "parent", "$folder/$name", name, false, null)
}
