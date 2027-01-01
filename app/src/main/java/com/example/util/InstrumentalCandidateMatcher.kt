package com.example.util

import com.example.model.TrackItem

/**
 * Auto-detects likely instrumental / off-vocal companion tracks from the user's library.
 * Suggestions are strictly read-only recommendations — tracks are never auto-linked.
 */
object InstrumentalCandidateMatcher {

    data class Candidate(
        val track: TrackItem,
        val score: Int,
        val reason: MatchReason,
        val isCandidateInstrumental: Boolean = true,
    )

    enum class MatchReason {
        SAME_FOLDER_TAGGED,
        SAME_TITLE_TAGGED,
        SAME_FOLDER_SIMILAR,
        SAME_ALBUM_OR_ARTIST_TAGGED,
    }

    private val INSTRUMENTAL_KEYWORDS = listOf(
        "off vocal",
        "off-vocal",
        "offvocal",
        "instrumental",
        "karaoke",
        "no vocal",
        "no-vocal",
        "vocal off",
        "minus one",
        "tv inst",
        "backing track",
        "伴奏",
        "純音樂",
        "纯音乐",
        "純音",
        "纯音",
        "消音",
        "無人聲",
        "无人声",
        "カラオケ",
        "インスト",
        "オケ",
        "inst",
    )

    private val BRACKETED_SUFFIX_REGEX = Regex("""[\(\[【（〔「『]\s*([^)\]】）〕」』]+?)\s*[\)\]】）〕」』]""")
    private val TRAILING_DELIMITED_REGEX = Regex("""\s*[-–—_~|/]+\s*([^-–—_~|/]+)$""")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")
    private val PUNCT_CLEAN_REGEX = Regex("""[^\p{L}\p{N}\s]""")

    fun hasInstrumentalMarker(rawText: String): Boolean {
        val lower = rawText.lowercase()
        for (keyword in INSTRUMENTAL_KEYWORDS) {
            if (keyword == "inst") {
                val wordRegex = Regex("""(^|[^a-z])inst(\.|[^a-z]|$)""")
                if (wordRegex.containsMatchIn(lower)) return true
            } else if (lower.contains(keyword)) {
                return true
            }
        }
        return false
    }

    /**
     * Strips instrumental tags/brackets to recover the normalized base song title for matching.
     */
    fun extractBaseTitle(rawTitle: String): String {
        var working = rawTitle
            .replace(Regex("""\.(flac|wav|mp3|m4a|aac|ogg|opus|alac|ape|wv|dsf|dff)$""", RegexOption.IGNORE_CASE), "")
            .trim()

        working = BRACKETED_SUFFIX_REGEX.replace(working) { match ->
            val inner = match.groupValues[1]
            if (hasInstrumentalMarker(inner)) " " else match.value
        }

        val trailing = TRAILING_DELIMITED_REGEX.find(working)
        if (trailing != null && hasInstrumentalMarker(trailing.groupValues[1])) {
            working = working.substring(0, trailing.range.first)
        }

        // Also handle plain trailing word like "Song Name Off Vocal" or "Song Name 伴奏"
        val lower = working.lowercase()
        for (keyword in INSTRUMENTAL_KEYWORDS) {
            if (keyword == "inst") {
                val m = Regex("""\s+inst\.?$""", RegexOption.IGNORE_CASE).find(working)
                if (m != null) {
                    working = working.substring(0, m.range.first)
                    break
                }
            } else if (lower.endsWith(" $keyword")) {
                working = working.substring(0, working.length - keyword.length - 1)
                break
            } else if (lower.endsWith(keyword) && keyword.any { it.code > 127 }) {
                working = working.substring(0, working.length - keyword.length)
                break
            }
        }

        return normalizeKey(working)
    }

    fun normalizeKey(raw: String): String {
        return raw.lowercase()
            .replace(PUNCT_CLEAN_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }

    private fun parentFolderOf(track: TrackItem): String? {
        val path = track.filePath.takeIf { it.isNotBlank() } ?: return null
        val slash = path.lastIndexOf('/')
        return if (slash > 0) path.substring(0, slash).lowercase() else null
    }

    fun findCandidates(
        currentTrack: TrackItem,
        libraryTracks: List<TrackItem>,
        maxResults: Int = 6,
    ): List<Candidate> {
        val baseCurrent = extractBaseTitle(currentTrack.title)
        if (baseCurrent.isBlank()) return emptyList()
        val currentFileName = currentTrack.filePath.substringAfterLast('/')
        val currentIsInstrumental = hasInstrumentalMarker(currentTrack.title) || hasInstrumentalMarker(currentFileName)
        val currentFolder = parentFolderOf(currentTrack)
        val currentAlbum = normalizeKey(currentTrack.album)
        val currentArtist = normalizeKey(currentTrack.artist)

        val candidates = mutableListOf<Candidate>()
        for (candidate in libraryTracks) {
            if (candidate.id == currentTrack.id) continue
            val candidateUri = candidate.audioUri?.takeIf { it.isNotBlank() } ?: continue
            if (candidateUri == currentTrack.audioUri) continue

            val fileName = candidate.filePath.substringAfterLast('/')
            val candidateIsInstrumental = hasInstrumentalMarker(candidate.title) || hasInstrumentalMarker(fileName)
            val isComplementaryPair = candidateIsInstrumental != currentIsInstrumental
            val baseCandidateTitle = extractBaseTitle(candidate.title)
            val baseCandidateFile = if (fileName.isNotBlank()) extractBaseTitle(fileName) else ""

            val titleExactMatch = baseCandidateTitle == baseCurrent ||
                (baseCandidateFile.isNotBlank() && baseCandidateFile == baseCurrent)
            val titlePartialMatch = !titleExactMatch && (
                (baseCandidateTitle.length >= 2 && (baseCandidateTitle.contains(baseCurrent) || baseCurrent.contains(baseCandidateTitle))) ||
                    (baseCandidateFile.length >= 2 && (baseCandidateFile.contains(baseCurrent) || baseCurrent.contains(baseCandidateFile)))
                )

            if (!titleExactMatch && !(isComplementaryPair && titlePartialMatch)) continue

            val sameFolder = currentFolder != null && currentFolder == parentFolderOf(candidate)
            val sameAlbum = currentAlbum.isNotBlank() && currentAlbum == normalizeKey(candidate.album)
            val sameArtist = currentArtist.isNotBlank() && currentArtist == normalizeKey(candidate.artist)

            var score = 0
            if (isComplementaryPair) score += 60
            if (titleExactMatch) score += 40 else score += 15
            if (sameFolder) score += 25
            if (sameAlbum) score += 15
            if (sameArtist) score += 10
            if (currentTrack.durationMs > 0L && candidate.durationMs > 0L) {
                val diffMs = kotlin.math.abs(currentTrack.durationMs - candidate.durationMs)
                if (diffMs <= 15_000L) score += 10
            }

            val reason = when {
                sameFolder && isComplementaryPair -> MatchReason.SAME_FOLDER_TAGGED
                isComplementaryPair && titleExactMatch -> MatchReason.SAME_TITLE_TAGGED
                sameFolder && titleExactMatch -> MatchReason.SAME_FOLDER_SIMILAR
                isComplementaryPair && (sameAlbum || sameArtist) -> MatchReason.SAME_ALBUM_OR_ARTIST_TAGGED
                else -> continue
            }

            candidates.add(
                Candidate(
                    track = candidate,
                    score = score,
                    reason = reason,
                    isCandidateInstrumental = candidateIsInstrumental,
                )
            )
        }

        return candidates
            .sortedWith(compareByDescending<Candidate> { it.score }.thenBy { it.track.title.lowercase() })
            .take(maxResults)
    }
}
