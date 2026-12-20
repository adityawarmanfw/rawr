package com.rawr.camera.model

import com.rawr.camera.settings.model.LocalToneLevel
import com.rawr.camera.settings.model.LookSettings
import com.rawr.camera.settings.model.LookTonemap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LookStripStateTest {
    @Test
    fun everyStripItemHasAControl() {
        for (t in LookStripTonemaps) {
            val state = lookStripState(LookSettings(tonemap = t, lookLutId = "x"), 0, t.label)
            for (item in state.sections.flatMap { it.items }) when (item) {
                is FilmStripItem.Numeric -> assertTrue("${t.name} ${item.key}", item.key in state.params)
                is FilmStripItem.Discrete -> assertTrue("${t.name} ${item.key}", item.key in state.discretes)
                is FilmStripItem.Flag -> assertTrue(item.key in state.flags)
            }
        }
    }

    @Test
    fun toneSectionFollowsTheTonemap() {
        fun keys(t: LookTonemap) = lookStripState(LookSettings(tonemap = t), 0, "").sections.map { it.key }
        assertEquals(listOf("light", "local", "tone", "colour"), keys(LookTonemap.Sigmoid))
        assertEquals(listOf("light", "local", "tone", "colour"), keys(LookTonemap.Filmic))
        assertEquals(listOf("light", "local", "colour"), keys(LookTonemap.Ntrl))
    }

    @Test
    fun scrubAndResetRoundTrip() {
        val look = LookSettings(tonemap = LookTonemap.Sigmoid)
        val edited = applyLookStrip(applyLookStrip(look, "chroma", 12f), "dehaze", 30f)
        assertEquals(12f, edited.chroma, 0f)
        assertEquals(0.3f, edited.dehaze, 1e-6f)
        assertEquals(12f, lookStripState(edited, 0, "").params.getValue("chroma").value, 0f)
        assertFalse(lookStripState(edited, 0, "").params.getValue("chroma").isDefault)
        assertEquals(look, applyLookStrip(applyLookStrip(edited, "chroma", null), "dehaze", null))
    }

    @Test
    fun dynamicRangeChoiceMapsToTheLevel() {
        val look = applyLookStripChoice(LookSettings(), "localTone", LocalToneLevel.Strong.ordinal)
        assertEquals(LocalToneLevel.Strong, look.localToneLevel)
        assertEquals(LocalToneLevel.Strong.ordinal, lookStripState(look, 0, "").discretes.getValue("localTone").selectedIndex)
        // Numbers that match no preset read as the last option, Custom.
        val custom = applyLookStrip(look, "localToneShadows", 20f)
        assertEquals(LocalToneLevel.entries.size, lookStripState(custom, 0, "").discretes.getValue("localTone").selectedIndex)
        assertEquals(custom.localToneShadows, lookStripState(custom, 0, "").params.getValue("localToneShadows").value)
        // The Automatic flag: off is the Off preset, and Range stays.
        val off = applyLookStripFlag(applyLookStrip(look, "localToneRange", 6f), "localToneAuto", false)
        assertEquals(false, lookStripState(off, 0, "").flags.getValue("localToneAuto").enabled)
        assertEquals(6f, lookStripState(off, 0, "").params.getValue("localToneRange").value)
        assertEquals(null, off.localToneLevel)  // on, but not automatic: Custom
        // The Off option is the master switch: everything is kept, nothing runs.
        val masterOff = applyLookStripChoice(applyLookStrip(look, "localToneRange", 6f), "localTone", 0)
        assertEquals(LocalToneLevel.Off, masterOff.localToneLevel)
        assertEquals(6f, masterOff.localToneTarget)
        assertEquals(0, lookStripState(masterOff, 0, "").discretes.getValue("localTone").selectedIndex)
        // Picking the Custom option changes nothing.
        assertEquals(custom, applyLookStripChoice(custom, "localTone", LocalToneLevel.entries.size))
    }
}
