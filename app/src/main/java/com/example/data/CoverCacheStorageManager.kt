package com.example.data

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.R
import java.io.File
import java.security.MessageDigest
import java.util.Locale

enum class CoverCacheLocationType {
    INTERNAL_CACHE,
    INTERNAL_FILES,
    EXTERNAL_CACHE,
    EXTERNAL_FILES,
    CUSTOM_SAF,
}

data class CoverCacheLocationConfig(
    val type: CoverCacheLocationType = CoverCacheLocationType.EXTERNAL_FILES,
    val volumeIndex: Int = 0,
    val customTreeUri: String? = null,
) {
    val optionId: String
        get() = CoverCacheStorageManager.buildOptionId(type, volumeIndex)
}

data class CoverCacheOption(
    val id: String,
    val type: CoverCacheLocationType,
    val volumeIndex: Int = 0,
    val displayLabel: String,
    val pathSummary: String,
    val availableBytes: Long,
    val customTreeUri: String? = null,
    val isSelected: Boolean = false,
)

data class StorageBreakdown(
    val coverCacheBytes: Long = 0L,
    val coverCacheFileCount: Int = 0,
    val originalCoverBytes: Long = 0L,
    val originalCoverFileCount: Int = 0,
    val legacyCoversBytes: Long = 0L,
    val coilDiskCacheBytes: Long = 0L,
    val sharedCoversBytes: Long = 0L,
    val customFontBytes: Long = 0L,
    val databaseBytes: Long = 0L,
    val activeLocationId: String = "${CoverCacheLocationType.EXTERNAL_FILES.name}_0",
    val activePathDisplay: String = "",
    val activeVolumeFreeBytes: Long = 0L,
    val isCustomSaf: Boolean = false,
) {
    val totalCoverRelatedBytes: Long
        get() = coverCacheBytes + originalCoverBytes + legacyCoversBytes + coilDiskCacheBytes + sharedCoversBytes

    val totalTrackedBytes: Long
        get() = totalCoverRelatedBytes + customFontBytes + databaseBytes
}

enum class CoverCacheMigrationMode {
    MOVE,
    CLEAR_AND_REBUILD,
}

enum class StorageTaskPhase {
    IDLE,
    CLEARING,
    MOVING,
    REBUILDING,
    OPTIMIZING,
}

data class MoveCacheResult(
    val movedFileCount: Int = 0,
    val movedBytes: Long = 0L,
    val failedFileCount: Int = 0,
    val remappedCoverUrisByFileName: Map<String, String> = emptyMap(),
)

data class CoverCacheTaskProgress(
    val phase: StorageTaskPhase = StorageTaskPhase.IDLE,
    val processed: Int = 0,
    val total: Int = 0,
) {
    val isBusy: Boolean get() = phase != StorageTaskPhase.IDLE
}

/**
 * Centralizes cover art cache storage paths, content-hash deduplication, size limits,
 * legacy `filesDir/covers` bloat cleanup, and zero-permission SAF custom cache folders.
 */
object CoverCacheStorageManager {
    private const val PREFS_NAME = "yunmu_cover_cache_prefs"
    private const val KEY_LOCATION_ID = "cover_cache_location_id"
    private const val KEY_CUSTOM_TREE_URI = "cover_cache_custom_tree_uri"
    private const val KEY_MIGRATED_TO_EXT_CACHE_V2 = "cover_cache_migrated_external_v2"
    private const val KEY_MIGRATED_TO_EXT_FILES_V3 = "cover_cache_migrated_external_files_v3"

    const val COVERS_DIR_NAME = "covers"
    const val EXTERNAL_PICTURES_SUBDIR = "cover_cache"
    const val COIL_CACHE_DIR_NAME = "coil_cover_cache"
    const val SHARED_COVERS_DIR_NAME = "shared_covers"
    const val SAF_SUBFOLDER_NAME = "FoxMusicPlayer_CoverCache"
    const val CUSTOM_FONT_DIR_NAME = "custom_fonts"
    const val DB_NAME = "yunmu_lyrics.db"

    const val STANDARD_COVER_MAX_DIM_PX = 1024
    const val STANDARD_COVER_JPEG_QUALITY = 86
    const val STANDARD_COVER_SKIP_REENCODE_BYTES = 160 * 1024
    const val ORIGINAL_COVER_CACHE_MAX_BYTES = 256L * 1024L * 1024L // 256 MB hard LRU cap
    const val COIL_DISK_CACHE_MAX_BYTES = 64L * 1024L * 1024L // 64 MB cap

    private const val SHARED_COVER_MAX_AGE_MS = 60L * 60L * 1000L // 1 hour

    @Volatile
    private var coilInstalled = false

    fun buildOptionId(type: CoverCacheLocationType, volumeIndex: Int = 0): String {
        return when (type) {
            CoverCacheLocationType.EXTERNAL_CACHE,
            CoverCacheLocationType.EXTERNAL_FILES,
            -> "${type.name}_$volumeIndex"
            else -> type.name
        }
    }

    fun parseOptionId(raw: String?): Pair<CoverCacheLocationType, Int> {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return CoverCacheLocationType.EXTERNAL_FILES to 0
        when (value) {
            CoverCacheLocationType.INTERNAL_CACHE.name -> return CoverCacheLocationType.INTERNAL_CACHE to 0
            CoverCacheLocationType.INTERNAL_FILES.name -> return CoverCacheLocationType.INTERNAL_FILES to 0
            CoverCacheLocationType.CUSTOM_SAF.name -> return CoverCacheLocationType.CUSTOM_SAF to 0
        }
        if (value.startsWith("${CoverCacheLocationType.EXTERNAL_CACHE.name}_")) {
            val idx = value.removePrefix("${CoverCacheLocationType.EXTERNAL_CACHE.name}_").toIntOrNull() ?: 0
            return CoverCacheLocationType.EXTERNAL_CACHE to idx.coerceAtLeast(0)
        }
        if (value.startsWith("${CoverCacheLocationType.EXTERNAL_FILES.name}_")) {
            val idx = value.removePrefix("${CoverCacheLocationType.EXTERNAL_FILES.name}_").toIntOrNull() ?: 0
            return CoverCacheLocationType.EXTERNAL_FILES to idx.coerceAtLeast(0)
        }
        return CoverCacheLocationType.EXTERNAL_FILES to 0
    }

    fun sha256ShortHex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(16)
        for (i in 0 until 8) {
            val b = digest[i].toInt() and 0xFF
            sb.append(HEX_CHARS[b ushr 4])
            sb.append(HEX_CHARS[b and 0x0F])
        }
        return sb.toString()
    }

    private const val HEX_CHARS = "0123456789abcdef"

    fun computeSampleSize(width: Int, height: Int, maxDim: Int): Int {
        if (width <= 0 || height <= 0 || maxDim <= 0) return 1
        var sample = 1
        while ((width / sample) > maxDim * 2 || (height / sample) > maxDim * 2) {
            sample *= 2
        }
        return sample.coerceAtLeast(1)
    }

    /**
     * Bounds parallel cover rebuild workers to balance flash I/O + JPEG decode throughput
     * against peak memory and UI responsiveness.
     */
    fun computeRebuildParallelism(availableProcessors: Int): Int {
        return (availableProcessors / 2).coerceIn(2, 6)
    }

    /**
     * Returns true when an already-compact JPEG cover can be stored directly without
     * decoding, scaling, and re-encoding it during cache rebuild.
     */
    fun shouldSkipReencode(
        rawExt: String,
        rawBytesSize: Int,
        width: Int,
        height: Int,
        maxDim: Int = STANDARD_COVER_MAX_DIM_PX,
    ): Boolean {
        if (rawBytesSize <= STANDARD_COVER_SKIP_REENCODE_BYTES) return true
        return rawExt == "jpg" &&
            width in 1..maxDim &&
            height in 1..maxDim &&
            rawBytesSize <= STANDARD_COVER_SKIP_JPEG_MAX_BYTES
    }

    const val STANDARD_COVER_SKIP_JPEG_MAX_BYTES = 350 * 1024

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        if (safe < 1024L) return "$safe B"
        val kb = safe / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.2f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    /**
     * Evicts oldest files (by `lastModified`) until total byte size fits within [maxBytes].
     */
    fun enforceLruCapOnFiles(files: List<File>, maxBytes: Long): Long {
        if (maxBytes <= 0L || files.isEmpty()) return 0L
        var total = files.sumOf { it.length().coerceAtLeast(0L) }
        if (total <= maxBytes) return 0L
        var freed = 0L
        val sorted = files.sortedBy { it.lastModified() }
        for (file in sorted) {
            if (total <= maxBytes) break
            val len = file.length().coerceAtLeast(0L)
            if (runCatching { file.delete() }.getOrDefault(false)) {
                total -= len
                freed += len
            }
        }
        return freed
    }

    /**
     * Resolves the default cache root directory under `Android/data/<package>/cache`.
     * Falls back to `context.cacheDir` only when external storage is unavailable/unmounted.
     */
    fun resolveDefaultCacheBaseDir(context: Context): File {
        val extPrimary = runCatching { context.getExternalCacheDirs().firstOrNull() }.getOrNull()
            ?: runCatching { context.externalCacheDir }.getOrNull()
        if (extPrimary != null && isDirUsable(extPrimary)) {
            return extPrimary
        }
        return context.cacheDir
    }

    fun resolveSharedCoversDir(context: Context, ensureExists: Boolean = true): File {
        val dir = File(resolveDefaultCacheBaseDir(context), SHARED_COVERS_DIR_NAME)
        if (ensureExists && !dir.exists()) {
            runCatching { dir.mkdirs() }
        }
        return dir
    }

    /**
     * Resolves the custom font directory under `Android/data/<package>/files/custom_fonts`
     * (outside `cache` so system cache cleanup never deletes user-imported fonts).
     * Falls back to `context.filesDir/custom_fonts` only when external storage is unavailable.
     */
    fun resolveCustomFontDir(context: Context, ensureExists: Boolean = false): File {
        val extFiles = runCatching { context.getExternalFilesDir(null) }.getOrNull()
        val base = if (extFiles != null && isDirUsable(extFiles)) extFiles else context.filesDir
        val dir = File(base, CUSTOM_FONT_DIR_NAME)
        if (ensureExists && !dir.exists()) {
            runCatching { dir.mkdirs() }
        }
        return dir
    }

    fun allKnownCustomFontDirs(context: Context): List<File> {
        val result = LinkedHashMap<String, File>()
        fun add(f: File?) {
            if (f != null) result[f.absolutePath] = f
        }
        runCatching { context.getExternalFilesDir(null) }.getOrNull()?.let { ext ->
            add(File(ext, CUSTOM_FONT_DIR_NAME))
        }
        add(File(context.filesDir, CUSTOM_FONT_DIR_NAME))
        return result.values.toList()
    }

    fun allKnownSharedCoversDirs(context: Context): List<File> {
        val result = LinkedHashMap<String, File>()
        fun add(f: File?) {
            if (f != null) result[f.absolutePath] = f
        }
        add(File(context.cacheDir, SHARED_COVERS_DIR_NAME))
        runCatching { context.getExternalCacheDirs() }.getOrNull()?.forEach { dir ->
            if (dir != null) add(File(dir, SHARED_COVERS_DIR_NAME))
        }
        return result.values.toList()
    }

    fun getActiveConfig(context: Context): CoverCacheLocationConfig {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val storedId = prefs.getString(KEY_LOCATION_ID, null)
        val customTreeUri = prefs.getString(KEY_CUSTOM_TREE_URI, null)?.takeIf { it.isNotBlank() }
        val defaultConfig = CoverCacheLocationConfig(CoverCacheLocationType.EXTERNAL_FILES, 0, null)

        if (storedId == null) {
            return defaultConfig
        }
        val (type, idx) = parseOptionId(storedId)
        if (type == CoverCacheLocationType.INTERNAL_CACHE ||
            type == CoverCacheLocationType.INTERNAL_FILES ||
            type == CoverCacheLocationType.EXTERNAL_CACHE
        ) {
            return defaultConfig
        }
        if (type == CoverCacheLocationType.CUSTOM_SAF && customTreeUri.isNullOrBlank()) {
            return defaultConfig
        }
        return CoverCacheLocationConfig(type, idx, if (type == CoverCacheLocationType.CUSTOM_SAF) customTreeUri else null)
    }

    fun saveActiveConfig(context: Context, config: CoverCacheLocationConfig) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_LOCATION_ID, config.optionId)
            .putString(KEY_CUSTOM_TREE_URI, config.customTreeUri)
            .putBoolean(KEY_MIGRATED_TO_EXT_CACHE_V2, true)
            .putBoolean(KEY_MIGRATED_TO_EXT_FILES_V3, true)
            .apply()
    }

    /**
     * One-time migration moving any existing cover/Coil files out of cache directories
     * (`Android/data/<pkg>/cache` or legacy `data/data`) into `Android/data/<pkg>/files/Pictures/cover_cache`
     * so users upgrading from earlier versions do not lose their cached covers.
     */
    fun migrateDefaultCacheToExternalFilesIfNeeded(context: Context): MoveCacheResult? {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_MIGRATED_TO_EXT_FILES_V3, false)) {
            return null
        }
        val active = getActiveConfig(appContext)
        if (active.type == CoverCacheLocationType.CUSTOM_SAF && !active.customTreeUri.isNullOrBlank()) {
            prefs.edit().putBoolean(KEY_MIGRATED_TO_EXT_FILES_V3, true).apply()
            return null
        }
        val defaultConfig = CoverCacheLocationConfig(CoverCacheLocationType.EXTERNAL_FILES, 0, null)
        val hasLeftoverLocalFiles = allKnownCoverDirs(appContext).any { dir ->
            val targetCanonical = runCatching { resolveCoversDirForConfig(appContext, defaultConfig).canonicalPath }
                .getOrDefault("")
            val canonical = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
            canonical != targetCanonical && dir.isDirectory && !dir.listFiles().isNullOrEmpty()
        } || allKnownCoilCacheDirs(appContext).any { dir ->
            val targetCanonical = runCatching { resolveCoilDiskCacheDir(appContext, defaultConfig).canonicalPath }
                .getOrDefault("")
            val canonical = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
            canonical != targetCanonical && dir.isDirectory && !dir.listFiles().isNullOrEmpty()
        }

        val moveResult = if (hasLeftoverLocalFiles) {
            moveCoverCaches(
                context = appContext,
                fromConfig = CoverCacheLocationConfig(CoverCacheLocationType.EXTERNAL_CACHE, 0, null),
                toConfig = defaultConfig,
            )
        } else {
            null
        }
        saveActiveConfig(appContext, defaultConfig)
        if (hasLeftoverLocalFiles) {
            installCoilImageLoader(appContext, forceReinstall = true)
        }
        return moveResult
    }

    fun resolveDefaultOption(context: Context): CoverCacheOption {
        val localized = AppLanguageManager.wrapContext(context)
        val active = getActiveConfig(context)
        val defaultConfig = CoverCacheLocationConfig(CoverCacheLocationType.EXTERNAL_FILES, 0, null)
        val target = resolveCoversDirForConfig(context, defaultConfig)
        val freeDir = target.takeIf { it.exists() } ?: target.parentFile ?: resolveDefaultCacheBaseDir(context)
        return CoverCacheOption(
            id = defaultConfig.optionId,
            type = CoverCacheLocationType.EXTERNAL_FILES,
            volumeIndex = 0,
            displayLabel = localized.getString(R.string.storage_loc_external_files),
            pathSummary = target.absolutePath,
            availableBytes = queryFreeBytes(freeDir),
            isSelected = active.optionId == defaultConfig.optionId,
        )
    }

    fun listAvailableOptions(context: Context): List<CoverCacheOption> {
        val localized = AppLanguageManager.wrapContext(context)
        val active = getActiveConfig(context)
        val options = mutableListOf(resolveDefaultOption(context))

        // Optional Custom SAF folder (only shown when actively selected)
        if (active.type == CoverCacheLocationType.CUSTOM_SAF && !active.customTreeUri.isNullOrBlank()) {
            options.add(
                CoverCacheOption(
                    id = CoverCacheLocationType.CUSTOM_SAF.name,
                    type = CoverCacheLocationType.CUSTOM_SAF,
                    displayLabel = localized.getString(R.string.storage_loc_custom_folder),
                    pathSummary = formatSafDisplayPath(active.customTreeUri),
                    availableBytes = 0L,
                    customTreeUri = active.customTreeUri,
                    isSelected = true,
                )
            )
        }

        return options
    }

    /**
     * Resolves the real [File] directory for extracted covers.
     * When [CoverCacheLocationType.CUSTOM_SAF] is active, returns `cacheDir/covers` as the local fallback
     * for components that require a [File] path (while SAF writes go through the SAF helpers).
     */
    fun resolveActiveCoversDir(context: Context, ensureExists: Boolean = true): File {
        val config = getActiveConfig(context)
        val dir = resolveCoversDirForConfig(context, config)
        if (ensureExists && !dir.exists()) {
            runCatching { dir.mkdirs() }
        }
        return dir
    }

    fun resolveCoversDirForConfig(context: Context, config: CoverCacheLocationConfig): File {
        val defaultBase = resolveDefaultCacheBaseDir(context)
        val candidate = when (config.type) {
            CoverCacheLocationType.INTERNAL_CACHE,
            CoverCacheLocationType.INTERNAL_FILES,
            -> File(defaultBase, COVERS_DIR_NAME)
            CoverCacheLocationType.EXTERNAL_CACHE -> {
                val base = runCatching { context.getExternalCacheDirs().getOrNull(config.volumeIndex) }.getOrNull()
                    ?: runCatching { context.externalCacheDir }.getOrNull()
                if (base != null && isDirUsable(base)) File(base, COVERS_DIR_NAME)
                else File(defaultBase, COVERS_DIR_NAME)
            }
            CoverCacheLocationType.EXTERNAL_FILES -> {
                val base = runCatching {
                    context.getExternalFilesDirs(Environment.DIRECTORY_PICTURES).getOrNull(config.volumeIndex)
                }.getOrNull() ?: runCatching { context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) }.getOrNull()
                if (base != null && isDirUsable(base)) File(base, EXTERNAL_PICTURES_SUBDIR)
                else File(defaultBase, COVERS_DIR_NAME)
            }
            CoverCacheLocationType.CUSTOM_SAF -> File(defaultBase, COVERS_DIR_NAME)
        }
        return candidate
    }

    fun resolveCoilDiskCacheDir(context: Context, config: CoverCacheLocationConfig = getActiveConfig(context)): File {
        val defaultBase = resolveDefaultCacheBaseDir(context)
        val base = when (config.type) {
            CoverCacheLocationType.INTERNAL_CACHE,
            CoverCacheLocationType.INTERNAL_FILES,
            -> defaultBase
            CoverCacheLocationType.EXTERNAL_CACHE -> {
                val ext = runCatching { context.getExternalCacheDirs().getOrNull(config.volumeIndex) }.getOrNull()
                    ?: runCatching { context.externalCacheDir }.getOrNull()
                if (ext != null && isDirUsable(ext)) ext else defaultBase
            }
            CoverCacheLocationType.EXTERNAL_FILES -> {
                val ext = runCatching {
                    context.getExternalFilesDirs(Environment.DIRECTORY_PICTURES).getOrNull(config.volumeIndex)
                }.getOrNull() ?: runCatching { context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) }.getOrNull()
                if (ext != null && isDirUsable(ext)) ext else defaultBase
            }
            CoverCacheLocationType.CUSTOM_SAF -> defaultBase
        }
        return File(base, COIL_CACHE_DIR_NAME)
    }

    fun legacyInternalCoversDir(context: Context): File = File(context.filesDir, COVERS_DIR_NAME)

    fun allKnownCoverDirs(context: Context): List<File> {
        val result = LinkedHashMap<String, File>()
        fun add(f: File?) {
            if (f != null) result[f.absolutePath] = f
        }
        add(File(context.cacheDir, COVERS_DIR_NAME))
        add(File(context.filesDir, COVERS_DIR_NAME))
        runCatching { context.getExternalCacheDirs() }.getOrNull()?.forEach { dir ->
            if (dir != null) add(File(dir, COVERS_DIR_NAME))
        }
        runCatching { context.getExternalFilesDirs(Environment.DIRECTORY_PICTURES) }.getOrNull()?.forEach { dir ->
            if (dir != null) add(File(dir, EXTERNAL_PICTURES_SUBDIR))
        }
        return result.values.toList()
    }

    fun allKnownCoilCacheDirs(context: Context): List<File> {
        val result = LinkedHashMap<String, File>()
        fun add(f: File?) {
            if (f != null) result[f.absolutePath] = f
        }
        add(File(context.cacheDir, COIL_CACHE_DIR_NAME))
        add(File(context.filesDir, COIL_CACHE_DIR_NAME))
        runCatching { context.getExternalCacheDirs() }.getOrNull()?.forEach { dir ->
            if (dir != null) add(File(dir, COIL_CACHE_DIR_NAME))
        }
        runCatching { context.getExternalFilesDirs(Environment.DIRECTORY_PICTURES) }.getOrNull()?.forEach { dir ->
            if (dir != null) add(File(dir, COIL_CACHE_DIR_NAME))
        }
        return result.values.toList()
    }

    fun isManagedCoverUri(context: Context, coverUri: String?): Boolean {
        if (coverUri.isNullOrBlank()) return false
        val base = coverUri.substringBefore('?')
        if (base.startsWith("content://media/external/audio/albumart", ignoreCase = true)) return true
        if (base.startsWith("file://", ignoreCase = true)) {
            val path = runCatching { Uri.parse(base).path }.getOrNull().orEmpty()
            if (path.isBlank()) return false
            return allKnownCoverDirs(context).any { dir -> path.startsWith(dir.absolutePath) }
        }
        val active = getActiveConfig(context)
        if (active.type == CoverCacheLocationType.CUSTOM_SAF && !active.customTreeUri.isNullOrBlank()) {
            val treeAuth = runCatching { Uri.parse(active.customTreeUri).authority }.getOrNull()
            val uriAuth = runCatching { Uri.parse(base).authority }.getOrNull()
            if (!treeAuth.isNullOrBlank() && treeAuth == uriAuth && base.contains(SAF_SUBFOLDER_NAME)) {
                return true
            }
        }
        return false
    }

    /**
     * Returns true when [coverUri] already points to an extracted `orig_<hash>` cache entry.
     */
    internal fun isOriginalCoverUri(coverUri: String?): Boolean {
        if (coverUri.isNullOrBlank()) return false
        val base = coverUri.substringBefore('?')
        val decoded = runCatching { Uri.decode(base) }.getOrNull() ?: base
            .replace("%2F", "/", ignoreCase = true)
            .replace("%3A", ":", ignoreCase = true)
        val fileName = decoded.substringAfterLast('/').substringAfterLast(':').trim()
        return fileName.startsWith("orig_", ignoreCase = true)
    }

    /**
     * Returns true when full-resolution embedded artwork extraction should be attempted for
     * [coverUri] (blank, MediaStore albumart thumbnail, or a managed compressed `cover_<hash>`
     * cache file). User-imported custom cover URIs return false so they are never overridden.
     */
    fun shouldExtractOriginalCover(context: Context, coverUri: String?): Boolean {
        val raw = coverUri?.trim()?.takeIf { it.isNotEmpty() } ?: return true
        val base = raw.substringBefore('?')
        if (base.startsWith("content://media/external/audio/albumart", ignoreCase = true)) {
            return true
        }
        return isManagedCoverUri(context, base) && !isOriginalCoverUri(base)
    }

    fun installCoilImageLoader(context: Context, forceReinstall: Boolean = false) {
        if (coilInstalled && !forceReinstall) return
        coilInstalled = true
        val appContext = context.applicationContext
        val diskDir = resolveCoilDiskCacheDir(appContext)
        runCatching { diskDir.mkdirs() }
        Coil.setImageLoader(
            ImageLoader.Builder(appContext)
                .memoryCache {
                    MemoryCache.Builder(appContext)
                        .maxSizePercent(0.15)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(diskDir)
                        .maxSizeBytes(COIL_DISK_CACHE_MAX_BYTES)
                        .build()
                }
                .allowRgb565(true)
                .respectCacheHeaders(false)
                .build()
        )
    }

    fun computeStorageBreakdown(context: Context): StorageBreakdown {
        val active = getActiveConfig(context)
        val activeDir = resolveCoversDirForConfig(context, active)
        val legacyDir = legacyInternalCoversDir(context)

        var stdBytes = 0L
        var stdCount = 0
        var origBytes = 0L
        var origCount = 0
        var legacyBytes = 0L

        if (active.type == CoverCacheLocationType.CUSTOM_SAF && !active.customTreeUri.isNullOrBlank()) {
            val safStats = computeSafFolderUsage(context, Uri.parse(active.customTreeUri))
            stdBytes = safStats.stdBytes
            stdCount = safStats.stdCount
            origBytes = safStats.origBytes
            origCount = safStats.origCount
        } else if (activeDir.isDirectory) {
            activeDir.listFiles()?.forEach { file ->
                if (file.isFile) {
                    val len = file.length().coerceAtLeast(0L)
                    if (file.name.startsWith("orig_")) {
                        origBytes += len
                        origCount++
                    } else {
                        stdBytes += len
                        stdCount++
                    }
                }
            }
        }

        // Count any files sitting in OTHER known cover directories (including legacy filesDir/covers)
        // so the user always sees bloated leftover caches.
        val activeCanonical = runCatching { activeDir.canonicalPath }.getOrDefault(activeDir.absolutePath)
        for (dir in allKnownCoverDirs(context)) {
            val canonical = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
            if (active.type != CoverCacheLocationType.CUSTOM_SAF && canonical == activeCanonical) continue
            legacyBytes += directorySizeBytes(dir)
        }

        val coilBytes = allKnownCoilCacheDirs(context).sumOf { directorySizeBytes(it) }
        val sharedBytes = allKnownSharedCoversDirs(context).sumOf { directorySizeBytes(it) }
        val fontBytes = allKnownCustomFontDirs(context).sumOf { directorySizeBytes(it) }
        val dbBytes = computeDatabaseBytes(context)

        val displayPath = if (active.type == CoverCacheLocationType.CUSTOM_SAF && !active.customTreeUri.isNullOrBlank()) {
            formatSafDisplayPath(active.customTreeUri)
        } else {
            activeDir.absolutePath
        }
        val freeBytes = if (active.type == CoverCacheLocationType.CUSTOM_SAF) {
            queryFreeBytes(resolveDefaultCacheBaseDir(context))
        } else {
            val existingAncestor = activeDir.takeIf { it.exists() } ?: activeDir.parentFile ?: resolveDefaultCacheBaseDir(context)
            queryFreeBytes(existingAncestor)
        }

        return StorageBreakdown(
            coverCacheBytes = stdBytes,
            coverCacheFileCount = stdCount,
            originalCoverBytes = origBytes,
            originalCoverFileCount = origCount,
            legacyCoversBytes = legacyBytes,
            coilDiskCacheBytes = coilBytes,
            sharedCoversBytes = sharedBytes,
            customFontBytes = fontBytes,
            databaseBytes = dbBytes,
            activeLocationId = active.optionId,
            activePathDisplay = displayPath,
            activeVolumeFreeBytes = freeBytes,
            isCustomSaf = active.type == CoverCacheLocationType.CUSTOM_SAF,
        )
    }

    /**
     * Removes stray `tmp_*` files, obsolete `data/data` transient caches (Coil & shared covers),
     * expired `shared_covers` files, and caps `orig_` cover files at 256 MB.
     */
    fun performLightweightHousekeeping(context: Context): Long {
        var freed = 0L
        val now = System.currentTimeMillis()

        // 1. Always purge transient Coil disk cache and shared_covers left inside data/data
        val defaultBase = resolveDefaultCacheBaseDir(context)
        val defaultCanonical = runCatching { defaultBase.canonicalPath }.getOrDefault(defaultBase.absolutePath)
        val internalCacheCanonical = runCatching { context.cacheDir.canonicalPath }.getOrDefault(context.cacheDir.absolutePath)
        if (defaultCanonical != internalCacheCanonical) {
            freed += deleteDirectoryContents(File(context.cacheDir, COIL_CACHE_DIR_NAME))
            freed += deleteDirectoryContents(File(context.filesDir, COIL_CACHE_DIR_NAME))
            freed += deleteDirectoryContents(File(context.cacheDir, SHARED_COVERS_DIR_NAME))
        }

        // 2. Clean expired shared covers across all volumes
        for (sharedDir in allKnownSharedCoversDirs(context)) {
            if (!sharedDir.isDirectory) continue
            sharedDir.listFiles()?.forEach { file ->
                if (file.isFile && now - file.lastModified() > SHARED_COVER_MAX_AGE_MS) {
                    val len = file.length().coerceAtLeast(0L)
                    if (runCatching { file.delete() }.getOrDefault(false)) freed += len
                }
            }
        }

        // 3. Clean leftover tmp_* files and enforce orig_ cap in all local cover dirs
        val origFiles = mutableListOf<File>()
        for (dir in allKnownCoverDirs(context)) {
            if (!dir.isDirectory) continue
            dir.listFiles()?.forEach { file ->
                if (!file.isFile) return@forEach
                if (file.name.startsWith("tmp_") && now - file.lastModified() > 5L * 60L * 1000L) {
                    val len = file.length().coerceAtLeast(0L)
                    if (runCatching { file.delete() }.getOrDefault(false)) freed += len
                } else if (file.name.startsWith("orig_")) {
                    origFiles.add(file)
                }
            }
        }
        freed += enforceLruCapOnFiles(origFiles, ORIGINAL_COVER_CACHE_MAX_BYTES)
        return freed
    }

    /**
     * Determines whether a cached cover file name in the active cover directory should be kept
     * during an incremental optimize/rebuild pass.
     */
    internal fun shouldKeepCoverFileName(
        fileName: String,
        activeCoverFileNames: Set<String>,
        activeContentHashes: Set<String>,
    ): Boolean {
        if (fileName.isBlank() || fileName.startsWith("tmp_")) return false
        if (fileName in activeCoverFileNames) return true
        if (fileName.startsWith("orig_")) {
            val hash = fileName.removePrefix("orig_").substringBeforeLast('.')
            return hash.isNotEmpty() && hash in activeContentHashes
        }
        return false
    }

    data class PruneCacheResult(
        val freedBytes: Long,
        val deletedActiveCount: Int,
    )

    /**
     * Deletes outdated/unreferenced cover files in the active cover directory (keeping active
     * `cover_<hash>` files and matching `orig_<hash>` files), purges legacy/other-path leftover
     * cover directories and shared temp covers, and runs lightweight housekeeping.
     */
    fun pruneStaleCoverCaches(
        context: Context,
        activeConfig: CoverCacheLocationConfig,
        activeCoverFileNames: Set<String>,
        activeContentHashes: Set<String>,
        safFolderUri: Uri? = null,
        knownSafFileNames: Set<String>? = null,
    ): PruneCacheResult {
        var freed = 0L
        var deletedActiveCount = 0

        val activeIsSaf = activeConfig.type == CoverCacheLocationType.CUSTOM_SAF &&
            !activeConfig.customTreeUri.isNullOrBlank()
        val activeLocalDir = resolveCoversDirForConfig(context, activeConfig)
        val activeLocalCanonical = runCatching { activeLocalDir.canonicalPath }
            .getOrDefault(activeLocalDir.absolutePath)

        // 1. Prune stale files in the active cache directory
        if (activeIsSaf) {
            val hasPotentialStale = knownSafFileNames == null ||
                knownSafFileNames.any { !shouldKeepCoverFileName(it, activeCoverFileNames, activeContentHashes) }
            if (hasPotentialStale) {
                runCatching {
                    val treeUri = Uri.parse(activeConfig.customTreeUri)
                    val folderUri = safFolderUri ?: findOrCreateSafCacheFolder(context, treeUri)
                    if (folderUri != null) {
                        val folderDocId = DocumentsContract.getDocumentId(folderUri)
                        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folderDocId)
                        val staleDocs = mutableListOf<Pair<Uri, Long>>()
                        context.contentResolver.query(
                            childrenUri,
                            arrayOf(
                                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                                DocumentsContract.Document.COLUMN_MIME_TYPE,
                                DocumentsContract.Document.COLUMN_SIZE,
                            ),
                            null,
                            null,
                            null,
                        )?.use { cursor ->
                            while (cursor.moveToNext()) {
                                val mime = cursor.getString(2).orEmpty()
                                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                                val docId = cursor.getString(0) ?: continue
                                val name = cursor.getString(1).orEmpty()
                                val size = cursor.getLong(3).coerceAtLeast(0L)
                                if (!shouldKeepCoverFileName(name, activeCoverFileNames, activeContentHashes)) {
                                    staleDocs.add(DocumentsContract.buildDocumentUriUsingTree(treeUri, docId) to size)
                                }
                            }
                        }
                        for ((docUri, size) in staleDocs) {
                            if (runCatching { DocumentsContract.deleteDocument(context.contentResolver, docUri) }.getOrDefault(false)) {
                                freed += size
                                deletedActiveCount += 1
                            }
                        }
                    }
                }
            }
        } else if (activeLocalDir.isDirectory) {
            activeLocalDir.listFiles()?.forEach { file ->
                if (file.isFile && !shouldKeepCoverFileName(file.name, activeCoverFileNames, activeContentHashes)) {
                    val len = file.length().coerceAtLeast(0L)
                    if (runCatching { file.delete() }.getOrDefault(false)) {
                        freed += len
                        deletedActiveCount += 1
                    }
                }
            }
        }

        // 2. Always purge legacy / other-path leftover cover directories
        for (dir in allKnownCoverDirs(context)) {
            val canonical = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
            if (!activeIsSaf && canonical == activeLocalCanonical) continue
            freed += deleteDirectoryContents(dir)
        }

        // 3. Purge temporary shared covers and enforce orig_ cap / tmp cleanup
        for (dir in allKnownSharedCoversDirs(context)) {
            freed += deleteDirectoryContents(dir)
        }
        freed += performLightweightHousekeeping(context)
        return PruneCacheResult(freedBytes = freed, deletedActiveCount = deletedActiveCount)
    }

    /**
     * Clears ALL known local cover cache directories, Coil caches, shared cover temp files,
     * and (optionally) the custom SAF cache subfolder.
     */
    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun clearAllCoverCaches(context: Context, customTreeUriToClear: String? = null): Long {
        var freed = 0L
        for (dir in allKnownCoverDirs(context)) {
            freed += deleteDirectoryContents(dir)
        }
        for (dir in allKnownCoilCacheDirs(context)) {
            freed += deleteDirectoryContents(dir)
        }
        for (dir in allKnownSharedCoversDirs(context)) {
            freed += deleteDirectoryContents(dir)
        }

        val active = getActiveConfig(context)
        val safUriStr = customTreeUriToClear ?: if (active.type == CoverCacheLocationType.CUSTOM_SAF) active.customTreeUri else null
        if (!safUriStr.isNullOrBlank()) {
            freed += runCatching { clearSafCacheFolder(context, Uri.parse(safUriStr)) }.getOrDefault(0L)
        }

        runCatching {
            val loader = Coil.imageLoader(context)
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
        }
        return freed
    }

    /**
     * Moves existing cover caches (and Coil disk cache for file-backed destinations) from
     * [fromConfig] (plus any leftover local cover directories) to [toConfig].
     * Source files are only deleted after a verified copy completes so no data is lost on error.
     */
    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun moveCoverCaches(
        context: Context,
        fromConfig: CoverCacheLocationConfig,
        toConfig: CoverCacheLocationConfig,
        onProgress: (processed: Int, total: Int) -> Unit = { _, _ -> },
    ): MoveCacheResult {
        val targetIsSaf = toConfig.type == CoverCacheLocationType.CUSTOM_SAF && !toConfig.customTreeUri.isNullOrBlank()
        val fromIsSaf = fromConfig.type == CoverCacheLocationType.CUSTOM_SAF && !fromConfig.customTreeUri.isNullOrBlank()
        val targetLocalCoversDir = resolveCoversDirForConfig(context, toConfig).apply {
            if (!targetIsSaf && !exists()) runCatching { mkdirs() }
        }
        val targetLocalCanonical = runCatching { targetLocalCoversDir.canonicalPath }
            .getOrDefault(targetLocalCoversDir.absolutePath)
        val targetCoilDir = resolveCoilDiskCacheDir(context, toConfig).apply {
            if (!exists()) runCatching { mkdirs() }
        }
        val targetCoilCanonical = runCatching { targetCoilDir.canonicalPath }
            .getOrDefault(targetCoilDir.absolutePath)

        // Collect all source cover files (local + optional old SAF)
        val localSourceFiles = mutableListOf<File>()
        for (dir in allKnownCoverDirs(context)) {
            if (!dir.isDirectory) continue
            val canonical = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
            if (!targetIsSaf && canonical == targetLocalCanonical) continue
            dir.listFiles()?.forEach { f ->
                if (f.isFile) {
                    if (f.name.startsWith("tmp_")) {
                        runCatching { f.delete() }
                    } else {
                        localSourceFiles.add(f)
                    }
                }
            }
        }
        // Prefer newest file when duplicates exist across legacy/active local dirs
        val sortedLocalSources = localSourceFiles.sortedByDescending { it.lastModified() }

        val fromSafUri = if (fromIsSaf) Uri.parse(fromConfig.customTreeUri) else null
        val targetSafUri = if (targetIsSaf) Uri.parse(toConfig.customTreeUri) else null
        val sameSafTree = fromSafUri != null && targetSafUri != null && fromSafUri == targetSafUri
        val safSourceDocs = if (fromSafUri != null && !sameSafTree) {
            listSafCacheDocuments(context, fromSafUri)
        } else {
            emptyList()
        }

        // Collect Coil disk cache files to move
        val coilSourceFiles = mutableListOf<Pair<File, String>>() // (sourceFile, relativePath)
        for (dir in allKnownCoilCacheDirs(context)) {
            if (!dir.isDirectory) continue
            val canonical = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
            if (canonical == targetCoilCanonical) continue
            dir.walkTopDown().forEach { entry ->
                if (entry.isFile) {
                    val rel = entry.relativeTo(dir).path
                    coilSourceFiles.add(entry to rel)
                }
            }
        }

        val totalWork = (sortedLocalSources.size + safSourceDocs.size + coilSourceFiles.size).coerceAtLeast(0)
        if (totalWork > 0) {
            onProgress(0, totalWork)
        }

        var processed = 0
        var movedCount = 0
        var movedBytes = 0L
        var failedCount = 0
        val movedUriByName = LinkedHashMap<String, String>()

        // 1. Move local cover files
        for (src in sortedLocalSources) {
            val fileName = src.name
            val srcLen = src.length().coerceAtLeast(0L)
            if (movedUriByName.containsKey(fileName)) {
                // Duplicate older copy already migrated from a newer source file
                runCatching { src.delete() }
            } else if (targetSafUri != null) {
                val movedUri = copyFileToSaf(context, targetSafUri, src)
                if (!movedUri.isNullOrBlank()) {
                    movedUriByName[fileName] = movedUri
                    if (runCatching { src.delete() }.getOrDefault(false)) {
                        movedCount++
                        movedBytes += srcLen
                    } else {
                        movedCount++
                        movedBytes += srcLen
                    }
                } else {
                    failedCount++
                }
            } else {
                val dest = File(targetLocalCoversDir, fileName)
                val ok = copyFileVerified(src, dest)
                if (ok) {
                    movedUriByName[fileName] = Uri.fromFile(dest).toString()
                    movedCount++
                    movedBytes += dest.length().coerceAtLeast(srcLen)
                    runCatching { src.delete() }
                } else {
                    failedCount++
                }
            }
            processed++
            onProgress(processed, totalWork)
        }

        // 2. Move old SAF cover files (when switching away from a SAF folder)
        for (doc in safSourceDocs) {
            val fileName = doc.displayName
            if (fileName.startsWith("tmp_")) {
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, doc.uri) }
                processed++
                onProgress(processed, totalWork)
                continue
            }
            if (movedUriByName.containsKey(fileName)) {
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, doc.uri) }
                processed++
                onProgress(processed, totalWork)
                continue
            }
            if (targetSafUri != null) {
                val copiedUri = copySafDocToSaf(context, targetSafUri, doc)
                if (!copiedUri.isNullOrBlank()) {
                    movedUriByName[fileName] = copiedUri
                    movedCount++
                    movedBytes += doc.sizeBytes
                    runCatching { DocumentsContract.deleteDocument(context.contentResolver, doc.uri) }
                } else {
                    failedCount++
                }
            } else {
                val dest = File(targetLocalCoversDir, fileName)
                val ok = copySafDocToFile(context, doc, dest)
                if (ok) {
                    movedUriByName[fileName] = Uri.fromFile(dest).toString()
                    movedCount++
                    movedBytes += dest.length().coerceAtLeast(0L)
                    runCatching { DocumentsContract.deleteDocument(context.contentResolver, doc.uri) }
                } else {
                    failedCount++
                }
            }
            processed++
            onProgress(processed, totalWork)
        }

        // 3. Move Coil disk cache files
        for ((src, rel) in coilSourceFiles) {
            val dest = File(targetCoilDir, rel)
            val ok = copyFileVerified(src, dest)
            if (ok) {
                movedCount++
                movedBytes += dest.length().coerceAtLeast(0L)
                runCatching { src.delete() }
            } else {
                failedCount++
            }
            processed++
            onProgress(processed, totalWork)
        }

        // Remove empty leftover subdirectories in non-target Coil dirs
        for (dir in allKnownCoilCacheDirs(context)) {
            if (!dir.isDirectory) continue
            val canonical = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
            if (canonical == targetCoilCanonical) continue
            pruneEmptyDirs(dir)
        }

        runCatching {
            Coil.imageLoader(context).memoryCache?.clear()
        }

        return MoveCacheResult(
            movedFileCount = movedCount,
            movedBytes = movedBytes,
            failedFileCount = failedCount,
            remappedCoverUrisByFileName = movedUriByName,
        )
    }

    /**
     * Pure helper that remaps a track's managed cover URI to its moved destination URI
     * while preserving any cache-busting `?v=...` query suffix.
     */
    fun resolveMovedCoverUri(
        currentCoverUri: String?,
        movedUriByFileName: Map<String, String>,
        targetLocalDir: File? = null,
    ): String? {
        if (currentCoverUri.isNullOrBlank()) return null
        val base = currentCoverUri.substringBefore('?')
        val query = if (currentCoverUri.contains('?')) {
            "?" + currentCoverUri.substringAfter('?')
        } else {
            ""
        }
        if (base.startsWith("content://media/external/audio/albumart", ignoreCase = true)) {
            return null
        }
        val rawName = when {
            base.startsWith("file://", ignoreCase = true) -> {
                val path = runCatching { Uri.parse(base).path }.getOrNull() ?: base.removePrefix("file://")
                path.substringAfterLast('/').substringAfterLast('\\')
            }
            base.startsWith("content://", ignoreCase = true) -> {
                val lastSeg = runCatching { Uri.parse(base).lastPathSegment }.getOrNull().orEmpty()
                lastSeg.substringAfterLast('/').substringAfterLast(':')
            }
            else -> return null
        }.takeIf { it.isNotBlank() } ?: return null

        val mapped = movedUriByFileName[rawName]
        if (!mapped.isNullOrBlank()) {
            val candidate = "$mapped$query"
            return if (candidate != currentCoverUri) candidate else null
        }
        if (targetLocalDir != null) {
            val file = File(targetLocalDir, rawName)
            if (file.isFile) {
                val candidate = "${Uri.fromFile(file)}$query"
                return if (candidate != currentCoverUri) candidate else null
            }
        }
        return null
    }

    private data class SafCacheDoc(
        val uri: Uri,
        val displayName: String,
        val mimeType: String,
        val sizeBytes: Long,
    )

    private fun listSafCacheDocuments(context: Context, treeUri: Uri): List<SafCacheDoc> {
        return runCatching {
            val folderUri = findExistingSafCacheFolder(context, treeUri) ?: return@runCatching emptyList()
            val folderDocId = DocumentsContract.getDocumentId(folderUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folderDocId)
            val result = mutableListOf<SafCacheDoc>()
            context.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val mime = cursor.getString(2).orEmpty()
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    val docId = cursor.getString(0) ?: continue
                    val name = cursor.getString(1).orEmpty()
                    if (name.isBlank()) continue
                    val size = if (cursor.isNull(3)) 0L else cursor.getLong(3).coerceAtLeast(0L)
                    result.add(
                        SafCacheDoc(
                            uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId),
                            displayName = name,
                            mimeType = mime.ifBlank { inferMimeType(name) },
                            sizeBytes = size,
                        )
                    )
                }
            }
            result
        }.getOrDefault(emptyList())
    }

    private fun inferMimeType(fileName: String): String {
        return when (fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            else -> "image/jpeg"
        }
    }

    private fun copyFileVerified(src: File, dest: File): Boolean {
        return runCatching {
            val srcCanonical = src.canonicalPath
            val destCanonical = dest.canonicalPath
            if (srcCanonical == destCanonical) return@runCatching true
            dest.parentFile?.let { if (!it.exists()) it.mkdirs() }
            if (dest.isFile && dest.length() == src.length() && dest.length() > 0L) {
                return@runCatching true
            }
            val temp = File(dest.parentFile, "tmp_${dest.name}.${System.nanoTime()}")
            src.inputStream().use { input ->
                temp.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                    output.flush()
                }
            }
            if (temp.length() != src.length()) {
                temp.delete()
                return@runCatching false
            }
            if (dest.exists() && !dest.delete()) {
                temp.delete()
                return@runCatching false
            }
            if (!temp.renameTo(dest)) {
                temp.copyTo(dest, overwrite = true)
                temp.delete()
            }
            dest.isFile && dest.length() == src.length()
        }.getOrDefault(false)
    }

    private fun copyFileToSaf(context: Context, treeUri: Uri, src: File): String? {
        return runCatching {
            val folderUri = findOrCreateSafCacheFolder(context, treeUri) ?: return@runCatching null
            val existing = findSafChildByName(context, treeUri, folderUri, src.name)
            if (existing != null) {
                return@runCatching existing.toString()
            }
            val created = DocumentsContract.createDocument(
                context.contentResolver,
                folderUri,
                inferMimeType(src.name),
                src.name,
            ) ?: return@runCatching null
            src.inputStream().use { input ->
                context.contentResolver.openOutputStream(created, "w")?.use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                    output.flush()
                } ?: return@runCatching null
            }
            created.toString()
        }.getOrNull()
    }

    private fun copySafDocToFile(context: Context, doc: SafCacheDoc, dest: File): Boolean {
        return runCatching {
            dest.parentFile?.let { if (!it.exists()) it.mkdirs() }
            if (dest.isFile && dest.length() > 0L && (doc.sizeBytes <= 0L || dest.length() == doc.sizeBytes)) {
                return@runCatching true
            }
            val temp = File(dest.parentFile, "tmp_${dest.name}.${System.nanoTime()}")
            var copiedBytes = 0L
            context.contentResolver.openInputStream(doc.uri)?.use { input ->
                temp.outputStream().use { output ->
                    copiedBytes = input.copyTo(output, bufferSize = 32 * 1024)
                    output.flush()
                }
            } ?: return@runCatching false
            if (copiedBytes <= 0L && doc.sizeBytes > 0L) {
                temp.delete()
                return@runCatching false
            }
            if (dest.exists() && !dest.delete()) {
                temp.delete()
                return@runCatching false
            }
            if (!temp.renameTo(dest)) {
                temp.copyTo(dest, overwrite = true)
                temp.delete()
            }
            dest.isFile
        }.getOrDefault(false)
    }

    private fun copySafDocToSaf(context: Context, targetTreeUri: Uri, doc: SafCacheDoc): String? {
        return runCatching {
            val folderUri = findOrCreateSafCacheFolder(context, targetTreeUri) ?: return@runCatching null
            val existing = findSafChildByName(context, targetTreeUri, folderUri, doc.displayName)
            if (existing != null) return@runCatching existing.toString()
            val created = DocumentsContract.createDocument(
                context.contentResolver,
                folderUri,
                doc.mimeType,
                doc.displayName,
            ) ?: return@runCatching null
            context.contentResolver.openInputStream(doc.uri)?.use { input ->
                context.contentResolver.openOutputStream(created, "w")?.use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                    output.flush()
                } ?: return@runCatching null
            } ?: return@runCatching null
            created.toString()
        }.getOrNull()
    }

    private fun pruneEmptyDirs(dir: File) {
        if (!dir.isDirectory) return
        dir.listFiles()?.forEach { child ->
            if (child.isDirectory) pruneEmptyDirs(child)
        }
        if (dir.listFiles().isNullOrEmpty()) {
            runCatching { dir.delete() }
        }
    }

    /**
     * Deletes unreferenced cover files across all known local cover directories (and `orig_` files).
     */
    fun pruneUnreferencedCovers(context: Context, activeCoverUris: Set<String>, includeLegacyOriginals: Boolean = true): Long {
        val keepPaths = HashSet<String>()
        for (raw in activeCoverUris) {
            val base = raw.substringBefore('?')
            if (base.startsWith("file://", ignoreCase = true)) {
                runCatching { Uri.parse(base).path }.getOrNull()?.let { path ->
                    keepPaths.add(runCatching { File(path).canonicalPath }.getOrDefault(path))
                }
            }
        }
        var freed = 0L
        for (dir in allKnownCoverDirs(context)) {
            if (!dir.isDirectory) continue
            dir.listFiles()?.forEach { file ->
                if (!file.isFile) return@forEach
                val isTmp = file.name.startsWith("tmp_")
                val isOrig = file.name.startsWith("orig_")
                val canonical = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
                if (isTmp || (includeLegacyOriginals && isOrig) || canonical !in keepPaths) {
                    val len = file.length().coerceAtLeast(0L)
                    if (runCatching { file.delete() }.getOrDefault(false)) freed += len
                }
            }
        }
        return freed
    }

    fun formatSafDisplayPath(treeUriString: String): String {
        return runCatching {
            val uri = Uri.parse(treeUriString)
            val docId = DocumentsContract.getTreeDocumentId(uri)
            val readable = when {
                docId.startsWith("primary:") -> "/storage/emulated/0/${docId.removePrefix("primary:")}"
                docId.contains(':') -> {
                    val vol = docId.substringBefore(':')
                    val sub = docId.substringAfter(':')
                    "/storage/$vol/$sub"
                }
                else -> docId
            }
            "$readable/$SAF_SUBFOLDER_NAME"
        }.getOrDefault(treeUriString)
    }

    fun findOrCreateSafCacheFolder(context: Context, treeUri: Uri): Uri? {
        return runCatching {
            val resolver = context.contentResolver
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
            resolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(1)
                    val mime = cursor.getString(2)
                    if (name == SAF_SUBFOLDER_NAME && mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        val docId = cursor.getString(0)
                        return@runCatching DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    }
                }
            }
            DocumentsContract.createDocument(
                resolver,
                rootUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                SAF_SUBFOLDER_NAME,
            )
        }.getOrNull()
    }

    fun writeCoverToSaf(
        context: Context,
        treeUri: Uri,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
    ): String? {
        return runCatching {
            val folderUri = findOrCreateSafCacheFolder(context, treeUri) ?: return@runCatching null
            val existing = findSafChildByName(context, treeUri, folderUri, fileName)
            if (existing != null) {
                return@runCatching existing.toString()
            }
            writeCoverToSafFolder(context, folderUri, fileName, mimeType, bytes)
        }.getOrNull()
    }

    /**
     * Creates/finds the SAF cache subfolder once and indexes all existing child document URIs
     * in a single directory query so bulk rebuilds run in O(N) instead of O(N²).
     */
    fun listSafCacheFileUris(context: Context, treeUri: Uri): Pair<Uri?, Map<String, String>> {
        val folderUri = findOrCreateSafCacheFolder(context, treeUri) ?: return null to emptyMap()
        val existing = LinkedHashMap<String, String>()
        runCatching {
            val folderDocId = DocumentsContract.getDocumentId(folderUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folderDocId)
            context.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val mime = cursor.getString(2).orEmpty()
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    val docId = cursor.getString(0) ?: continue
                    val name = cursor.getString(1).orEmpty()
                    if (name.isBlank()) continue
                    existing[name] = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId).toString()
                }
            }
        }
        return folderUri to existing
    }

    /**
     * Writes a cover file directly into an already-resolved SAF cache [folderUri] without
     * rescanning the directory. Callers should consult a pre-indexed map first to avoid duplicates.
     */
    fun writeCoverToSafFolder(
        context: Context,
        folderUri: Uri,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
    ): String? {
        return runCatching {
            val created = DocumentsContract.createDocument(
                context.contentResolver,
                folderUri,
                mimeType,
                fileName,
            ) ?: return@runCatching null
            context.contentResolver.openOutputStream(created, "w")?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: return@runCatching null
            created.toString()
        }.getOrNull()
    }

    fun findSafCoverUri(
        context: Context,
        treeUri: Uri,
        fileName: String,
    ): String? {
        return runCatching {
            val folderUri = findOrCreateSafCacheFolder(context, treeUri) ?: return@runCatching null
            findSafChildByName(context, treeUri, folderUri, fileName)?.toString()
        }.getOrNull()
    }

    private fun findSafChildByName(
        context: Context,
        treeUri: Uri,
        folderUri: Uri,
        targetName: String,
    ): Uri? {
        val folderDocId = DocumentsContract.getDocumentId(folderUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folderDocId)
        return context.contentResolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            ),
            null,
            null,
            null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                if (cursor.getString(1) == targetName) {
                    val docId = cursor.getString(0)
                    return@use DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                }
            }
            null
        }
    }

    private data class SafFolderStats(
        val stdBytes: Long = 0L,
        val stdCount: Int = 0,
        val origBytes: Long = 0L,
        val origCount: Int = 0,
    )

    private fun computeSafFolderUsage(context: Context, treeUri: Uri): SafFolderStats {
        return runCatching {
            val folderUri = findExistingSafCacheFolder(context, treeUri) ?: return@runCatching SafFolderStats()
            val folderDocId = DocumentsContract.getDocumentId(folderUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folderDocId)
            var stdBytes = 0L
            var stdCount = 0
            var origBytes = 0L
            var origCount = 0
            context.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_SIZE,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(0).orEmpty()
                    val size = if (cursor.isNull(1)) 0L else cursor.getLong(1).coerceAtLeast(0L)
                    if (name.startsWith("orig_")) {
                        origBytes += size
                        origCount++
                    } else {
                        stdBytes += size
                        stdCount++
                    }
                }
            }
            SafFolderStats(stdBytes, stdCount, origBytes, origCount)
        }.getOrDefault(SafFolderStats())
    }

    private fun findExistingSafCacheFolder(context: Context, treeUri: Uri): Uri? {
        return runCatching {
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
            context.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    if (cursor.getString(1) == SAF_SUBFOLDER_NAME &&
                        cursor.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR
                    ) {
                        return@runCatching DocumentsContract.buildDocumentUriUsingTree(treeUri, cursor.getString(0))
                    }
                }
                null
            }
        }.getOrNull()
    }

    private fun clearSafCacheFolder(context: Context, treeUri: Uri): Long {
        val folderUri = findExistingSafCacheFolder(context, treeUri) ?: return 0L
        val folderDocId = DocumentsContract.getDocumentId(folderUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folderDocId)
        val docsToDelete = mutableListOf<Pair<Uri, Long>>()
        context.contentResolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_SIZE,
            ),
            null,
            null,
            null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val docId = cursor.getString(0)
                val size = if (cursor.isNull(1)) 0L else cursor.getLong(1).coerceAtLeast(0L)
                docsToDelete.add(DocumentsContract.buildDocumentUriUsingTree(treeUri, docId) to size)
            }
        }
        var freed = 0L
        for ((docUri, size) in docsToDelete) {
            if (runCatching { DocumentsContract.deleteDocument(context.contentResolver, docUri) }.getOrDefault(false)) {
                freed += size
            }
        }
        return freed
    }

    private fun computeDatabaseBytes(context: Context): Long {
        val dbFile = context.getDatabasePath(DB_NAME)
        val walFile = File(dbFile.absolutePath + "-wal")
        val shmFile = File(dbFile.absolutePath + "-shm")
        return listOf(dbFile, walFile, shmFile).sumOf { if (it.isFile) it.length().coerceAtLeast(0L) else 0L }
    }

    private fun directorySizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        if (dir.isFile) return dir.length().coerceAtLeast(0L)
        var total = 0L
        dir.walkTopDown().forEach { entry ->
            if (entry.isFile) total += entry.length().coerceAtLeast(0L)
        }
        return total
    }

    private fun deleteDirectoryContents(dir: File): Long {
        if (!dir.exists() || !dir.isDirectory) return 0L
        var freed = 0L
        dir.listFiles()?.forEach { child ->
            freed += deleteRecursively(child)
        }
        return freed
    }

    private fun deleteRecursively(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) {
            val len = file.length().coerceAtLeast(0L)
            return if (runCatching { file.delete() }.getOrDefault(false)) len else 0L
        }
        var freed = 0L
        file.listFiles()?.forEach { child ->
            freed += deleteRecursively(child)
        }
        runCatching { file.delete() }
        return freed
    }

    private fun isDirUsable(dir: File): Boolean {
        return runCatching {
            val state = Environment.getExternalStorageState(dir)
            state == Environment.MEDIA_MOUNTED
        }.getOrDefault(dir.exists() && dir.canWrite())
    }

    private fun queryFreeBytes(dir: File): Long {
        return runCatching {
            val target = if (dir.exists()) dir else dir.parentFile ?: return@runCatching 0L
            StatFs(target.absolutePath).availableBytes.coerceAtLeast(0L)
        }.getOrDefault(0L)
    }
}
