package com.example.ui.theme

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.example.data.CoverCacheStorageManager
import com.example.model.FontWeightAxis
import com.example.model.GlobalFontConfig
import com.example.model.GlobalFontMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import kotlin.math.roundToInt

/**
 * Result of inspecting an SFNT (`.ttf` / `.otf` / `.ttc`) font file.
 */
data class FontFileInspection(
    val isValid: Boolean,
    val isVariable: Boolean = false,
    val hasWeightAxis: Boolean = false,
    val wghtAxis: FontWeightAxis = FontWeightAxis(),
)

/**
 * Metadata returned after importing a user font file into app-internal storage.
 */
data class ImportedFontInfo(
    val displayName: String,
    val path: String,
    val isVariable: Boolean,
    val wghtAxis: FontWeightAxis,
)

/**
 * Handles custom font import (zero-permission SAF URIs), SFNT `fvar`/`wght` variable font
 * detection, persistent storage under `Android/data/<package>/files/custom_fonts` (outside cache),
 * and Compose [FontFamily] / [Typography] construction with live variable-font weight adjustment.
 */
object GlobalFontManager {
    private const val CUSTOM_FONT_DIR = "custom_fonts"
    private const val CUSTOM_FONT_BASENAME = "custom_global_font"
    private const val MAX_FONT_FILE_BYTES = 64L * 1024L * 1024L // 64 MB covers full CJK VF fonts

    private const val TAG_FVAR = 0x66766172 // "fvar"
    private const val TAG_WGHT = 0x77676874 // "wght"
    private const val SFNT_TRUE_TYPE = 0x00010000
    private const val SFNT_OTTO = 0x4F54544F // "OTTO"
    private const val SFNT_TRUE = 0x74727565 // "true"
    private const val SFNT_TYP1 = 0x74797031 // "typ1"
    private const val SFNT_TTCF = 0x74746366 // "ttcf"

    private val SUPPORTED_EXTENSIONS = setOf("ttf", "otf", "ttc")

    /**
     * Inspects raw font bytes for a valid SFNT header and optional `fvar` / `wght` axis.
     */
    fun inspectFontBytes(bytes: ByteArray): FontFileInspection {
        if (bytes.size < 12) return FontFileInspection(isValid = false)
        val tempRead = ByteArrayReader(bytes)
        return inspectWithReader(tempRead)
    }

    /**
     * Inspects a font [file] on disk without loading the entire multi-megabyte CJK font into RAM.
     */
    fun inspectFontFile(file: File): FontFileInspection {
        if (!file.exists() || !file.isFile || file.length() < 12L || file.length() > MAX_FONT_FILE_BYTES) {
            return FontFileInspection(isValid = false)
        }
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                inspectWithReader(RafReader(raf, file.length()))
            }
        }.getOrDefault(FontFileInspection(isValid = false))
    }

    private interface RandomReader {
        val length: Long
        fun readUInt16(offset: Long): Int?
        fun readInt32(offset: Long): Int?
        fun readUInt32(offset: Long): Long?
    }

    private class ByteArrayReader(private val data: ByteArray) : RandomReader {
        override val length: Long = data.size.toLong()

        override fun readUInt16(offset: Long): Int? {
            val i = offset.toInt()
            if (offset < 0 || i + 2 > data.size) return null
            return ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
        }

        override fun readInt32(offset: Long): Int? {
            val i = offset.toInt()
            if (offset < 0 || i + 4 > data.size) return null
            return ((data[i].toInt() and 0xFF) shl 24) or
                ((data[i + 1].toInt() and 0xFF) shl 16) or
                ((data[i + 2].toInt() and 0xFF) shl 8) or
                (data[i + 3].toInt() and 0xFF)
        }

        override fun readUInt32(offset: Long): Long? {
            val v = readInt32(offset) ?: return null
            return v.toLong() and 0xFFFFFFFFL
        }
    }

    private class RafReader(
        private val raf: RandomAccessFile,
        override val length: Long,
    ) : RandomReader {
        override fun readUInt16(offset: Long): Int? {
            if (offset < 0L || offset + 2L > length) return null
            raf.seek(offset)
            return raf.readUnsignedShort()
        }

        override fun readInt32(offset: Long): Int? {
            if (offset < 0L || offset + 4L > length) return null
            raf.seek(offset)
            return raf.readInt()
        }

        override fun readUInt32(offset: Long): Long? {
            val v = readInt32(offset) ?: return null
            return v.toLong() and 0xFFFFFFFFL
        }
    }

    private fun inspectWithReader(reader: RandomReader): FontFileInspection {
        val signature = reader.readInt32(0L) ?: return FontFileInspection(isValid = false)
        val sfntOffset: Long = when (signature) {
            SFNT_TRUE_TYPE, SFNT_OTTO, SFNT_TRUE, SFNT_TYP1 -> 0L
            SFNT_TTCF -> {
                val numFonts = reader.readUInt32(8L) ?: return FontFileInspection(isValid = false)
                if (numFonts < 1L) return FontFileInspection(isValid = false)
                reader.readUInt32(12L) ?: return FontFileInspection(isValid = false)
            }
            else -> return FontFileInspection(isValid = false)
        }

        val innerSig = if (sfntOffset == 0L) signature else {
            reader.readInt32(sfntOffset) ?: return FontFileInspection(isValid = false)
        }
        if (innerSig != SFNT_TRUE_TYPE && innerSig != SFNT_OTTO && innerSig != SFNT_TRUE && innerSig != SFNT_TYP1) {
            return FontFileInspection(isValid = false)
        }

        val numTables = reader.readUInt16(sfntOffset + 4L) ?: return FontFileInspection(isValid = false)
        if (numTables <= 0 || numTables > 512) return FontFileInspection(isValid = false)

        val dirStart = sfntOffset + 12L
        if (dirStart + numTables * 16L > reader.length) return FontFileInspection(isValid = false)

        var fvarOffset = -1L
        var fvarLength = 0L
        for (i in 0 until numTables) {
            val rec = dirStart + i * 16L
            val tag = reader.readInt32(rec) ?: return FontFileInspection(isValid = false)
            if (tag == TAG_FVAR) {
                fvarOffset = reader.readUInt32(rec + 8L) ?: return FontFileInspection(isValid = false)
                fvarLength = reader.readUInt32(rec + 12L) ?: return FontFileInspection(isValid = false)
                break
            }
        }

        if (fvarOffset < 0L || fvarLength < 16L || fvarOffset + fvarLength > reader.length) {
            return FontFileInspection(isValid = true, isVariable = false, hasWeightAxis = false)
        }

        val axesArrayOffset = reader.readUInt16(fvarOffset + 4L) ?: return FontFileInspection(isValid = true, isVariable = true)
        val axisCount = reader.readUInt16(fvarOffset + 8L) ?: return FontFileInspection(isValid = true, isVariable = true)
        val axisSize = reader.readUInt16(fvarOffset + 10L) ?: return FontFileInspection(isValid = true, isVariable = true)

        if (axisCount <= 0 || axisSize < 20 || axisCount > 64) {
            return FontFileInspection(isValid = true, isVariable = true, hasWeightAxis = false)
        }

        val axesStart = fvarOffset + axesArrayOffset.toLong()
        for (i in 0 until axisCount) {
            val entry = axesStart + i.toLong() * axisSize.toLong()
            if (entry + 20L > fvarOffset + fvarLength || entry + 20L > reader.length) break
            val axisTag = reader.readInt32(entry) ?: break
            if (axisTag == TAG_WGHT) {
                val minFixed = reader.readInt32(entry + 4L) ?: break
                val defFixed = reader.readInt32(entry + 8L) ?: break
                val maxFixed = reader.readInt32(entry + 12L) ?: break
                val minVal = minFixed / 65536f
                val defVal = defFixed / 65536f
                val maxVal = maxFixed / 65536f
                if (minVal.isFinite() && defVal.isFinite() && maxVal.isFinite() &&
                    maxVal > minVal && minVal >= 1f && maxVal <= 1000f
                ) {
                    val safeMin = minVal.coerceIn(100f, 900f)
                    val safeMax = maxVal.coerceIn(safeMin, 900f)
                    val safeDef = defVal.coerceIn(safeMin, safeMax)
                    return FontFileInspection(
                        isValid = true,
                        isVariable = true,
                        hasWeightAxis = safeMax > safeMin,
                        wghtAxis = FontWeightAxis(
                            min = safeMin,
                            defaultValue = safeDef,
                            max = safeMax,
                        ),
                    )
                }
            }
        }

        return FontFileInspection(isValid = true, isVariable = true, hasWeightAxis = false)
    }

    /**
     * Copies a user-selected font URI into internal storage and parses its variable-font metadata.
     */
    suspend fun importCustomFont(context: Context, uri: Uri): Result<ImportedFontInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val displayName = resolveDisplayName(context, uri)
                val rawExt = displayName.substringAfterLast('.', "").lowercase()
                val ext = if (rawExt in SUPPORTED_EXTENSIONS) rawExt else "ttf"

                val fontDir = CoverCacheStorageManager.resolveCustomFontDir(context, ensureExists = true)

                val tempFile = File(fontDir, "$CUSTOM_FONT_BASENAME.tmp")
                try {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: throw IllegalArgumentException("Unable to open selected font file")
                    input.use { src ->
                        FileOutputStream(tempFile).use { dst ->
                            val buf = ByteArray(16 * 1024)
                            var total = 0L
                            while (true) {
                                val read = src.read(buf)
                                if (read < 0) break
                                total += read
                                if (total > MAX_FONT_FILE_BYTES) {
                                    throw IllegalArgumentException("Font file exceeds 64 MB limit")
                                }
                                dst.write(buf, 0, read)
                            }
                            dst.flush()
                        }
                    }

                    val inspection = inspectFontFile(tempFile)
                    if (!inspection.isValid) {
                        throw IllegalArgumentException("Unsupported or corrupted font file")
                    }

                    // Remove any previous custom font file across both new and legacy directories
                    for (dir in CoverCacheStorageManager.allKnownCustomFontDirs(context)) {
                        if (!dir.isDirectory) continue
                        dir.listFiles()?.forEach { existing ->
                            if (existing != tempFile && existing.name.startsWith(CUSTOM_FONT_BASENAME)) {
                                existing.delete()
                            }
                        }
                    }

                    val finalFile = File(fontDir, "$CUSTOM_FONT_BASENAME.$ext")
                    if (finalFile.exists()) finalFile.delete()
                    if (!tempFile.renameTo(finalFile)) {
                        tempFile.copyTo(finalFile, overwrite = true)
                        tempFile.delete()
                    }

                    ImportedFontInfo(
                        displayName = displayName.ifBlank { finalFile.name },
                        path = finalFile.absolutePath,
                        isVariable = inspection.isVariable && inspection.hasWeightAxis,
                        wghtAxis = inspection.wghtAxis,
                    )
                } finally {
                    if (tempFile.exists()) tempFile.delete()
                }
            }
        }

    fun deleteCustomFont(context: Context, path: String?) {
        val allDirs = CoverCacheStorageManager.allKnownCustomFontDirs(context)
        if (!path.isNullOrBlank()) {
            runCatching {
                val target = File(path)
                val targetCanonical = target.canonicalPath
                val isManaged = allDirs.any { dir ->
                    targetCanonical.startsWith(dir.canonicalPath)
                }
                if (target.exists() && isManaged) {
                    target.delete()
                }
            }
        }
        for (fontDir in allDirs) {
            runCatching {
                fontDir.listFiles()?.forEach { f ->
                    if (f.name.startsWith(CUSTOM_FONT_BASENAME)) f.delete()
                }
            }
        }
    }

    /**
     * One-time migration: moves an existing custom font from legacy `data/data/.../files/custom_fonts`
     * to `Android/data/<package>/files/custom_fonts` (outside cache). Returns the new path if moved.
     */
    fun migrateLegacyFontToExternalIfNeeded(context: Context, config: GlobalFontConfig): String? {
        val currentPath = config.customFontPath?.takeIf { it.isNotBlank() } ?: return null
        val source = File(currentPath)
        if (!source.isFile || source.length() <= 0L) return null

        val legacyDir = File(context.filesDir, CUSTOM_FONT_DIR)
        val targetDir = CoverCacheStorageManager.resolveCustomFontDir(context, ensureExists = false)
        val legacyCanonical = runCatching { legacyDir.canonicalPath }.getOrDefault(legacyDir.absolutePath)
        val targetCanonical = runCatching { targetDir.canonicalPath }.getOrDefault(targetDir.absolutePath)
        if (targetCanonical == legacyCanonical) return null

        val sourceCanonical = runCatching { source.canonicalPath }.getOrDefault(source.absolutePath)
        if (!sourceCanonical.startsWith(legacyCanonical)) return null

        return runCatching {
            if (!targetDir.exists()) targetDir.mkdirs()
            val dest = File(targetDir, source.name)
            val tmp = File(targetDir, "${source.name}.tmp")
            source.copyTo(tmp, overwrite = true)
            if (tmp.length() != source.length()) {
                tmp.delete()
                return@runCatching null
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            if (dest.isFile && dest.length() == source.length()) {
                source.delete()
                dest.absolutePath
            } else {
                null
            }
        }.getOrNull()
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)?.trim().orEmpty()
                        if (name.isNotEmpty()) return name
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.trim().orEmpty().ifEmpty { "custom.ttf" }
    }

    /**
     * Adjusts a base [FontWeight] by the user's global weight offset (`targetWeight - baseAnchor`).
     */
    fun adjustWeight(
        baseWeight: FontWeight,
        targetWeight: Int,
        defaultAnchor: Int = GlobalFontConfig.DEFAULT_FONT_WEIGHT,
        minWeight: Int = GlobalFontConfig.MIN_FONT_WEIGHT,
        maxWeight: Int = GlobalFontConfig.MAX_FONT_WEIGHT,
    ): FontWeight {
        val delta = targetWeight - defaultAnchor
        return FontWeight((baseWeight.weight + delta).coerceIn(minWeight, maxWeight))
    }

    /**
     * Builds a Compose [FontFamily] for [config] (or `null` for [GlobalFontMode.DEFAULT] when
     * callers want to keep the app's original multi-family typography).
     *
     * For Variable Fonts (API 26+), generates a continuous [FontWeight] ladder (`100..900`)
     * backed by explicit `FontVariation.weight(...)` settings so Skia renders true variable glyphs.
     */
    @OptIn(ExperimentalTextApi::class)
    fun buildFontFamily(
        config: GlobalFontConfig,
        overrideWeight: Int? = null,
    ): FontFamily? {
        return when (config.mode) {
            GlobalFontMode.DEFAULT -> null
            GlobalFontMode.SYSTEM_SANS -> FontFamily.SansSerif
            GlobalFontMode.SYSTEM_SERIF -> FontFamily.Serif
            GlobalFontMode.SYSTEM_MONOSPACE -> FontFamily.Monospace
            GlobalFontMode.CUSTOM -> {
                val path = config.customFontPath?.takeIf { it.isNotBlank() } ?: return null
                val file = File(path)
                if (!file.exists() || !file.isFile || file.length() < 12L) return null
                val targetWght = (overrideWeight ?: config.clampedWeight)
                    .coerceIn(config.effectiveMinWeight, config.effectiveMaxWeight)
                runCatching {
                    if (config.customFontIsVariable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val minW = config.customFontWghtMin
                        val maxW = config.customFontWghtMax
                        val defaultAnchor = config.customFontWghtDefault.roundToInt()
                        val delta = targetWght - defaultAnchor
                        val stops = listOf(100, 200, 300, 400, 500, 600, 700, 800, 900)
                        val fonts = stops.map { stopWeight ->
                            val axisValue = (stopWeight + delta).toFloat().coerceIn(minW, maxW)
                            Font(
                                file = file,
                                weight = FontWeight(stopWeight),
                                style = FontStyle.Normal,
                                variationSettings = FontVariation.Settings(
                                    FontVariation.weight(axisValue.roundToInt()),
                                ),
                            )
                        }
                        FontFamily(fonts)
                    } else {
                        FontFamily(Font(file = file, weight = FontWeight.Normal, style = FontStyle.Normal))
                    }
                }.getOrNull()
            }
        }
    }

    /**
     * Builds a single-weight preview [FontFamily] so the settings preview card renders the
     * exact slider weight continuously while dragging (zero hierarchy offset distortion).
     */
    @OptIn(ExperimentalTextApi::class)
    fun buildPreviewFontFamily(
        config: GlobalFontConfig,
        previewWeight: Int,
    ): FontFamily? {
        if (config.mode != GlobalFontMode.CUSTOM) return buildFontFamily(config, previewWeight)
        val path = config.customFontPath?.takeIf { it.isNotBlank() } ?: return null
        val file = File(path)
        if (!file.exists() || !file.isFile || file.length() < 12L) return null
        val clamped = previewWeight.coerceIn(config.effectiveMinWeight, config.effectiveMaxWeight)
        return runCatching {
            if (config.customFontIsVariable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                FontFamily(
                    Font(
                        file = file,
                        weight = FontWeight(clamped),
                        style = FontStyle.Normal,
                        variationSettings = FontVariation.Settings(FontVariation.weight(clamped)),
                    )
                )
            } else {
                FontFamily(Font(file = file, weight = FontWeight.Normal, style = FontStyle.Normal))
            }
        }.getOrNull()
    }

    /**
     * Returns a [Typography] derived from [AppTypography] with the user's selected font family
     * and global weight adjustment applied to every Material 3 text role.
     */
    fun buildAppTypography(
        config: GlobalFontConfig,
        resolvedFamily: FontFamily?,
    ): Typography {
        val targetWeight = config.clampedWeight
        val defaultAnchor = config.effectiveDefaultWeight
        val isCustomVf = config.mode == GlobalFontMode.CUSTOM &&
            config.customFontIsVariable &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

        // For DEFAULT mode at default weight (400), return the exact built-in AppTypography instance.
        if (config.mode == GlobalFontMode.DEFAULT && targetWeight == GlobalFontConfig.DEFAULT_FONT_WEIGHT) {
            return AppTypography
        }

        fun TextStyle.adapt(keepOriginalFontWhenDefault: Boolean = true): TextStyle {
            val nextFamily = when {
                resolvedFamily != null -> resolvedFamily
                keepOriginalFontWhenDefault -> fontFamily
                else -> fontFamily
            }
            val nextWeight = if (isCustomVf) {
                // VF FontFamily already bakes the delta into each 100..900 stop via FontVariation.weight().
                fontWeight ?: FontWeight.Normal
            } else {
                adjustWeight(
                    baseWeight = fontWeight ?: FontWeight.Normal,
                    targetWeight = targetWeight,
                    defaultAnchor = defaultAnchor,
                )
            }
            return copy(fontFamily = nextFamily, fontWeight = nextWeight)
        }

        return AppTypography.copy(
            displayLarge = AppTypography.displayLarge.adapt(),
            displayMedium = AppTypography.displayMedium.adapt(),
            displaySmall = AppTypography.displaySmall.adapt(),
            headlineLarge = AppTypography.headlineLarge.adapt(),
            headlineMedium = AppTypography.headlineMedium.adapt(),
            headlineSmall = AppTypography.headlineSmall.adapt(),
            titleLarge = AppTypography.titleLarge.adapt(),
            titleMedium = AppTypography.titleMedium.adapt(),
            titleSmall = AppTypography.titleSmall.adapt(),
            bodyLarge = AppTypography.bodyLarge.adapt(),
            bodyMedium = AppTypography.bodyMedium.adapt(),
            bodySmall = AppTypography.bodySmall.adapt(),
            labelLarge = AppTypography.labelLarge.adapt(),
            labelMedium = AppTypography.labelMedium.adapt(),
            labelSmall = AppTypography.labelSmall.adapt(),
        )
    }
}
