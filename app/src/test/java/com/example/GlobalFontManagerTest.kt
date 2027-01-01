package com.example

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.example.model.GlobalFontConfig
import com.example.model.GlobalFontMode
import com.example.ui.theme.AppTypography
import com.example.ui.theme.GlobalFontManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

class GlobalFontManagerTest {

    @Test
    fun inspectFontBytes_rejectsInvalidOrTruncatedData() {
        assertFalse(GlobalFontManager.inspectFontBytes(ByteArray(0)).isValid)
        assertFalse(GlobalFontManager.inspectFontBytes(ByteArray(8)).isValid)
        assertFalse(GlobalFontManager.inspectFontBytes("not a font file!".toByteArray()).isValid)
    }

    @Test
    fun inspectFontBytes_detectsStaticSfntFont() {
        val bytes = buildSyntheticSfnt(fvarTable = null)
        val result = GlobalFontManager.inspectFontBytes(bytes)
        assertTrue(result.isValid)
        assertFalse(result.isVariable)
        assertFalse(result.hasWeightAxis)
    }

    @Test
    fun inspectFontBytes_detectsVariableFontWghtAxisRange() {
        val fvar = buildFvarTable(
            axes = listOf(
                Triple("wght", Triple(200f, 350f, 700f), 0),
            )
        )
        val bytes = buildSyntheticSfnt(fvarTable = fvar)
        val result = GlobalFontManager.inspectFontBytes(bytes)
        assertTrue(result.isValid)
        assertTrue(result.isVariable)
        assertTrue(result.hasWeightAxis)
        assertEquals(200f, result.wghtAxis.min, 0.01f)
        assertEquals(350f, result.wghtAxis.defaultValue, 0.01f)
        assertEquals(700f, result.wghtAxis.max, 0.01f)
    }

    @Test
    fun inspectFontBytes_detectsVariableFontInsideTtcCollection() {
        val fvar = buildFvarTable(
            axes = listOf(
                Triple("wght", Triple(100f, 400f, 900f), 0),
            )
        )
        val sfnt = buildSyntheticSfnt(fvarTable = fvar, baseOffset = 16)
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { dos ->
            dos.writeInt(0x74746366) // "ttcf"
            dos.writeShort(1) // major
            dos.writeShort(0) // minor
            dos.writeInt(1) // numFonts
            dos.writeInt(16) // offset[0]
            dos.write(sfnt)
        }
        val result = GlobalFontManager.inspectFontBytes(out.toByteArray())
        assertTrue(result.isValid)
        assertTrue(result.isVariable)
        assertTrue(result.hasWeightAxis)
        assertEquals(100f, result.wghtAxis.min, 0.01f)
        assertEquals(400f, result.wghtAxis.defaultValue, 0.01f)
        assertEquals(900f, result.wghtAxis.max, 0.01f)
    }

    @Test
    fun inspectFontBytes_handlesVariableFontWithoutWghtAxis() {
        val fvar = buildFvarTable(
            axes = listOf(
                Triple("wdth", Triple(75f, 100f, 125f), 0),
            )
        )
        val bytes = buildSyntheticSfnt(fvarTable = fvar)
        val result = GlobalFontManager.inspectFontBytes(bytes)
        assertTrue(result.isValid)
        assertTrue(result.isVariable)
        assertFalse(result.hasWeightAxis)
    }

    @Test
    fun adjustWeight_shiftsAndClampsWithinBounds() {
        assertEquals(FontWeight(600), GlobalFontManager.adjustWeight(FontWeight.Normal, targetWeight = 600))
        assertEquals(FontWeight(900), GlobalFontManager.adjustWeight(FontWeight.Bold, targetWeight = 750))
        assertEquals(FontWeight(100), GlobalFontManager.adjustWeight(FontWeight.Light, targetWeight = 100))
        assertEquals(FontWeight(700), GlobalFontManager.adjustWeight(FontWeight(650), targetWeight = 600, minWeight = 200, maxWeight = 700))
    }

    @Test
    fun buildAppTypography_preservesFontSizeLineHeightAndLetterSpacing() {
        val config = GlobalFontConfig(
            mode = GlobalFontMode.SYSTEM_SERIF,
            weight = 700,
        )
        val adapted = GlobalFontManager.buildAppTypography(config, FontFamily.Serif)
        assertEquals(FontFamily.Serif, adapted.bodyLarge.fontFamily)
        assertEquals(AppTypography.bodyLarge.fontSize, adapted.bodyLarge.fontSize)
        assertEquals(AppTypography.bodyLarge.lineHeight, adapted.bodyLarge.lineHeight)
        assertEquals(AppTypography.bodyLarge.letterSpacing, adapted.bodyLarge.letterSpacing)
        assertEquals(AppTypography.displayLarge.fontSize, adapted.displayLarge.fontSize)
        assertEquals(AppTypography.titleMedium.fontSize, adapted.titleMedium.fontSize)
        assertEquals(AppTypography.labelSmall.fontSize, adapted.labelSmall.fontSize)
    }

    private fun buildFvarTable(axes: List<Triple<String, Triple<Float, Float, Float>, Int>>): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { dos ->
            dos.writeShort(1) // majorVersion
            dos.writeShort(0) // minorVersion
            dos.writeShort(16) // axesArrayOffset
            dos.writeShort(2) // reserved
            dos.writeShort(axes.size) // axisCount
            dos.writeShort(20) // axisSize
            dos.writeShort(0) // instanceCount
            dos.writeShort(0) // instanceSize
            axes.forEach { (tag, range, flags) ->
                dos.writeBytes(tag.padEnd(4, ' ').take(4))
                dos.writeInt((range.first * 65536f).toInt())
                dos.writeInt((range.second * 65536f).toInt())
                dos.writeInt((range.third * 65536f).toInt())
                dos.writeShort(flags)
                dos.writeShort(0) // axisNameID
            }
        }
        return out.toByteArray()
    }

    private fun buildSyntheticSfnt(fvarTable: ByteArray?, baseOffset: Int = 0): ByteArray {
        val tables = mutableListOf<Pair<String, ByteArray>>()
        tables.add("head" to ByteArray(16))
        if (fvarTable != null) {
            tables.add("fvar" to fvarTable)
        }
        val numTables = tables.size
        val headerSize = 12 + numTables * 16
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { dos ->
            dos.writeInt(0x00010000) // TrueType sfntVersion
            dos.writeShort(numTables)
            dos.writeShort(0) // searchRange
            dos.writeShort(0) // entrySelector
            dos.writeShort(0) // rangeShift
            var offset = baseOffset + headerSize
            tables.forEach { (tag, data) ->
                dos.writeBytes(tag)
                dos.writeInt(0) // checksum
                dos.writeInt(offset)
                dos.writeInt(data.size)
                offset += data.size
            }
            tables.forEach { (_, data) ->
                dos.write(data)
            }
        }
        return out.toByteArray()
    }
}
