package com.rawr.camera.settings

import com.rawr.camera.settings.preferences.BackupInfo
import com.rawr.camera.settings.preferences.BackupSection
import com.rawr.camera.settings.preferences.RestoreReport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackupSummaryTest {
    private fun info(
        fromThisPhone: Boolean = true,
        model: String? = "V2562",
        appBuildType: String? = "debug",
        lenses: Int? = 3,
        luts: Int? = null
    ) = BackupInfo(
        2, "debug-f752c38d", appBuildType, "vivo", model, "17", 1797503334882L, fromThisPhone, lenses, luts
    )

    private fun lines(info: BackupInfo) = backupSummary(info, { it }) { "17 Dec 2026" }

    @Test fun aBackupFromThisPhoneSaysSo() {
        assertEquals(
            listOf("Made on vivo V2562 (This phone) · Android 17", "Rawr debug-f752c38d (debug) · 17 Dec 2026", "Lens profiles: 3"),
            lines(info())
        )
    }

    @Test fun aBackupFromAnotherPhoneWarnsWhatStartsUnticked() {
        val shown = lines(info(fromThisPhone = false, luts = 1))
        assertEquals("Made on vivo V2562 · Android 17", shown.first())
        assertEquals("Lens profiles: 3 · LUT profiles: 1", shown[2])
        assertTrue(shown.last().startsWith("From another phone"))
        for (section in phoneTunedSections) assertFalse(restoreDefault(section, info(fromThisPhone = false)), "$section")
        assertTrue(restoreDefault(BackupSection.Interface, info(fromThisPhone = false)))
        assertTrue(restoreDefault(BackupSection.Image, info(fromThisPhone = false)))
        // LUT profiles stay opt-in on any phone.
        assertFalse(restoreDefault(BackupSection.Luts, info()))
    }

    @Test fun everythingTicksOnTheSamePhone() {
        BackupSection.entries.filter { it.defaultOn }.forEach { assertTrue(restoreDefault(it, info()), "$it") }
    }

    @Test fun aBackupThatSaysLittleStillReads() {
        val bare = BackupInfo(1, null, null, null, null, null, null, true, null, null)
        assertEquals(listOf("Made on Unknown phone"), lines(bare))
        // A release build does not repeat its type.
        assertEquals("Rawr debug-f752c38d · 17 Dec 2026", lines(info(appBuildType = "release"))[1])
    }

    @Test fun theMessageAfterAnAddSaysWhatEachLibraryGot() {
        val report = RestoreReport(
            mapOf(BackupSection.Looks to 2, BackupSection.Luts to 0),
            mapOf(BackupSection.Looks to 1, BackupSection.Luts to 0)
        )
        assertEquals(
            "Backup restored\nSaved looks: added 2 · skipped 1 (you already have them)\nLUT profiles: added 0",
            restoreMessage(report, { it })
        )
        // A plain restore has nothing to report beyond the fact.
        assertEquals("Backup restored", restoreMessage(RestoreReport(emptyMap(), emptyMap()), { it }))
    }

    @Test fun savedLooksFromAnotherPhoneStartTicked() {
        assertTrue(restoreDefault(BackupSection.Looks, info(fromThisPhone = false)))
    }
}
