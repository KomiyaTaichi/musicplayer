package com.example.parser

import com.example.model.LyricLine
import com.example.model.LyricSegment
import com.example.model.RubyPosition
import com.example.model.TtmlDocument
import com.example.model.TtmlMetadata
import com.example.model.TtmlParseResult
import com.example.model.applyArtistAlternatingAlignment
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.InputStream
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.abs

/**
 * Full-featured TTML / TTML2 / Apple Music / AMLL lyrics parser supporting:
 * - Standard `<tt><body><div><p>` timeline extraction (`begin`, `end`, `dur`)
 * - Word-by-word timed `<span>` segments
 * - Apple Music / AMLL `<head><metadata><iTunesMetadata>`:
 *   - `<translations>/<translation>/<text for="L4">` mapped to `<p itunes:key="L4">`
 *   - `<transliterations>/<transliteration>/<text for="L4">` timed ruby spans aligned to body spans
 *   - Background vocal translations/transliterations (`ttm:role="x-bg"`)
 * - W3C TTML2 Ruby annotations:
 *   - `<span tts:ruby="container"><span tts:ruby="base">...</span><span tts:ruby="text">...</span></span>`
 *   - Paired `tts:ruby="baseContainer"` and `tts:ruby="textContainer"`
 *   - Sibling `<span tts:ruby="base">` + `<span tts:ruby="text">`
 *   - Inline `<span ruby="...">...</span>` and HTML-style `<ruby><rb/><rt/></ruby>`
 * - Inline `ttm:role="x-translation"`, `x-roman`, `x-bg`, `itunes:songPart`, `ttm:agent`
 */
object TtmlParser {

    private data class RubyToken(
        val text: String,
        val startMs: Long,
        val endMs: Long,
    )

    private data class ITunesMetadataBundle(
        val translationsByKey: Map<String, String> = emptyMap(),
        val bgTranslationsByKey: Map<String, String> = emptyMap(),
        val transliterationTokensByKey: Map<String, List<RubyToken>> = emptyMap(),
        val bgTransliterationTokensByKey: Map<String, List<RubyToken>> = emptyMap(),
        val plainTransliterationByKey: Map<String, String> = emptyMap(),
        val romanizationSegmentsByKey: Map<String, List<LyricSegment>> = emptyMap(),
    )

    private data class ExtractedMetadataBundle(
        val metadata: TtmlMetadata,
        val itunesBundle: ITunesMetadataBundle,
        val groupAgentIds: Set<String>,
        val otherAgentIds: Set<String>,
    )

    fun parse(inputStream: InputStream): TtmlParseResult = runCatching {
        val text = inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        parse(text)
    }.getOrElse { error ->
        TtmlParseResult.Error(message = "無法讀取 TTML 檔案：${error.localizedMessage ?: "未知錯誤"}", cause = error)
    }

    fun parse(rawXml: String): TtmlParseResult {
        val cleaned = rawXml.removePrefix("\uFEFF").trim()
        if (cleaned.isEmpty()) {
            return TtmlParseResult.Error("TTML 內容為空白")
        }

        return try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                isExpandEntityReferences = false
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
                runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            }
            val builder = factory.newDocumentBuilder().apply {
                setEntityResolver { _, _ -> InputSource(StringReader("")) }
            }
            val doc = builder.parse(InputSource(StringReader(cleaned)))
            val root = doc.documentElement
                ?: return TtmlParseResult.Error("找不到 TTML 根節點 <tt>")

            val tickRate = attrAny(root, "tickRate")?.toDoubleOrNull() ?: 1.0
            val frameRate = attrAny(root, "frameRate")?.toDoubleOrNull() ?: 30.0
            val language = attrAny(root, "lang")
            val (metadata, itunesBundle, groupAgentIds, otherAgentIds) = extractMetadata(root, language, tickRate, frameRate)

            val primaryAgentId = metadata.agents.keys.firstOrNull { it !in groupAgentIds && it !in otherAgentIds }
                ?: metadata.agents.keys.firstOrNull { it !in groupAgentIds }
                ?: metadata.agents.keys.firstOrNull()

            val body = firstChildElementByLocalName(root, "body")
                ?: return TtmlParseResult.Error("TTML 缺少 <body> 標籤")

            val bodyDur = TtmlTimeParser.parseToMillis(attrAny(body, "dur"), tickRate, frameRate)
            val rootTimingIsWord = isWordTimingAttribute(root) || isWordTimingAttribute(body)
            val parsedLines = mutableListOf<LyricLine>()

            collectParagraphs(
                container = body,
                inheritedBeginMs = 0L,
                inheritedEndMs = bodyDur,
                inheritedSongPart = null,
                inheritedWordTiming = rootTimingIsWord,
                tickRate = tickRate,
                frameRate = frameRate,
                primaryAgentId = primaryAgentId,
                groupAgentIds = groupAgentIds,
                otherAgentIds = otherAgentIds,
                agents = metadata.agents,
                itunesBundle = itunesBundle,
                outLines = parsedLines,
            )

            val timelineNormalized = normalizeTimelines(parsedLines, metadata.durationMs ?: bodyDur)
            val withCreditsMarked = markLeadingCreditLines(
                lines = timelineNormalized,
                otherAgentIds = otherAgentIds,
            )
            val normalized = applyArtistAlternatingAlignment(
                lines = withCreditsMarked,
                primaryAgentId = primaryAgentId,
            )
            val finalMetadata = metadata.copy(
                durationMs = metadata.durationMs ?: normalized.maxOfOrNull { it.endMs } ?: bodyDur,
                primaryAgentId = primaryAgentId,
            )

            TtmlParseResult.Success(
                TtmlDocument(
                    metadata = finalMetadata,
                    lines = normalized,
                    rawXml = cleaned,
                )
            )
        } catch (e: Exception) {
            TtmlParseResult.Error(
                message = "TTML 解析失敗：${e.localizedMessage ?: e.javaClass.simpleName}",
                cause = e,
            )
        }
    }

    private fun extractMetadata(
        root: Element,
        rootLang: String?,
        tickRate: Double,
        frameRate: Double,
    ): ExtractedMetadataBundle {
        val head = firstChildElementByLocalName(root, "head")
        val metadataElem = head?.let { firstChildElementByLocalName(it, "metadata") }
        val rawAgents = linkedMapOf<String, String>()
        val explicitAgentNames = linkedMapOf<String, String?>()
        val groupActorRefs = linkedMapOf<String, List<String>>()
        val groupAgentIds = linkedSetOf<String>()
        val otherAgentIds = linkedSetOf<String>()
        var title: String? = null
        var artist: String? = null
        var copyright: String? = null
        var itunesBundle = ITunesMetadataBundle()

        val body = firstChildElementByLocalName(root, "body")
        val bodyHasInlineRuby = hasInlineRubyElements(body)

        if (metadataElem != null) {
            val children = metadataElem.childNodes
            for (i in 0 until children.length) {
                val child = children.item(i) as? Element ?: continue
                when (localName(child)) {
                    "title" -> title = child.textContent?.trim()?.takeIf { it.isNotEmpty() }
                    "copyright" -> copyright = child.textContent?.trim()?.takeIf { it.isNotEmpty() }
                    "agent" -> {
                        val id = attrAny(child, "id") ?: continue
                        val type = attrAny(child, "type")?.trim().orEmpty()
                        val isGroup = type.equals("group", ignoreCase = true) || id.equals("v1000", ignoreCase = true)
                        val actorIds = collectChildElementsByLocalName(child, "actor")
                            .mapNotNull { actorEl -> attrAny(actorEl, "agent")?.trim()?.takeIf { it.isNotEmpty() } }
                            .flatMap { splitAgentTokens(it) }
                            .distinct()
                        if (actorIds.isNotEmpty()) {
                            groupActorRefs[id] = actorIds
                        }
                        val explicitName = extractAgentDisplayName(child = child, isGroup = isGroup)
                        val name = explicitName ?: id
                        explicitAgentNames[id] = explicitName
                        rawAgents[id] = name
                        if (isGroupOrChorusAgentDefinition(id = id, type = type, name = name) || actorIds.size > 1) {
                            groupAgentIds.add(id)
                        }
                        if (type.equals("other", ignoreCase = true) && id !in groupAgentIds) {
                            otherAgentIds.add(id)
                        }
                        if (artist == null && type.equals("person", ignoreCase = true) && id !in groupAgentIds) {
                            artist = name
                        }
                    }
                    "itunesmetadata" -> {
                        itunesBundle = parseITunesMetadata(child, tickRate, frameRate, bodyHasInlineRuby)
                        val songWriters = firstChildElementByLocalName(child, "songwriters")
                        if (artist == null && songWriters != null) {
                            artist = firstChildElementByLocalName(songWriters, "songwriter")?.textContent?.trim()
                        }
                    }
                }
            }
        }

        // Expand <ttm:actor> members for group agents that don't declare explicit non-generic names
        val agents = linkedMapOf<String, String>()
        rawAgents.forEach { (id, rawName) ->
            val actors = groupActorRefs[id].orEmpty()
            val explicitName = explicitAgentNames[id]
            val hasExplicitName = !explicitName.isNullOrBlank() && !GENERIC_AGENT_ID_REGEX.matches(explicitName)
            if (actors.isNotEmpty() && !hasExplicitName) {
                val expandedNames = actors.mapNotNull { actorId ->
                    val resolved = rawAgents[actorId]?.trim()?.takeIf { it.isNotEmpty() }
                        ?: rawAgents.entries.firstOrNull { it.key.equals(actorId, ignoreCase = true) }?.value?.trim()
                    resolved?.takeIf { it.isNotEmpty() && !GENERIC_AGENT_ID_REGEX.matches(it) }
                }.distinct()
                agents[id] = if (expandedNames.isNotEmpty()) expandedNames.joinToString("/") else rawName
            } else {
                agents[id] = rawName
            }
        }

        val dur = body?.let { TtmlTimeParser.parseToMillis(attrAny(it, "dur"), tickRate, frameRate) }

        return ExtractedMetadataBundle(
            metadata = TtmlMetadata(
                title = title,
                artist = artist,
                language = rootLang,
                copyright = copyright,
                durationMs = dur,
                agents = agents,
            ),
            itunesBundle = itunesBundle,
            groupAgentIds = groupAgentIds,
            otherAgentIds = otherAgentIds,
        )
    }

    private fun collectChildElementsByLocalName(parent: Element, targetLocalName: String): List<Element> {
        val result = mutableListOf<Element>()
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val el = children.item(i) as? Element ?: continue
            if (localName(el) == targetLocalName) {
                result.add(el)
            }
        }
        return result
    }

    private fun extractAgentDisplayName(child: Element, isGroup: Boolean): String? {
        val nameElements = collectChildElementsByLocalName(child, "name")
        if (nameElements.isNotEmpty()) {
            val fullNames = nameElements
                .filter { attrAny(it, "type")?.equals("full", ignoreCase = true) == true }
                .mapNotNull { it.textContent?.trim()?.takeIf { t -> t.isNotEmpty() } }
                .distinct()
            val untypedNames = nameElements
                .filter { attrAny(it, "type").isNullOrBlank() || attrAny(it, "type")?.equals("other", ignoreCase = true) == true }
                .mapNotNull { it.textContent?.trim()?.takeIf { t -> t.isNotEmpty() } }
                .distinct()
            val allNames = nameElements
                .mapNotNull { it.textContent?.trim()?.takeIf { t -> t.isNotEmpty() } }
                .distinct()
            val chosen = when {
                fullNames.isNotEmpty() -> fullNames
                untypedNames.isNotEmpty() -> untypedNames
                else -> allNames
            }
            if (chosen.isNotEmpty()) {
                return if (isGroup) chosen.joinToString("/") else chosen.first()
            }
        }
        return child.textContent?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun splitAgentTokens(raw: String): List<String> =
        raw.split(AGENT_TOKEN_SPLIT_REGEX).map { it.trim() }.filter { it.isNotEmpty() }

    private fun collectParagraphAgentIds(p: Element): String? {
        val tokens = linkedSetOf<String>()
        attrAny(p, "agent")?.let { tokens.addAll(splitAgentTokens(it)) }
        fun visit(el: Element) {
            val children = el.childNodes
            for (i in 0 until children.length) {
                val child = children.item(i) as? Element ?: continue
                val role = attrAny(child, "role")?.lowercase()
                if (role == "x-translation" || role == "x-roman") continue
                attrAny(child, "agent")?.let { tokens.addAll(splitAgentTokens(it)) }
                visit(child)
            }
        }
        visit(p)
        return tokens.takeIf { it.isNotEmpty() }?.joinToString(" ")
    }

    private fun isGroupOrChorusAgentDefinition(id: String, type: String, name: String): Boolean {
        if (type.equals("group", ignoreCase = true)) return true
        if (id.equals("v1000", ignoreCase = true)) return true
        val normalizedName = name.trim()
        if (normalizedName.isEmpty()) return false
        return CHORUS_AGENT_NAME_REGEX.containsMatchIn(normalizedName)
    }

    private fun isChorusAgentRef(agentId: String?, groupAgentIds: Set<String>): Boolean {
        val raw = agentId?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        if (raw in groupAgentIds) return true
        if (raw.equals("v1000", ignoreCase = true)) return true
        val tokens = splitAgentTokens(raw)
        if (tokens.size > 1) return true
        return tokens.any { token ->
            token in groupAgentIds ||
                groupAgentIds.any { it.equals(token, ignoreCase = true) } ||
                token.equals("v1000", ignoreCase = true)
        }
    }

    internal fun resolveAgentLabel(agentId: String?, agents: Map<String, String>): String? {
        val raw = agentId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val tokens = splitAgentTokens(raw)
        if (tokens.isEmpty()) return null
        val names = tokens.flatMap { token ->
            val resolved = agents[token]?.trim()?.takeIf { it.isNotEmpty() }
                ?: agents.entries.firstOrNull { it.key.equals(token, ignoreCase = true) }?.value?.trim()
                ?: return@flatMap emptyList()
            if (GENERIC_AGENT_ID_REGEX.matches(resolved)) return@flatMap emptyList()
            resolved.split("/").map { it.trim() }.filter { it.isNotEmpty() && !GENERIC_AGENT_ID_REGEX.matches(it) }
        }.distinct()
        return names.takeIf { it.isNotEmpty() }?.joinToString("/")
    }

    private val AGENT_TOKEN_SPLIT_REGEX = Regex("""[\s,;/+&]+""")
    private val GENERIC_AGENT_ID_REGEX = Regex("""(?i)^v\d+$""")
    private val LINE_BREAK_REGEX = Regex("[\\r\\n\\t]+")
    private val MULTI_SPACE_REGEX = Regex(" {2,}")

    private val CHORUS_AGENT_NAME_REGEX = Regex(
        """(?i)(\b(chorus|unison|ensemble|all|both|together|group)\b|合唱|全員|全員合唱|齐唱|合聲)""",
    )

    /**
     * Parses Apple Music / AMLL `<iTunesMetadata>` block:
     * - `<translations>/<translation>/<text for="L4">`
     * - `<transliterations>/<transliteration>/<text for="L4"><span begin="..." end="...">...</span></text>`
     */
    private fun parseITunesMetadata(
        itunesElem: Element,
        tickRate: Double,
        frameRate: Double,
        bodyHasInlineRuby: Boolean = false,
    ): ITunesMetadataBundle {
        val translationsByKey = linkedMapOf<String, String>()
        val bgTranslationsByKey = linkedMapOf<String, String>()
        val transliterationTokensByKey = linkedMapOf<String, List<RubyToken>>()
        val bgTransliterationTokensByKey = linkedMapOf<String, List<RubyToken>>()
        val plainTransliterationByKey = linkedMapOf<String, String>()
        val romanizationSegmentsByKey = linkedMapOf<String, List<LyricSegment>>()

        // 1. Parse <translations> (prefer Traditional Chinese -> Simplified Chinese -> any zh -> first available)
        val translationsNode = firstChildElementByLocalName(itunesElem, "translations")
        if (translationsNode != null) {
            val transElements = childElementsByLocalName(translationsNode, "translation")
            val chosen = transElements.sortedBy { el ->
                val lang = attrAny(el, "lang")?.lowercase().orEmpty()
                when {
                    lang.startsWith("zh-hant") || lang.startsWith("zh-tw") || lang.startsWith("zh-hk") -> 0
                    lang.startsWith("zh-hans") || lang.startsWith("zh-cn") -> 1
                    lang.startsWith("zh") -> 2
                    else -> 3
                }
            }
            for (transEl in chosen) {
                for (textEl in childElementsByLocalName(transEl, "text")) {
                    val key = attrAny(textEl, "for")?.trim().orEmpty()
                    if (key.isEmpty()) continue
                    val (mainText, bgText) = extractTranslationText(textEl)
                    if (mainText.isNotEmpty() && !translationsByKey.containsKey(key)) {
                        translationsByKey[key] = mainText
                    }
                    if (bgText.isNotEmpty() && !bgTranslationsByKey.containsKey(key)) {
                        val cleanedBgTrans = stripOuterParenthesesText(bgText)
                        if (cleanedBgTrans.isNotEmpty()) {
                            bgTranslationsByKey[key] = cleanedBgTrans
                        }
                    }
                }
            }
        }

        // 2. Parse <transliterations> (Ruby / Furigana / Romaji timed spans keyed by for="Lx")
        val translitsNode = firstChildElementByLocalName(itunesElem, "transliterations")
        if (translitsNode != null) {
            val translitElements = childElementsByLocalName(translitsNode, "transliteration")
            // Prefer first transliteration block, falling back to subsequent blocks per missing key
            for (translitEl in translitElements) {
                val translitLang = attrAny(translitEl, "lang")?.trim()?.lowercase().orEmpty()
                val textEls = childElementsByLocalName(translitEl, "text")
                val parsedEntries = textEls.mapNotNull { textEl ->
                    val key = attrAny(textEl, "for")?.trim().orEmpty()
                    if (key.isEmpty()) return@mapNotNull null
                    val mainTokens = mutableListOf<RubyToken>()
                    val bgTokens = mutableListOf<RubyToken>()
                    collectTransliterationTokens(
                        parent = textEl,
                        tickRate = tickRate,
                        frameRate = frameRate,
                        outMain = mainTokens,
                        outBg = bgTokens,
                    )
                    Triple(key, textEl, mainTokens to bgTokens)
                }

                // Route pure Latin romaji blocks (e.g. Apple Music ja-Latn, or *-Latn alongside inline tts:ruby)
                // to the romanization subtitle line instead of attaching romaji onto non-ruby kana as ruby.
                val allBlockTokens = parsedEntries.flatMap { it.third.first + it.third.second }
                val isJapaneseRomaji = translitLang == "ja-latn" || translitLang.startsWith("ja-latn-")
                val treatAsPlainRomanization = allBlockTokens.isNotEmpty() &&
                    isLatinScriptOnly(allBlockTokens) &&
                    (isJapaneseRomaji || (bodyHasInlineRuby && translitLang.contains("latn")))

                for ((key, textEl, tokenPair) in parsedEntries) {
                    val (mainTokens, bgTokens) = tokenPair
                    if (treatAsPlainRomanization) {
                        if (!plainTransliterationByKey.containsKey(key)) {
                            val plain = extractTranslationText(textEl).first
                                .replace(MULTI_SPACE_REGEX, " ")
                                .trim()
                            if (plain.isNotEmpty()) {
                                plainTransliterationByKey[key] = plain
                            }
                        }
                        if (mainTokens.isNotEmpty() && !romanizationSegmentsByKey.containsKey(key)) {
                            val romaMainSegs = mutableListOf<LyricSegment>()
                            val romaBgSegs = mutableListOf<LyricSegment>()
                            parseInlineChildren(
                                parent = textEl,
                                parentBeginMs = 0L,
                                parentEndMs = 0L,
                                tickRate = tickRate,
                                frameRate = frameRate,
                                outMain = romaMainSegs,
                                outBg = romaBgSegs,
                                onTranslation = {},
                                onRomanization = {},
                            )
                            val cleanedRomaSegs = trimEdgeWhitespace(romaMainSegs)
                            if (cleanedRomaSegs.isNotEmpty()) {
                                romanizationSegmentsByKey[key] = cleanedRomaSegs
                            }
                        }
                    } else {
                        if (mainTokens.isNotEmpty() && !transliterationTokensByKey.containsKey(key)) {
                            transliterationTokensByKey[key] = mainTokens
                        } else if (mainTokens.isEmpty() && bgTokens.isEmpty() && !plainTransliterationByKey.containsKey(key)) {
                            val plain = extractTranslationText(textEl).first
                            if (plain.isNotEmpty()) {
                                plainTransliterationByKey[key] = plain
                            }
                        }

                        if (bgTokens.isNotEmpty() && !bgTransliterationTokensByKey.containsKey(key)) {
                            bgTransliterationTokensByKey[key] = bgTokens
                        }
                    }
                }
            }
        }

        return ITunesMetadataBundle(
            translationsByKey = translationsByKey,
            bgTranslationsByKey = bgTranslationsByKey,
            transliterationTokensByKey = transliterationTokensByKey,
            bgTransliterationTokensByKey = bgTransliterationTokensByKey,
            plainTransliterationByKey = plainTransliterationByKey,
            romanizationSegmentsByKey = romanizationSegmentsByKey,
        )
    }

    private fun extractTranslationText(textEl: Element): Pair<String, String> {
        val mainBuf = StringBuilder()
        val bgBuf = StringBuilder()
        val children = textEl.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            when (node.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> mainBuf.append(node.nodeValue.orEmpty())
                Node.ELEMENT_NODE -> {
                    val el = node as Element
                    val role = attrAny(el, "role")?.lowercase()
                    if (role == "x-bg") {
                        bgBuf.append(extractPlainText(el))
                    } else {
                        mainBuf.append(extractPlainText(el))
                    }
                }
            }
        }
        return mainBuf.toString().replace(LINE_BREAK_REGEX, "").trim() to
            bgBuf.toString().replace(LINE_BREAK_REGEX, "").trim()
    }

    private fun collectTransliterationTokens(
        parent: Element,
        tickRate: Double,
        frameRate: Double,
        outMain: MutableList<RubyToken>,
        outBg: MutableList<RubyToken>,
        inBg: Boolean = false,
    ) {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val el = children.item(i) as? Element ?: continue
            if (localName(el) != "span") continue
            val role = attrAny(el, "role")?.lowercase()
            val isBg = inBg || role == "x-bg"
            val entersBgGroup = !inBg && role == "x-bg"
            if (hasElementChildren(el)) {
                if (entersBgGroup) {
                    val groupBg = mutableListOf<RubyToken>()
                    collectTransliterationTokens(el, tickRate, frameRate, outMain, groupBg, inBg = true)
                    outBg.addAll(stripOuterParenthesesFromRubyTokens(groupBg))
                } else {
                    collectTransliterationTokens(el, tickRate, frameRate, outMain, outBg, isBg)
                }
            } else {
                val startMs = TtmlTimeParser.parseToMillis(attrAny(el, "begin"), tickRate, frameRate)
                val durMs = TtmlTimeParser.parseToMillis(attrAny(el, "dur"), tickRate, frameRate)
                val endMs = TtmlTimeParser.parseToMillis(attrAny(el, "end"), tickRate, frameRate)
                    ?: if (startMs != null && durMs != null) startMs + durMs else null
                val text = extractPlainText(el)
                if (startMs != null && endMs != null && text.isNotEmpty()) {
                    val token = RubyToken(text = text, startMs = startMs, endMs = endMs.coerceAtLeast(startMs + 1L))
                    if (isBg) {
                        outBg.add(if (entersBgGroup) stripOuterParenthesesFromRubyTokens(listOf(token)).firstOrNull() ?: continue else token)
                    } else {
                        outMain.add(token)
                    }
                }
            }
        }
    }

    private fun isLatinScriptOnly(tokens: List<RubyToken>): Boolean {
        var hasLetter = false
        for (token in tokens) {
            for (ch in token.text) {
                if (!ch.isLetter()) continue
                hasLetter = true
                val isLatin = ch in 'A'..'Z' || ch in 'a'..'z' ||
                    ch in '\u00C0'..'\u024F' || ch in '\u1E00'..'\u1EFF'
                if (!isLatin) return false
            }
        }
        return hasLetter
    }

    private fun hasInlineRubyElements(element: Element?): Boolean {
        if (element == null) return false
        val stack = ArrayDeque<Element>()
        stack.addLast(element)
        while (stack.isNotEmpty()) {
            val cur = stack.removeLast()
            if (localName(cur) == "ruby") return true
            val rubyAttr = attrAny(cur, "ruby")?.trim()?.lowercase()
            if (!rubyAttr.isNullOrEmpty() && rubyAttr != "none") return true
            val children = cur.childNodes
            for (i in 0 until children.length) {
                val child = children.item(i) as? Element ?: continue
                stack.addLast(child)
            }
        }
        return false
    }

    private fun collectParagraphs(
        container: Element,
        inheritedBeginMs: Long,
        inheritedEndMs: Long?,
        inheritedSongPart: String?,
        inheritedWordTiming: Boolean,
        tickRate: Double,
        frameRate: Double,
        primaryAgentId: String?,
        groupAgentIds: Set<String>,
        otherAgentIds: Set<String>,
        agents: Map<String, String>,
        itunesBundle: ITunesMetadataBundle,
        outLines: MutableList<LyricLine>,
    ) {
        val children = container.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i) as? Element ?: continue
            when (localName(child)) {
                "div" -> {
                    val divBegin = TtmlTimeParser.parseToMillis(attrAny(child, "begin"), tickRate, frameRate)
                        ?: inheritedBeginMs
                    val divDur = TtmlTimeParser.parseToMillis(attrAny(child, "dur"), tickRate, frameRate)
                    val divEnd = TtmlTimeParser.parseToMillis(attrAny(child, "end"), tickRate, frameRate)
                        ?: divDur?.let { divBegin + it }
                        ?: inheritedEndMs
                    val songPart = attrAny(child, "songPart") ?: inheritedSongPart
                    val divWordTiming = inheritedWordTiming || isWordTimingAttribute(child)
                    collectParagraphs(
                        container = child,
                        inheritedBeginMs = divBegin,
                        inheritedEndMs = divEnd,
                        inheritedSongPart = songPart,
                        inheritedWordTiming = divWordTiming,
                        tickRate = tickRate,
                        frameRate = frameRate,
                        primaryAgentId = primaryAgentId,
                        groupAgentIds = groupAgentIds,
                        otherAgentIds = otherAgentIds,
                        agents = agents,
                        itunesBundle = itunesBundle,
                        outLines = outLines,
                    )
                }
                "p" -> {
                    val line = parseParagraph(
                        p = child,
                        index = outLines.size,
                        inheritedBeginMs = inheritedBeginMs,
                        inheritedEndMs = inheritedEndMs,
                        inheritedSongPart = inheritedSongPart,
                        inheritedWordTiming = inheritedWordTiming || isWordTimingAttribute(child),
                        tickRate = tickRate,
                        frameRate = frameRate,
                        primaryAgentId = primaryAgentId,
                        groupAgentIds = groupAgentIds,
                        otherAgentIds = otherAgentIds,
                        agents = agents,
                        itunesBundle = itunesBundle,
                    )
                    if (line != null && (line.segments.isNotEmpty() || line.backgroundSegments.isNotEmpty() || line.plainText.isNotBlank())) {
                        outLines.add(line)
                    } else if (outLines.isNotEmpty()) {
                        // Empty <p begin="..."> acts as an explicit blank-line end marker for the preceding line
                        val blankBegin = TtmlTimeParser.parseToMillis(attrAny(child, "begin"), tickRate, frameRate)
                        if (blankBegin != null) {
                            val prev = outLines.last()
                            val cappedEnd = blankBegin.coerceAtLeast(prev.startMs + 100L)
                            if (cappedEnd < prev.endMs) {
                                val cappedSegs = prev.segments.mapIndexed { sIdx, seg ->
                                    val newStart = seg.startMs.coerceAtMost(cappedEnd - 1L).coerceAtLeast(prev.startMs)
                                    val newEnd = if (sIdx == prev.segments.lastIndex && seg.endMs > cappedEnd) {
                                        cappedEnd
                                    } else {
                                        seg.endMs.coerceAtMost(cappedEnd).coerceAtLeast(newStart + 1L)
                                    }
                                    seg.copy(startMs = newStart, endMs = newEnd)
                                }
                                outLines[outLines.lastIndex] = prev.copy(endMs = cappedEnd, segments = cappedSegs)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun parseParagraph(
        p: Element,
        index: Int,
        inheritedBeginMs: Long,
        inheritedEndMs: Long?,
        inheritedSongPart: String?,
        inheritedWordTiming: Boolean,
        tickRate: Double,
        frameRate: Double,
        primaryAgentId: String?,
        groupAgentIds: Set<String>,
        otherAgentIds: Set<String>,
        agents: Map<String, String>,
        itunesBundle: ITunesMetadataBundle,
    ): LyricLine? {
        val beginMs = TtmlTimeParser.parseToMillis(attrAny(p, "begin"), tickRate, frameRate) ?: inheritedBeginMs
        val durMs = TtmlTimeParser.parseToMillis(attrAny(p, "dur"), tickRate, frameRate)
        val explicitEndMs = TtmlTimeParser.parseToMillis(attrAny(p, "end"), tickRate, frameRate)
        val endMs = explicitEndMs ?: durMs?.let { beginMs + it } ?: inheritedEndMs ?: (beginMs + 4000L)

        val itunesKey = attrAny(p, "key")?.trim()
        val agentId = collectParagraphAgentIds(p)
        val agentLabel = resolveAgentLabel(agentId, agents)
        val songPart = attrAny(p, "songPart") ?: inheritedSongPart
        val isCentered = isChorusAgentRef(agentId, groupAgentIds)
        val isRightAligned = !isCentered && primaryAgentId != null && agentId != null && agentId != primaryAgentId
        val role = attrAny(p, "role")?.lowercase()
        val isBackgroundLine = role == "x-bg"

        val mainSegments = mutableListOf<LyricSegment>()
        val bgSegments = mutableListOf<LyricSegment>()
        var translation: String? = null
        var romanization: String? = null

        parseInlineChildren(
            parent = p,
            parentBeginMs = beginMs,
            parentEndMs = endMs,
            tickRate = tickRate,
            frameRate = frameRate,
            outMain = mainSegments,
            outBg = bgSegments,
            onTranslation = { text -> if (translation == null) translation = text },
            onRomanization = { text -> if (romanization == null) romanization = text },
        )

        val cleanedMain = trimEdgeWhitespace(mainSegments)
        val cleanedBg = stripOuterHarmonyParentheses(trimEdgeWhitespace(bgSegments))
        if (cleanedMain.isEmpty() && cleanedBg.isEmpty()) return null

        // Fill word timings before attaching iTunesMetadata transliteration tokens
        val timedMain = fillMissingWordTimings(cleanedMain, beginMs, endMs)
        val timedBg = fillMissingWordTimings(cleanedBg, beginMs, endMs)

        // Merge iTunesMetadata translations & timed transliteration ruby tokens by itunes:key (e.g. "L4")
        val finalTranslation = translation?.trim()?.takeIf { it.isNotEmpty() }
            ?: itunesKey?.let { itunesBundle.translationsByKey[it] }
        val finalBgTranslation = itunesKey?.let { itunesBundle.bgTranslationsByKey[it] }
            ?.trim()?.takeIf { it.isNotEmpty() }

        val mainRubyTokens = itunesKey?.let { itunesBundle.transliterationTokensByKey[it] }.orEmpty()
        val bgRubyTokens = itunesKey?.let { itunesBundle.bgTransliterationTokensByKey[it] }.orEmpty()
            .let { stripOuterParenthesesFromRubyTokens(it) }
            .mapNotNull { token ->
                val cleaned = stripOuterParenthesesText(token.text)
                if (cleaned.isEmpty()) null else token.copy(text = cleaned)
            }

        val effectiveMainRubyTokens = if (mainRubyTokens.isNotEmpty()) {
            mainRubyTokens
        } else if (isBackgroundLine && timedBg.isEmpty() && bgRubyTokens.isNotEmpty()) {
            bgRubyTokens
        } else {
            emptyList()
        }

        val rubyAlignedMain = if (effectiveMainRubyTokens.isNotEmpty()) {
            attachTransliterationRuby(timedMain, effectiveMainRubyTokens)
        } else {
            timedMain
        }
        val rubyAlignedBg = if (bgRubyTokens.isNotEmpty()) {
            attachTransliterationRuby(timedBg, bgRubyTokens)
        } else {
            timedBg
        }

        val safeEndMs = endMs.coerceAtLeast(beginMs + 100L)
        val lineDurationMs = safeEndMs - beginMs
        val isOtherAgent = isOtherAgentRef(agentId, otherAgentIds)
        val rawPlainText = rubyAlignedMain.joinToString("") { it.text }.trim()
        val isTitleBanner = isDashedTitleBanner(rawPlainText)
        val isLikelySingleSpanCredit = rubyAlignedMain.size == 1 && (
            (isOtherAgent && (lineDurationMs <= 6_000L || looksLikeCreditText(rawPlainText) || isTitleBanner)) ||
                (lineDurationMs <= 1_500L && looksLikeCreditText(rawPlainText)) ||
                (index == 0 && lineDurationMs <= 6_000L && isTitleBanner)
            )

        // If a word-timed TTML line contains only a single phrase chunk spanning the line,
        // automatically split it into per-character (keeping English words intact) timed segments.
        // Skip synthetic splitting for single-span credit/metadata lines so they stay line-timed.
        val expandedMain = if (isLikelySingleSpanCredit) {
            rubyAlignedMain
        } else {
            maybeSplitSinglePhraseSegments(
                segments = rubyAlignedMain,
                lineStartMs = beginMs,
                lineEndMs = safeEndMs,
                isWordTimingDoc = inheritedWordTiming,
            )
        }

        val finalRomanization = romanization?.trim()?.takeIf { it.isNotEmpty() }
            ?: itunesKey?.let { itunesBundle.plainTransliterationByKey[it] }
        val finalRomanizationSegments = itunesKey?.let { itunesBundle.romanizationSegmentsByKey[it] }
            ?.takeIf { it.isNotEmpty() }
            ?.let { fillMissingWordTimings(it, beginMs, safeEndMs) }
            .orEmpty()

        return LyricLine(
            index = index,
            startMs = beginMs,
            endMs = safeEndMs,
            segments = expandedMain,
            translation = finalTranslation,
            romanization = finalRomanization,
            romanizationSegments = finalRomanizationSegments,
            songPart = songPart?.trim()?.takeIf { it.isNotEmpty() },
            agentId = agentId,
            agentLabel = agentLabel,
            isRightAligned = isRightAligned,
            isCentered = isCentered,
            isBackground = isBackgroundLine,
            backgroundSegments = rubyAlignedBg,
            backgroundTranslation = finalBgTranslation,
            isWordTimed = if (isLikelySingleSpanCredit) false else inheritedWordTiming,
        )
    }

    /**
     * Aligns Apple Music / AMLL `<transliteration>` timed `<span>` tokens onto body `<p>` `<span>` segments
     * using globally error-minimized matching (never naive `firstOrNull` order-dependent matching):
     * 0. Strict exact single-segment match (±2ms) — guarantees fast consecutive spans (e.g., 22–25ms metadata
     *    lines) lock onto their exact target before any tolerance pass runs.
     * 1. Strict exact multi-segment span match (±2ms) — prevents a ±25ms single-segment pass from stealing
     *    only the first character of a multi-segment word whose second character is short.
     * 2. Near-exact single-segment match (±25ms) — sorted by minimum `(startErr + endErr)`, excluding
     *    punctuation-only segments so quotes/hyphens cannot steal a ruby from an adjacent kanji/word.
     * 3. Near-exact multi-segment span match (±35ms) — merges 2+ consecutive non-whitespace segments with
     *    non-punctuation start/end boundaries, sorted by minimum boundary error.
     * 4. Start-timestamp match (±25ms) — sorted by minimum `startErr`, excluding punctuation-only segments.
     * 5. Maximum temporal overlap fallback — sorted by descending overlap duration (ignoring whitespace & punctuation-only).
     */
    private fun attachTransliterationRuby(
        segments: List<LyricSegment>,
        tokens: List<RubyToken>,
    ): List<LyricSegment> {
        if (segments.isEmpty() || tokens.isEmpty()) return segments

        val assignedRubyBySeg = arrayOfNulls<String>(segments.size)
        val usedSegmentIndices = mutableSetOf<Int>()
        val usedTokenIndices = mutableSetOf<Int>()
        val mergedSpans = mutableListOf<Triple<Int, Int, String>>() // startIdx, endIdx (inclusive), ruby

        fun isEligibleSingle(idx: Int): Boolean {
            val seg = segments[idx]
            return !seg.isWhitespace &&
                !seg.hasRuby &&
                idx !in usedSegmentIndices
        }

        fun isEligibleNonPunct(idx: Int): Boolean {
            return isEligibleSingle(idx) && !isPunctuationOnly(segments[idx].text)
        }

        fun isEligibleExactOrSymbol(idx: Int, allowAnyNonWs: Boolean): Boolean {
            if (!isEligibleSingle(idx)) return false
            return allowAnyNonWs || !isPunctuationOnly(segments[idx].text) || isSpokenSymbol(segments[idx].text)
        }

        data class SingleCandidate(
            val tIdx: Int,
            val sIdx: Int,
            val primaryError: Long,
            val secondaryError: Long,
        )

        data class SpanCandidate(
            val tIdx: Int,
            val startIdx: Int,
            val endIdx: Int,
            val error: Long,
            val spanLen: Int,
        )

        fun applySinglePass(
            toleranceStartMs: Long,
            toleranceEndMs: Long?,
            allowAnyNonWs: Boolean = false,
            allowSpokenSymbols: Boolean = false,
        ) {
            val candidates = mutableListOf<SingleCandidate>()
            for (tIdx in tokens.indices) {
                if (tIdx in usedTokenIndices) continue
                val token = tokens[tIdx]
                for (sIdx in segments.indices) {
                    val eligible = when {
                        allowAnyNonWs -> isEligibleSingle(sIdx)
                        allowSpokenSymbols -> isEligibleExactOrSymbol(sIdx, allowAnyNonWs = false)
                        else -> isEligibleNonPunct(sIdx)
                    }
                    if (!eligible) continue
                    val seg = segments[sIdx]
                    val startErr = abs(seg.startMs - token.startMs)
                    val endErr = abs(seg.endMs - token.endMs)
                    if (toleranceEndMs != null) {
                        if (startErr <= toleranceStartMs && endErr <= toleranceEndMs) {
                            candidates.add(SingleCandidate(tIdx, sIdx, startErr + endErr, startErr))
                        }
                    } else if (startErr <= toleranceStartMs) {
                        candidates.add(SingleCandidate(tIdx, sIdx, startErr, endErr))
                    }
                }
            }
            candidates.sortWith(
                compareBy<SingleCandidate> { it.primaryError }
                    .thenBy { it.secondaryError }
                    .thenBy { if (isPunctuationOnly(segments[it.sIdx].text)) 1 else 0 }
                    .thenBy { it.tIdx }
                    .thenBy { it.sIdx }
            )
            for (c in candidates) {
                if (c.tIdx in usedTokenIndices || c.sIdx in usedSegmentIndices) continue
                assignedRubyBySeg[c.sIdx] = tokens[c.tIdx].text
                usedSegmentIndices.add(c.sIdx)
                usedTokenIndices.add(c.tIdx)
            }
        }

        fun applySpanPass(toleranceMs: Long) {
            val candidates = mutableListOf<SpanCandidate>()
            for (tIdx in tokens.indices) {
                if (tIdx in usedTokenIndices) continue
                val token = tokens[tIdx]
                for (startIdx in segments.indices) {
                    if (!isEligibleNonPunct(startIdx)) continue
                    val first = segments[startIdx]
                    val startErr = abs(first.startMs - token.startMs)
                    if (startErr > toleranceMs) continue
                    var endIdx = startIdx + 1
                    var nonWsCount = 1
                    while (endIdx < segments.size) {
                        val seg = segments[endIdx]
                        if (seg.isWhitespace || seg.hasRuby || endIdx in usedSegmentIndices) break
                        nonWsCount++
                        val endErr = abs(seg.endMs - token.endMs)
                        if (endErr <= toleranceMs && nonWsCount >= 2 && !isPunctuationOnly(seg.text)) {
                            candidates.add(
                                SpanCandidate(
                                    tIdx = tIdx,
                                    startIdx = startIdx,
                                    endIdx = endIdx,
                                    error = startErr + endErr,
                                    spanLen = endIdx - startIdx + 1,
                                )
                            )
                        }
                        if (seg.endMs > token.endMs + toleranceMs) break
                        endIdx++
                    }
                }
            }
            candidates.sortWith(
                compareBy<SpanCandidate> { it.error }
                    .thenBy { it.spanLen }
                    .thenBy { it.tIdx }
                    .thenBy { it.startIdx }
            )
            for (c in candidates) {
                if (c.tIdx in usedTokenIndices) continue
                var blocked = false
                for (idx in c.startIdx..c.endIdx) {
                    if (idx in usedSegmentIndices) {
                        blocked = true
                        break
                    }
                }
                if (blocked) continue
                mergedSpans.add(Triple(c.startIdx, c.endIdx, tokens[c.tIdx].text))
                for (idx in c.startIdx..c.endIdx) usedSegmentIndices.add(idx)
                usedTokenIndices.add(c.tIdx)
            }
        }

        // Pass 0: strict exact single-segment match (±2ms), including spoken symbols like ＆ -> アンド
        applySinglePass(toleranceStartMs = 2L, toleranceEndMs = 2L, allowAnyNonWs = true)

        // Pass 1: strict exact multi-segment span match (±2ms)
        applySpanPass(toleranceMs = 2L)

        // Pass 2: near-exact single-segment match (±25ms), sorted by minimum total error (allow spoken symbols)
        applySinglePass(toleranceStartMs = 25L, toleranceEndMs = 25L, allowSpokenSymbols = true)

        // Pass 3: near-exact multi-segment span match (±35ms), sorted by minimum boundary error
        applySpanPass(toleranceMs = 35L)

        // Pass 4: start-timestamp match (±25ms) when endMs differs slightly (exclude punctuation-only)
        applySinglePass(toleranceStartMs = 25L, toleranceEndMs = null)

        // Pass 5: maximum temporal overlap fallback (sorted globally by largest overlap)
        val overlapCandidates = mutableListOf<SingleCandidate>()
        for (tIdx in tokens.indices) {
            if (tIdx in usedTokenIndices) continue
            val token = tokens[tIdx]
            for (sIdx in segments.indices) {
                if (!isEligibleNonPunct(sIdx)) continue
                val seg = segments[sIdx]
                val overlap = minOf(seg.endMs, token.endMs) - maxOf(seg.startMs, token.startMs)
                if (overlap > 0L) {
                    val boundaryErr = abs(seg.startMs - token.startMs) + abs(seg.endMs - token.endMs)
                    overlapCandidates.add(SingleCandidate(tIdx, sIdx, -overlap, boundaryErr))
                }
            }
        }
        overlapCandidates.sortWith(
            compareBy<SingleCandidate> { it.primaryError }
                .thenBy { it.secondaryError }
                .thenBy { it.tIdx }
                .thenBy { it.sIdx }
        )
        for (c in overlapCandidates) {
            if (c.tIdx in usedTokenIndices || c.sIdx in usedSegmentIndices) continue
            assignedRubyBySeg[c.sIdx] = tokens[c.tIdx].text
            usedSegmentIndices.add(c.sIdx)
            usedTokenIndices.add(c.tIdx)
        }

        if (mergedSpans.isEmpty()) {
            return segments.mapIndexed { idx, seg ->
                val ruby = assignedRubyBySeg[idx]
                if (ruby != null) {
                    seg.copy(ruby = ruby, rubyPosition = RubyPosition.OVER)
                } else {
                    seg
                }
            }
        }

        val spanByStart = mergedSpans.associateBy { it.first }
        val result = mutableListOf<LyricSegment>()
        var idx = 0
        while (idx < segments.size) {
            val span = spanByStart[idx]
            if (span != null) {
                val (s, e, ruby) = span
                val mergedText = buildString {
                    for (k in s..e) append(segments[k].text)
                }
                result.add(
                    LyricSegment(
                        text = mergedText,
                        startMs = segments[s].startMs,
                        endMs = segments[e].endMs,
                        ruby = ruby,
                        rubyPosition = RubyPosition.OVER,
                    )
                )
                idx = e + 1
            } else {
                val seg = segments[idx]
                val ruby = assignedRubyBySeg[idx]
                result.add(if (ruby != null) seg.copy(ruby = ruby, rubyPosition = RubyPosition.OVER) else seg)
                idx++
            }
        }
        return result
    }

    private fun isPunctuationOnly(text: String): Boolean {
        val trimmed = text.trim()
        return trimmed.isNotEmpty() && trimmed.all { !it.isLetterOrDigit() }
    }

    private fun isSpokenSymbol(text: String): Boolean {
        val trimmed = text.trim()
        return trimmed.isNotEmpty() && trimmed.all { it in SPOKEN_RUBY_SYMBOLS }
    }

    private val SPOKEN_RUBY_SYMBOLS = setOf(
        '&', '＆', '%', '％', '+', '＋', '×', '÷', '=', '＝',
        '¥', '￥', '$', '＄', '@', '＠', '#', '＃', '∞', '°',
        '♂', '♀', '☆', '★', '♪', '♡', '♥', '々', '〆', '〇',
        '→', '←', '↑', '↓',
    )

    private fun addTrimmedRubySegment(
        outMain: MutableList<LyricSegment>,
        rawText: String,
        startMs: Long,
        endMs: Long,
        ruby: String?,
        rubyPosition: RubyPosition = RubyPosition.OVER,
    ) {
        if (rawText.isEmpty()) return
        if (ruby.isNullOrBlank()) {
            outMain.add(
                LyricSegment(
                    text = rawText,
                    startMs = startMs,
                    endMs = endMs,
                    isWhitespace = rawText.isBlank(),
                )
            )
            return
        }
        val firstNonWs = rawText.indexOfFirst { !it.isWhitespace() }
        if (firstNonWs < 0) {
            outMain.add(
                LyricSegment(
                    text = rawText,
                    startMs = startMs,
                    endMs = endMs,
                    isWhitespace = true,
                )
            )
            return
        }
        val lastNonWs = rawText.indexOfLast { !it.isWhitespace() }
        if (firstNonWs > 0) {
            outMain.add(
                LyricSegment(
                    text = rawText.substring(0, firstNonWs),
                    startMs = startMs,
                    endMs = startMs,
                    isWhitespace = true,
                )
            )
        }
        outMain.add(
            LyricSegment(
                text = rawText.substring(firstNonWs, lastNonWs + 1),
                startMs = startMs,
                endMs = endMs,
                ruby = ruby.trim(),
                rubyPosition = rubyPosition,
            )
        )
        if (lastNonWs < rawText.lastIndex) {
            outMain.add(
                LyricSegment(
                    text = rawText.substring(lastNonWs + 1),
                    startMs = endMs,
                    endMs = endMs,
                    isWhitespace = true,
                )
            )
        }
    }

    private fun parseInlineChildren(
        parent: Element,
        parentBeginMs: Long,
        parentEndMs: Long,
        tickRate: Double,
        frameRate: Double,
        outMain: MutableList<LyricSegment>,
        outBg: MutableList<LyricSegment>,
        onTranslation: (String) -> Unit,
        onRomanization: (String) -> Unit,
    ) {
        val children = parent.childNodes
        var i = 0
        while (i < children.length) {
            val node = children.item(i)
            when (node.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                    val rawText = node.nodeValue.orEmpty()
                    val isPrettyIndent = rawText.isBlank() &&
                        (rawText.contains('\n') || rawText.contains('\r') || rawText.contains('\t'))
                    if (!isPrettyIndent) {
                        val normalizedText = normalizeInlineWhitespace(rawText)
                        if (normalizedText.isNotEmpty()) {
                            outMain.add(
                                LyricSegment(
                                    text = normalizedText,
                                    startMs = parentBeginMs,
                                    endMs = parentEndMs,
                                    isWhitespace = normalizedText.isBlank(),
                                )
                            )
                        }
                    }
                }
                Node.ELEMENT_NODE -> {
                    val elem = node as Element
                    when (localName(elem)) {
                        "br" -> {
                            outMain.add(
                                LyricSegment(
                                    text = " ",
                                    startMs = parentBeginMs,
                                    endMs = parentEndMs,
                                    isWhitespace = true,
                                )
                            )
                        }
                        "ruby" -> {
                            parseHtmlRubyElement(elem, parentBeginMs, parentEndMs, tickRate, frameRate, outMain)
                        }
                        "span" -> {
                            val role = attrAny(elem, "role")?.lowercase()
                            when (role) {
                                "x-translation", "translation" -> {
                                    val text = extractPlainText(elem)
                                    if (text.isNotBlank()) onTranslation(text)
                                }
                                "x-roman", "roman", "x-romaji" -> {
                                    val text = extractPlainText(elem)
                                    if (text.isNotBlank()) onRomanization(text)
                                }
                                "x-bg" -> {
                                    val bgStart = TtmlTimeParser.parseToMillis(attrAny(elem, "begin"), tickRate, frameRate)
                                        ?: parentBeginMs
                                    val bgDur = TtmlTimeParser.parseToMillis(attrAny(elem, "dur"), tickRate, frameRate)
                                    val bgEnd = TtmlTimeParser.parseToMillis(attrAny(elem, "end"), tickRate, frameRate)
                                        ?: bgDur?.let { bgStart + it }
                                        ?: parentEndMs
                                    parseInlineChildren(
                                        parent = elem,
                                        parentBeginMs = bgStart,
                                        parentEndMs = bgEnd,
                                        tickRate = tickRate,
                                        frameRate = frameRate,
                                        outMain = outBg,
                                        outBg = outBg,
                                        onTranslation = onTranslation,
                                        onRomanization = onRomanization,
                                    )
                                }
                                else -> {
                                    val rubyAttr = attrAny(elem, "ruby")?.lowercase()
                                    val nextSpan = nextElementSibling(elem)
                                    when {
                                        rubyAttr == "container" -> {
                                            parseRubyContainer(elem, parentBeginMs, parentEndMs, tickRate, frameRate, outMain)
                                        }
                                        rubyAttr == "base" && nextSpan != null &&
                                            attrAny(nextSpan, "ruby")?.lowercase() == "text" -> {
                                            val segBegin = TtmlTimeParser.parseToMillis(attrAny(elem, "begin"), tickRate, frameRate)
                                                ?: TtmlTimeParser.parseToMillis(attrAny(nextSpan, "begin"), tickRate, frameRate)
                                                ?: parentBeginMs
                                            val segDur = TtmlTimeParser.parseToMillis(attrAny(elem, "dur"), tickRate, frameRate)
                                            val segEnd = TtmlTimeParser.parseToMillis(attrAny(elem, "end"), tickRate, frameRate)
                                                ?: segDur?.let { segBegin + it }
                                                ?: TtmlTimeParser.parseToMillis(attrAny(nextSpan, "end"), tickRate, frameRate)
                                                ?: parentEndMs
                                            val pos = parseRubyPosition(attrAny(nextSpan, "rubyPosition") ?: attrAny(elem, "rubyPosition"))
                                            addTrimmedRubySegment(
                                                outMain = outMain,
                                                rawText = extractPlainText(elem),
                                                startMs = segBegin,
                                                endMs = segEnd,
                                                ruby = extractPlainText(nextSpan).takeIf { it.isNotBlank() },
                                                rubyPosition = pos,
                                            )
                                            while (i + 1 < children.length && children.item(i + 1) !== nextSpan) {
                                                i++
                                            }
                                            i++
                                        }
                                        rubyAttr == "text" -> {
                                            // Ignore standalone ruby text without base
                                        }
                                        !rubyAttr.isNullOrBlank() && rubyAttr != "none" && rubyAttr != "base" &&
                                            rubyAttr != "basecontainer" && rubyAttr != "textcontainer" -> {
                                            val segBegin = TtmlTimeParser.parseToMillis(attrAny(elem, "begin"), tickRate, frameRate)
                                                ?: parentBeginMs
                                            val segDur = TtmlTimeParser.parseToMillis(attrAny(elem, "dur"), tickRate, frameRate)
                                            val segEnd = TtmlTimeParser.parseToMillis(attrAny(elem, "end"), tickRate, frameRate)
                                                ?: segDur?.let { segBegin + it }
                                                ?: parentEndMs
                                            addTrimmedRubySegment(
                                                outMain = outMain,
                                                rawText = extractPlainText(elem),
                                                startMs = segBegin,
                                                endMs = segEnd,
                                                ruby = rubyAttr,
                                                rubyPosition = parseRubyPosition(attrAny(elem, "rubyPosition")),
                                            )
                                        }
                                        else -> {
                                            val segBegin = TtmlTimeParser.parseToMillis(attrAny(elem, "begin"), tickRate, frameRate)
                                                ?: parentBeginMs
                                            val segDur = TtmlTimeParser.parseToMillis(attrAny(elem, "dur"), tickRate, frameRate)
                                            val segEnd = TtmlTimeParser.parseToMillis(attrAny(elem, "end"), tickRate, frameRate)
                                                ?: segDur?.let { segBegin + it }
                                                ?: parentEndMs
                                            if (hasElementChildren(elem)) {
                                                parseInlineChildren(
                                                    parent = elem,
                                                    parentBeginMs = segBegin,
                                                    parentEndMs = segEnd,
                                                    tickRate = tickRate,
                                                    frameRate = frameRate,
                                                    outMain = outMain,
                                                    outBg = outBg,
                                                    onTranslation = onTranslation,
                                                    onRomanization = onRomanization,
                                                )
                                            } else {
                                                val raw = elem.textContent.orEmpty()
                                                val text = normalizeInlineWhitespace(raw)
                                                val inlineRuby = attrAny(elem, "rubyText") ?: attrAny(elem, "rt")
                                                if (text.isNotEmpty()) {
                                                    addTrimmedRubySegment(
                                                        outMain = outMain,
                                                        rawText = text,
                                                        startMs = segBegin,
                                                        endMs = segEnd,
                                                        ruby = inlineRuby?.trim()?.takeIf { it.isNotEmpty() },
                                                        rubyPosition = parseRubyPosition(attrAny(elem, "rubyPosition")),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            i++
        }
    }

    private fun parseRubyContainer(
        container: Element,
        parentBeginMs: Long,
        parentEndMs: Long,
        tickRate: Double,
        frameRate: Double,
        outMain: MutableList<LyricSegment>,
    ) {
        val containerBegin = TtmlTimeParser.parseToMillis(attrAny(container, "begin"), tickRate, frameRate)
            ?: parentBeginMs
        val containerDur = TtmlTimeParser.parseToMillis(attrAny(container, "dur"), tickRate, frameRate)
        val containerEnd = TtmlTimeParser.parseToMillis(attrAny(container, "end"), tickRate, frameRate)
            ?: containerDur?.let { containerBegin + it }
            ?: parentEndMs
        val containerPos = parseRubyPosition(attrAny(container, "rubyPosition"))

        val baseElements = mutableListOf<Element>()
        val textElements = mutableListOf<Element>()

        val children = container.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i) as? Element ?: continue
            when (attrAny(child, "ruby")?.lowercase()) {
                "base" -> baseElements.add(child)
                "text" -> textElements.add(child)
                "basecontainer" -> {
                    val sub = child.childNodes
                    for (j in 0 until sub.length) {
                        val s = sub.item(j) as? Element ?: continue
                        if (attrAny(s, "ruby")?.lowercase() == "base" || localName(s) == "span") {
                            baseElements.add(s)
                        }
                    }
                }
                "textcontainer" -> {
                    val sub = child.childNodes
                    for (j in 0 until sub.length) {
                        val s = sub.item(j) as? Element ?: continue
                        if (attrAny(s, "ruby")?.lowercase() == "text" || localName(s) == "span") {
                            textElements.add(s)
                        }
                    }
                }
            }
        }

        if (baseElements.isEmpty()) {
            val fallbackBase = extractPlainText(container)
            if (fallbackBase.isNotBlank()) {
                outMain.add(LyricSegment(fallbackBase, containerBegin, containerEnd))
            }
            return
        }

        baseElements.forEachIndexed { idx, baseEl ->
            val pairedTexts = when {
                idx < baseElements.lastIndex -> listOfNotNull(textElements.getOrNull(idx))
                idx < textElements.size -> textElements.subList(idx, textElements.size)
                else -> emptyList()
            }
            val baseText = extractPlainText(baseEl)
            val rubyText = pairedTexts
                .mapNotNull { extractPlainText(it).trim().takeIf { t -> t.isNotEmpty() } }
                .joinToString("")
                .takeIf { it.isNotEmpty() }
            val textBegins = pairedTexts.mapNotNull {
                TtmlTimeParser.parseToMillis(attrAny(it, "begin"), tickRate, frameRate)
            }
            val textEnds = pairedTexts.mapNotNull { el ->
                val elBegin = TtmlTimeParser.parseToMillis(attrAny(el, "begin"), tickRate, frameRate)
                    ?: textBegins.firstOrNull()
                val elDur = TtmlTimeParser.parseToMillis(attrAny(el, "dur"), tickRate, frameRate)
                TtmlTimeParser.parseToMillis(attrAny(el, "end"), tickRate, frameRate)
                    ?: if (elBegin != null && elDur != null) elBegin + elDur else null
            }
            val segBegin = TtmlTimeParser.parseToMillis(attrAny(baseEl, "begin"), tickRate, frameRate)
                ?: textBegins.minOrNull()
                ?: containerBegin
            val segDur = TtmlTimeParser.parseToMillis(attrAny(baseEl, "dur"), tickRate, frameRate)
            val segEnd = TtmlTimeParser.parseToMillis(attrAny(baseEl, "end"), tickRate, frameRate)
                ?: segDur?.let { segBegin + it }
                ?: textEnds.maxOrNull()
                ?: containerEnd
            val pos = pairedTexts.firstNotNullOfOrNull { attrAny(it, "rubyPosition") }
                ?.let { parseRubyPosition(it) }
                ?: containerPos

            if (baseText.isNotEmpty()) {
                addTrimmedRubySegment(
                    outMain = outMain,
                    rawText = baseText,
                    startMs = segBegin,
                    endMs = segEnd,
                    ruby = rubyText,
                    rubyPosition = pos,
                )
            }
        }
    }

    private fun parseHtmlRubyElement(
        rubyEl: Element,
        parentBeginMs: Long,
        parentEndMs: Long,
        tickRate: Double,
        frameRate: Double,
        outMain: MutableList<LyricSegment>,
    ) {
        val segBegin = TtmlTimeParser.parseToMillis(attrAny(rubyEl, "begin"), tickRate, frameRate) ?: parentBeginMs
        val segEnd = TtmlTimeParser.parseToMillis(attrAny(rubyEl, "end"), tickRate, frameRate) ?: parentEndMs

        val baseRun = mutableListOf<String>()
        val rubyRun = mutableListOf<String>()

        fun flushRun() {
            if (baseRun.isEmpty()) {
                rubyRun.clear()
                return
            }
            if (baseRun.size > 1 && rubyRun.size == baseRun.size) {
                for (k in baseRun.indices) {
                    addTrimmedRubySegment(
                        outMain = outMain,
                        rawText = baseRun[k],
                        startMs = segBegin,
                        endMs = segEnd,
                        ruby = rubyRun[k].takeIf { it.isNotBlank() },
                    )
                }
            } else if (baseRun.size > 1 && rubyRun.size > 1) {
                val count = minOf(baseRun.size, rubyRun.size)
                for (k in 0 until count) {
                    addTrimmedRubySegment(
                        outMain = outMain,
                        rawText = baseRun[k],
                        startMs = segBegin,
                        endMs = segEnd,
                        ruby = rubyRun[k].takeIf { it.isNotBlank() },
                    )
                }
                for (k in count until baseRun.size) {
                    addTrimmedRubySegment(
                        outMain = outMain,
                        rawText = baseRun[k],
                        startMs = segBegin,
                        endMs = segEnd,
                        ruby = null,
                    )
                }
            } else {
                val mergedBase = baseRun.joinToString("")
                val singleRuby = rubyRun.firstOrNull()?.takeIf { it.isNotBlank() }
                addTrimmedRubySegment(
                    outMain = outMain,
                    rawText = mergedBase,
                    startMs = segBegin,
                    endMs = segEnd,
                    ruby = singleRuby,
                )
            }
            baseRun.clear()
            rubyRun.clear()
        }

        val children = rubyEl.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            when (child.nodeType) {
                Node.TEXT_NODE -> {
                    val txt = child.nodeValue.orEmpty().trim()
                    if (txt.isNotEmpty()) {
                        if (rubyRun.isNotEmpty()) flushRun()
                        baseRun.add(txt)
                    }
                }
                Node.ELEMENT_NODE -> {
                    val el = child as Element
                    when (localName(el)) {
                        "rt" -> {
                            rubyRun.add(extractPlainText(el).trim())
                        }
                        "rb" -> {
                            if (rubyRun.isNotEmpty()) flushRun()
                            val txt = extractPlainText(el)
                            if (txt.isNotEmpty()) baseRun.add(txt)
                        }
                        "rp" -> Unit
                    }
                }
            }
        }
        flushRun()
    }

    private fun normalizeTimelines(lines: List<LyricLine>, docDurationMs: Long?): List<LyricLine> {
        if (lines.isEmpty()) return emptyList()
        val sorted = lines.sortedWith(compareBy({ it.startMs }, { it.index }))
        val deduped = mutableListOf<LyricLine>()
        for (line in sorted) {
            val prev = deduped.lastOrNull()
            if (prev != null && prev.startMs == line.startMs &&
                prev.plainText.trim().isNotEmpty() &&
                prev.plainText.trim() == line.plainText.trim() &&
                prev.isBackground == line.isBackground &&
                prev.agentId == line.agentId
            ) {
                // Keep the richer duplicate if one has ruby/translation/wordTiming
                val prevScore = (if (prev.rubyCount > 0) 2 else 0) + (if (!prev.translation.isNullOrBlank()) 1 else 0) + (if (prev.hasWordTiming) 1 else 0)
                val curScore = (if (line.rubyCount > 0) 2 else 0) + (if (!line.translation.isNullOrBlank()) 1 else 0) + (if (line.hasWordTiming) 1 else 0)
                if (curScore > prevScore) {
                    deduped[deduped.lastIndex] = line
                }
                continue
            }
            deduped.add(line)
        }
        return deduped.mapIndexed { idx, line ->
            val safeEnd = when {
                line.endMs > line.startMs -> line.endMs
                idx + 1 < deduped.size && deduped[idx + 1].startMs > line.startMs -> deduped[idx + 1].startMs
                docDurationMs != null && docDurationMs > line.startMs -> docDurationMs
                else -> line.startMs + 4000L
            }
            line.copy(index = idx, endMs = safeEnd)
        }
    }

    private fun fillMissingWordTimings(
        segments: List<LyricSegment>,
        lineStartMs: Long,
        lineEndMs: Long,
    ): List<LyricSegment> {
        if (segments.isEmpty()) return emptyList()
        val hasDistinctWordTiming = segments.any {
            !it.isWhitespace && (it.startMs != lineStartMs || it.endMs != lineEndMs)
        }
        if (hasDistinctWordTiming) {
            val normalized = segments.map { seg ->
                val s = seg.startMs.coerceIn(lineStartMs, lineEndMs)
                val e = seg.endMs.coerceAtLeast(if (seg.isWhitespace) s else s + 1L)
                seg.copy(startMs = s, endMs = e)
            }.toMutableList()

            // Anchor whitespace segments strictly between adjacent timed words so they never fall back to lineStartMs
            for (i in normalized.indices) {
                val seg = normalized[i]
                if (!seg.isWhitespace) continue
                val prevEnd = (i - 1 downTo 0)
                    .firstOrNull { !normalized[it].isWhitespace }
                    ?.let { normalized[it].endMs }
                    ?: lineStartMs
                val nextStart = (i + 1 until normalized.size)
                    .firstOrNull { !normalized[it].isWhitespace }
                    ?.let { normalized[it].startMs }
                    ?: lineEndMs
                val wsStart = prevEnd.coerceIn(lineStartMs, lineEndMs)
                val wsEnd = nextStart.coerceAtLeast(wsStart)
                normalized[i] = seg.copy(startMs = wsStart, endMs = wsEnd)
            }
            return normalized
        }
        // Preserve line-level timing for line-by-line lyrics so they are never displayed as word-by-word
        return segments.map { seg ->
            seg.copy(
                startMs = lineStartMs,
                endMs = lineEndMs.coerceAtLeast(lineStartMs + 1L),
            )
        }
    }

    private fun isWordTimingAttribute(element: Element): Boolean {
        val timing = attrAny(element, "timing")?.trim()?.lowercase() ?: return false
        return timing == "word" || timing == "syllable"
    }

    private fun isOtherAgentRef(agentId: String?, otherAgentIds: Set<String>): Boolean {
        val raw = agentId?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        if (otherAgentIds.isEmpty()) return false
        val tokens = splitAgentTokens(raw)
        return tokens.isNotEmpty() && tokens.all { token ->
            token in otherAgentIds || otherAgentIds.any { it.equals(token, ignoreCase = true) }
        }
    }

    private val CREDIT_SECTION_BANNER_REGEX = Regex("^[—\\-–_=*·•]{2,}.+[—\\-–_=*·•]{2,}$")
    private val CREDIT_BRACKETED_TITLE_REGEX = Regex("^[「『《【]([^」』》】]{1,40})[」』》】]$")
    private val CREDIT_TIEIN_REGEX = Regex(
        "(?:TVアニメ|アニメ[「『《]|劇場版|ドラマ[「『《]|映画[「『《]|ゲーム[「『《]|OVA[「『《]|" +
            "OPテーマ|EDテーマ|オープニング(?:テーマ)?|エンディング(?:テーマ)?|テーマソング|イメージソング|キャラクターソング|主題歌|主题曲|" +
            "電視劇[《「『]|电视剧[《「『]|電影[《「『]|电影[《「『]|動畫[《「『]|动画[《「『]|動漫[《「『]|动漫[《「『]|" +
            "網劇[《「『]|网剧[《「『]|影視劇|影视剧|遊戲[《「『]|游戏[《「『]|手遊[《「『]|手游[《「『]|" +
            "片頭曲|片头曲|片尾曲|挿入歌|插入歌|插曲|推廣曲|推广曲|概念曲|宣傳曲|宣传曲|印象曲|角色曲|\\bOST\\b|" +
            "(?:[」』》\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}]\\s*|\\s)(?:OP|ED)\\d*(?:\\s*テーマ|\\s*主題歌|\\s*主题曲|\\s*曲)?(?:\\s|$|[/・、,]|版|Ver\\.?)|" +
            "\\(\\s*TV\\s*(?:Version|Size|Ver\\.?|Edit|版)\\s*\\)|（\\s*TV\\s*(?:Version|Size|Ver\\.?|Edit|版)\\s*）|" +
            "\\(\\s*(?:電視劇|电视剧|電影|电影|動畫|动画|劇場|剧场)版\\s*\\)|（\\s*(?:電視劇|电视剧|電影|电影|動畫|动画|劇場|剧场)版\\s*）|" +
            "\\(\\s*Short\\s*Ver\\.?\\s*\\)|（\\s*Short\\s*Ver\\.?\\s*）)",
    )
    private val CREDIT_LABEL_REGEX = Regex(
        "^(?:(?:(?:日本語|日本|日文|中国語|中國語|中文|漢語|汉语|国语|國語|粤语|粵語|広東語|廣東語|台語|台语|英語|英语|英文|韓国語|韓語|韩语|韓文|韩文|原|補|补|共同|協力|协力|副|填|訳|譯|译)?(?:作?词|作?詞|歌?词|歌?詞|填词|填詞|改詞|改词|訳詞|譯詞|译词)|作?曲|编曲|編曲|(?:配唱|执行|執行)?(?:制作人?|製作人?)|歌|唄|主唱|演唱|演奏|监制|監製|監督|監修|混音(?:工程|师|師|室|棚)?|(?:人声|人聲|乐器|樂器|弦乐|弦樂|鼓)?(?:录音|錄音|録音)(?:工程师|工程師|师|師|室|棚)?|(?:母带|母帶)(?:工程师|工程師|制作室|製作室|工作室|权利归属|權利歸屬|版权|版權|后期|後期|处理|處理)?|(?:和声|和聲|合声|合聲)(?:编写|編寫|编配|編配|设计|設計)?|合唱编写|合唱編寫|譯|訳|翻譯|翻訳)" +
            "(?:[・/／＆&+＋、,]?(?:(?:日本語|日本|日文|中国語|中國語|中文|漢語|汉语|国语|國語|粤语|粵語|広東語|廣東語|台語|台语|英語|英语|英文|韓国語|韓語|韩语|韓文|韩文|原|補|补|共同|協力|协力|副|填|訳|譯|译)?(?:作?词|作?詞|歌?词|歌?詞|填词|填詞|改詞|改词|訳詞|譯詞|译词)|作?曲|编曲|編曲|(?:配唱|执行|執行)?(?:制作人?|製作人?)|歌|唄|主唱|演唱|演奏|监制|監製|監督|監修|混音(?:工程|师|師|室|棚)?|(?:人声|人聲|乐器|樂器|弦乐|弦樂|鼓)?(?:录音|錄音|録音)(?:工程师|工程師|师|師|室|棚)?|(?:母带|母帶)(?:工程师|工程師|制作室|製作室|工作室|权利归属|權利歸屬|版权|版權|后期|後期|处理|處理)?|(?:和声|和聲|合声|合聲)(?:编写|編寫|编配|編配|设计|設計)?|合唱编写|合唱編寫|譯|訳|翻譯|翻訳))*" +
            "|总监制|總監製|総監督|出品人?|混音室?|录音室?|錄音室?|録音スタジオ|" +
            "吉他|贝斯|貝斯|鼓|弦乐|弦樂|钢琴|鋼琴|键盘|鍵盤|总导演|總導演|导演|導演|制片|製片|摄影指导|攝影指導|平面摄影师?|平面攝影師?|摄影|攝影|撮影|" +
            "剪辑|剪輯|編集|调色|調色|合成|灯光师?|燈光師?|照明|道具师?|道具師?|妆发|妝髮|服装|服裝|衣装|造型|宣传|宣傳|宣伝|" +
            "总策划|總策劃|项目策划|項目策劃|策划|策劃|企画|" +
            "制作统筹|製作統籌|视觉统筹|視覺統籌|项目总统筹|項目總統籌|项目/艺人统筹|項目/藝人統籌|项目/艺人协力|項目/藝人協力|统筹|統籌|" +
            "音乐发行|音樂發行|发行|發行|发售|発賣|特别鸣谢|特別鳴謝|鸣谢|鳴謝|音乐版权顾问|音樂版權顧問|版权|版權|创意顾问|創意顧問|翻译|翻譯|翻訳|" +
            "音乐总监|音樂總監|制作总监|製作總監|首席运营官|首席運營官|策略行销|策略行銷|平面设计|平面設計|海报设计团队|海報設計團隊|" +
            "宣传物料及黑胶设计|宣傳物料及黑膠設計|花絮拍摄|花絮拍攝|制作协力|製作協力|制作進行|製作進行|助理|执行|執行|媒介|承制|承製|工作室|平台|" +
            "(?:词|詞|曲)?(?:op|sp)|(?:(?:japanese|chinese|mandarin|cantonese|english|korean|original|additional|co-)?\\s*lyrics?|written|words?|music|composed?|arranged?|produced?|mixed?|mastered?|performed|vocals?)(?:\\s+by)?|recording|studio|publisher|title|artist|credits?)" +
            "\\s*[:：]",
        RegexOption.IGNORE_CASE,
    )
    private val CREDIT_PLATFORM_REGEX = Regex(
        "^(?:独家|獨家|联合|聯合|官方)?.{0,6}(?:平台|音乐|音樂|电台|電台|合作|发行|發行|出品|制作|製作)\\s*[:：]",
        RegexOption.IGNORE_CASE,
    )
    private val CREDIT_ROLE_PREFIX_REGEX = Regex(
        "(?:小提琴|中提琴|大提琴|低音提琴|弦乐|弦樂|管弦乐|管弦樂|铜管|銅管|木管|打击乐|打擊樂|竖琴|豎琴|长笛|長笛|双簧管|雙簧管|单簧管|單簧管|圆号|圓號|小号|小號|长号|長號|萨克斯|薩克斯|合成器|钢琴|鋼琴|吉他|贝斯|貝斯|键盘|鍵盤|鼓|演奏|编写|編寫|监制|監製|助理|录/混音|錄/混音|录音师|錄音師|录音室|錄音室|混音师|混音師|混音室|和声|和聲|合声|合聲|" +
            "\\b(?:violin|viola|cello|contrabass|double\\s+bass|strings?|brass|woodwind|percussion|harp|flute|oboe|clarinet|horn|trumpet|trombone|saxophone|synth(?:esizer)?|piano|guitar|bass|keys|keyboard|drums?|backing\\s+vocals?|choir|chorus|engineer|assistant|producer|programm(?:er|ing)|arrang(?:er|ement)|recording|mixing|mastering|studio|orchestra)\\b)",
        RegexOption.IGNORE_CASE,
    )

    private fun isExtendedCreditLabel(text: String): Boolean {
        val colonIdx = text.indexOfAny(charArrayOf('：', ':'))
        if (colonIdx !in 1..36 || text.length > 100) return false
        val prefix = text.substring(0, colonIdx).trim()
        if (prefix.isEmpty() ||
            prefix.contains('，') || prefix.contains(',') ||
            prefix.contains('。') || prefix.contains('！') || prefix.contains('？') ||
            prefix.contains('!') || prefix.contains('?')
        ) {
            return false
        }
        return CREDIT_ROLE_PREFIX_REGEX.containsMatchIn(prefix)
    }

    private val PARENTHETICAL_REGEX = Regex("\\([^()]*\\)|（[^（）]*）")
    private val DASH_BANNER_SEPARATORS = listOf(" - ", " – ", " — ")

    internal fun stripParentheticals(raw: String): String {
        var result = raw
        repeat(4) {
            val next = PARENTHETICAL_REGEX.replace(result, "")
            if (next == result) return next
            result = next
        }
        return result
    }

    internal fun splitDashedTitleBanner(raw: String): Pair<String, String>? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        var depth = 0
        var i = 0
        while (i < trimmed.length) {
            when (trimmed[i]) {
                '(', '（' -> depth++
                ')', '）' -> if (depth > 0) depth--
                else -> if (depth == 0) {
                    for (sep in DASH_BANNER_SEPARATORS) {
                        if (trimmed.startsWith(sep, startIndex = i)) {
                            val left = trimmed.substring(0, i).trim()
                            val right = trimmed.substring(i + sep.length).trim()
                            if (left.isEmpty() || right.isEmpty()) return null
                            val leftNoParens = stripParentheticals(left)
                            if (leftNoParens.contains('：') || leftNoParens.contains(':')) return null
                            val rightNoParens = stripParentheticals(right)
                            if (rightNoParens.contains('：')) return null
                            if (rightNoParens.contains(':')) {
                                if (CREDIT_LABEL_REGEX.containsMatchIn(right) ||
                                    CREDIT_PLATFORM_REGEX.containsMatchIn(right) ||
                                    isExtendedCreditLabel(right) ||
                                    CREDIT_TIEIN_REGEX.containsMatchIn(right)
                                ) {
                                    return null
                                }
                            }
                            return left to right
                        }
                    }
                }
            }
            i++
        }
        return null
    }

    internal fun isDashedTitleBanner(raw: String): Boolean = splitDashedTitleBanner(raw) != null

    internal fun looksLikeCreditText(raw: String): Boolean {
        val text = raw.trim()
        if (text.isEmpty()) return false
        if (CREDIT_SECTION_BANNER_REGEX.matches(text)) return true
        if (CREDIT_TIEIN_REGEX.containsMatchIn(text)) return true
        if (CREDIT_LABEL_REGEX.containsMatchIn(text)) return true
        if (CREDIT_PLATFORM_REGEX.containsMatchIn(text)) return true
        if (isExtendedCreditLabel(text)) return true
        val colonIdx = text.indexOfAny(charArrayOf('：', ':'))
        if (colonIdx in 1..14 && text.length <= 80) {
            val prefix = text.substring(0, colonIdx).trim()
            if (prefix.isNotEmpty() && !prefix.contains('，') && !prefix.contains(',')) {
                return true
            }
        }
        return false
    }

    /**
     * Strips a single pair of matching outer ASCII or full-width parentheses wrapping [raw].
     */
    private fun stripOuterParenthesesText(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.length < 2) return trimmed
        val openChar = trimmed.first()
        val expectedClose = when (openChar) {
            '(' -> ')'
            '（' -> '）'
            else -> return trimmed
        }
        if (trimmed.last() != expectedClose) return trimmed
        var depth = 0
        for (i in trimmed.indices) {
            val ch = trimmed[i]
            if (ch == openChar) {
                depth++
            } else if (ch == expectedClose) {
                depth--
                if (depth == 0 && i < trimmed.lastIndex) {
                    return trimmed
                }
            }
        }
        return if (depth == 0) trimmed.substring(1, trimmed.lastIndex).trim() else trimmed
    }

    /**
     * Strips a single pair of matching outer parentheses (`(...)` or `（...）`) spanning
     * a harmony (`ttm:role="x-bg"`) transliteration [RubyToken] list (e.g. `["(い", "み)"]` -> `["い", "み"]`)
     * while preserving each token's exact begin/end timestamps.
     */
    private fun stripOuterParenthesesFromRubyTokens(tokens: List<RubyToken>): List<RubyToken> {
        if (tokens.isEmpty()) return tokens
        val firstIdx = tokens.indexOfFirst { it.text.isNotBlank() }
        val lastIdx = tokens.indexOfLast { it.text.isNotBlank() }
        if (firstIdx < 0 || lastIdx < firstIdx) return tokens

        val firstText = tokens[firstIdx].text
        val firstCharIdx = firstText.indexOfFirst { !it.isWhitespace() }
        if (firstCharIdx < 0) return tokens
        val openChar = firstText[firstCharIdx]
        val expectedClose = when (openChar) {
            '(' -> ')'
            '（' -> '）'
            else -> return tokens
        }

        val lastText = tokens[lastIdx].text
        val lastCharIdx = lastText.indexOfLast { !it.isWhitespace() }
        if (lastCharIdx < 0) return tokens
        if (firstIdx == lastIdx && lastCharIdx <= firstCharIdx) return tokens
        if (lastText[lastCharIdx] != expectedClose) return tokens

        val combined = tokens.subList(firstIdx, lastIdx + 1).joinToString("") { it.text }.trim()
        var depth = 0
        for (i in combined.indices) {
            val ch = combined[i]
            if (ch == openChar) {
                depth++
            } else if (ch == expectedClose) {
                depth--
                if (depth == 0 && i < combined.lastIndex) {
                    return tokens
                }
            }
        }
        if (depth != 0) return tokens

        val updated = tokens.toMutableList()
        if (firstIdx == lastIdx) {
            val stripped = firstText.removeRange(lastCharIdx, lastCharIdx + 1)
                .removeRange(firstCharIdx, firstCharIdx + 1)
            if (stripped.isBlank()) {
                updated.removeAt(firstIdx)
            } else {
                updated[firstIdx] = updated[firstIdx].copy(text = stripped)
            }
        } else {
            val newLast = lastText.removeRange(lastCharIdx, lastCharIdx + 1)
            if (newLast.isBlank()) {
                updated.removeAt(lastIdx)
            } else {
                updated[lastIdx] = updated[lastIdx].copy(text = newLast)
            }
            val newFirst = firstText.removeRange(firstCharIdx, firstCharIdx + 1)
            if (newFirst.isBlank()) {
                updated.removeAt(firstIdx)
            } else {
                updated[firstIdx] = updated[firstIdx].copy(text = newFirst)
            }
        }
        return updated
    }

    /**
     * Strips a single pair of matching outer parentheses (`(...)` or `（...）`) wrapping
     * an entire harmony (`ttm:role="x-bg"`) segment list while preserving per-segment timings.
     */
    private fun stripOuterHarmonyParentheses(segments: List<LyricSegment>): List<LyricSegment> {
        if (segments.isEmpty()) return segments
        val firstIdx = segments.indexOfFirst { !it.isWhitespace && it.text.isNotBlank() }
        val lastIdx = segments.indexOfLast { !it.isWhitespace && it.text.isNotBlank() }
        if (firstIdx < 0 || lastIdx < firstIdx) return segments

        val firstText = segments[firstIdx].text
        val firstCharIdx = firstText.indexOfFirst { !it.isWhitespace() }
        if (firstCharIdx < 0) return segments
        val openChar = firstText[firstCharIdx]
        val expectedClose = when (openChar) {
            '(' -> ')'
            '（' -> '）'
            else -> return segments
        }

        val lastText = segments[lastIdx].text
        val lastCharIdx = lastText.indexOfLast { !it.isWhitespace() }
        if (lastCharIdx < 0) return segments
        if (firstIdx == lastIdx && lastCharIdx <= firstCharIdx) return segments
        if (lastText[lastCharIdx] != expectedClose) return segments

        // Ensure the opening parenthesis actually closes at the very end (not e.g. "(a) (b)")
        val combined = segments.subList(firstIdx, lastIdx + 1).joinToString("") { it.text }.trim()
        var depth = 0
        for (i in combined.indices) {
            val ch = combined[i]
            if (ch == openChar) {
                depth++
            } else if (ch == expectedClose) {
                depth--
                if (depth == 0 && i < combined.lastIndex) {
                    return segments
                }
            }
        }
        if (depth != 0) return segments

        val updated = segments.toMutableList()
        if (firstIdx == lastIdx) {
            val stripped = firstText.removeRange(lastCharIdx, lastCharIdx + 1)
                .removeRange(firstCharIdx, firstCharIdx + 1)
            if (stripped.isEmpty()) {
                updated.removeAt(firstIdx)
            } else {
                updated[firstIdx] = updated[firstIdx].copy(
                    text = stripped,
                    isWhitespace = stripped.isBlank(),
                )
            }
        } else {
            val newLast = lastText.removeRange(lastCharIdx, lastCharIdx + 1)
            if (newLast.isEmpty()) {
                updated.removeAt(lastIdx)
            } else {
                updated[lastIdx] = updated[lastIdx].copy(
                    text = newLast,
                    isWhitespace = newLast.isBlank(),
                )
            }
            val newFirst = firstText.removeRange(firstCharIdx, firstCharIdx + 1)
            if (newFirst.isEmpty()) {
                updated.removeAt(firstIdx)
            } else {
                updated[firstIdx] = updated[firstIdx].copy(
                    text = newFirst,
                    isWhitespace = newFirst.isBlank(),
                )
            }
        }
        return trimEdgeWhitespace(updated)
    }

    private fun toCreditLine(line: LyricLine): LyricLine {
        val collapsedSegments = if (line.segments.size > 1 && line.segments.all { !it.hasRuby }) {
            listOf(
                LyricSegment(
                    text = line.plainText,
                    startMs = line.startMs,
                    endMs = line.endMs,
                ),
            )
        } else {
            line.segments
        }
        return line.copy(
            segments = collapsedSegments,
            isCredit = true,
            isWordTimed = if (collapsedSegments.size <= 1) false else line.isWordTimed,
        )
    }

    /**
     * Marks metadata/credit lines with `isCredit = true`:
     * 1. Leading intro credit blocks (rapid-fire AMLL credits, multi-second `v2` credits like
     *    DYNAMITE, or short credits tightly before singing like Be Somewhere TV Version).
     * 2. Mid-song `ttm:agent` (`type="other"`) credit runs containing explicit credit labels or
     *    rapid metadata lines so they never disrupt Karaoke dual-slot playback or duet alignment.
     * All lines remain in `document.lines` for regular scrolling lyrics.
     */
    internal fun markLeadingCreditLines(
        lines: List<LyricLine>,
        otherAgentIds: Set<String>,
    ): List<LyricLine> {
        if (lines.size < 2) return lines
        val creditFlags = BooleanArray(lines.size)

        // Apply high-confidence credit rules to both word-timed and line-timed lyrics so
        // Karaoke Classic can display intro and mid-song info cards for line-timed LRC/TTML files too.
        val hasWordTimedDoc = lines.any { it.hasWordTiming }

        // Pass 1: Leading intro credit block
        // Allow up to 2 short leading untagged title/tie-in header lines if an explicit credit run
        // (e.g. 作詞：/作曲：/編曲：/歌：/唄：) immediately follows them.
        var scanStart = 0
        val maxLeadCheck = minOf(2, lines.lastIndex)
        var firstExplicitCreditIdx = -1
        for (i in 0 until lines.lastIndex) {
            if (i > maxLeadCheck) break
            val line = lines[i]
            val text = line.plainText.trim()
            val isExplicitCredit = CREDIT_LABEL_REGEX.containsMatchIn(text) ||
                CREDIT_TIEIN_REGEX.containsMatchIn(text) ||
                CREDIT_SECTION_BANNER_REGEX.matches(text) ||
                isOtherAgentRef(line.agentId, otherAgentIds)
            if (isExplicitCredit) {
                firstExplicitCreditIdx = i
                break
            }
        }
        if (firstExplicitCreditIdx in 1..maxLeadCheck) {
            val leadingHeadersLookValid = (0 until firstExplicitCreditIdx).all { hIdx ->
                val h = lines[hIdx]
                val ht = h.plainText.trim()
                val isDashedBanner = isDashedTitleBanner(ht)
                val looksCreditOrBanner = isDashedBanner || looksLikeCreditText(ht)
                val isSingingAgentBeforeOther = otherAgentIds.isNotEmpty() &&
                    !h.agentId.isNullOrBlank() &&
                    !isOtherAgentRef(h.agentId, otherAgentIds)
                val hasLyricTranslation = !h.translation.isNullOrBlank()
                if ((isSingingAgentBeforeOther || hasLyricTranslation) && !looksCreditOrBanner) {
                    return@all false
                }
                val maxDur = when {
                    isDashedBanner && ht.length <= 80 -> if (!h.hasWordTiming) 60_000L else 15_000L
                    else -> 2_500L
                }
                h.durationMs <= maxDur && h.segments.all { !it.hasRuby }
            }
            if (leadingHeadersLookValid) {
                scanStart = firstExplicitCreditIdx
            }
        }

        var prefixEnd = -1
        for (i in scanStart until lines.lastIndex) {
            val line = lines[i]
            val isOther = isOtherAgentRef(line.agentId, otherAgentIds)
            val trimmedText = line.plainText.trim()
            val textLooksCredit = looksLikeCreditText(trimmedText)
            val isRapidLine = line.durationMs <= 600L
            val isDashedBanner = isDashedTitleBanner(trimmedText)
            val maxBannerDur = if (!line.hasWordTiming) 60_000L else 15_000L
            val isFirstTitleBanner = i == 0 && isDashedBanner && (
                line.durationMs <= 6_000L ||
                    (line.segments.all { !it.hasRuby } && trimmedText.length <= 80 && line.durationMs <= maxBannerDur)
                )
            val isExplicitCreditText = CREDIT_LABEL_REGEX.containsMatchIn(trimmedText) ||
                CREDIT_TIEIN_REGEX.containsMatchIn(trimmedText) ||
                CREDIT_SECTION_BANNER_REGEX.matches(trimmedText) ||
                isExtendedCreditLabel(trimmedText)
            val isHighConfidenceCredit = line.segments.all { !it.hasRuby } &&
                isExplicitCreditText &&
                trimmedText.length <= 100 &&
                (!line.hasWordTiming || line.durationMs <= 15_000L)
            val isCandidate = when {
                isOther && (line.durationMs <= 6_000L || textLooksCredit || isFirstTitleBanner) -> true
                isHighConfidenceCredit -> true
                textLooksCredit && line.durationMs <= 3_500L -> true
                isFirstTitleBanner -> true
                isRapidLine && (textLooksCredit || (i > 0 && prefixEnd == i - 1)) -> true
                else -> false
            }
            if (!isCandidate) break
            prefixEnd = i
        }

        if (prefixEnd >= 0 && prefixEnd < lines.lastIndex) {
            val effectiveStart = if (scanStart > 0 && prefixEnd >= scanStart) 0 else scanStart
            val prefix = lines.subList(effectiveStart, prefixEnd + 1)
            val maxPrefixEndMs = prefix.maxOf { it.endMs }
            val firstRealLine = lines[prefixEnd + 1]
            val gapAfterPrefixMs = firstRealLine.startMs - maxPrefixEndMs
            val avgDurationMs = prefix.map { it.durationMs }.average()
            val allOtherAgent = otherAgentIds.isNotEmpty() &&
                prefix.all { isOtherAgentRef(it.agentId, otherAgentIds) } &&
                !isOtherAgentRef(firstRealLine.agentId, otherAgentIds)
            val hasStrongCreditText = prefix.count { looksLikeCreditText(it.plainText) } >= maxOf(1, prefix.size / 3)
            val explicitLabelCount = prefix.count { CREDIT_LABEL_REGEX.containsMatchIn(it.plainText.trim()) }
            val lastIsLineTimedExplicit = !prefix.last().hasWordTiming &&
                CREDIT_LABEL_REGEX.containsMatchIn(prefix.last().plainText.trim())
            val firstTrimmed = prefix[0].plainText.trim()
            val firstIsDashedBanner = isDashedTitleBanner(firstTrimmed)

            val hasTitleBannerPlusLabel = prefix.size >= 2 &&
                explicitLabelCount >= 1 &&
                firstIsDashedBanner &&
                (prefix.all { it.durationMs <= 4_500L } ||
                    (lastIsLineTimedExplicit && prefix.dropLast(1).all { it.durationMs <= 4_500L }) ||
                    (CREDIT_LABEL_REGEX.containsMatchIn(prefix.last().plainText.trim()) &&
                        prefix.withIndex().all { (idx, p) ->
                            val isLongIntroLineTimed = !p.hasWordTiming && (
                                (idx == 0 && firstIsDashedBanner) ||
                                    CREDIT_LABEL_REGEX.containsMatchIn(p.plainText.trim())
                                )
                            val maxDur = if (isLongIntroLineTimed) 60_000L else 15_000L
                            p.durationMs <= maxDur && p.plainText.trim().length <= 80 && p.segments.all { seg -> !seg.hasRuby }
                        }))

            val confirmed = when {
                prefix.size >= 3 && avgDurationMs <= 600.0 && (hasStrongCreditText || allOtherAgent || gapAfterPrefixMs >= 1_000L) -> true
                prefix.size >= 2 && gapAfterPrefixMs >= 1_500L && (allOtherAgent || hasStrongCreditText) -> true
                prefix.size >= 2 && allOtherAgent && hasStrongCreditText -> true
                prefix.size >= 2 && explicitLabelCount >= 2 -> true
                hasTitleBannerPlusLabel -> true
                allOtherAgent && gapAfterPrefixMs >= 2_000L -> true
                prefix.size == 1 && looksLikeCreditText(prefix[0].plainText) && gapAfterPrefixMs >= 2_500L -> true
                prefix.size == 1 && lastIsLineTimedExplicit && (firstRealLine.startMs - prefix[0].startMs >= 2_500L) -> true
                else -> false
            }
            if (confirmed) {
                for (idx in effectiveStart..prefixEnd) {
                    creditFlags[idx] = true
                }
            }
        }

        // Pass 2: Mid-song/outro runs belonging explicitly to type="other" agents with credit text
        if (otherAgentIds.isNotEmpty()) {
            var i = 0
            while (i < lines.size) {
                if (creditFlags[i] || !isOtherAgentRef(lines[i].agentId, otherAgentIds)) {
                    i++
                    continue
                }
                val runStart = i
                while (i < lines.size && !creditFlags[i] && isOtherAgentRef(lines[i].agentId, otherAgentIds)) {
                    i++
                }
                val runEnd = i - 1
                val run = lines.subList(runStart, runEnd + 1)
                val allCreditLike = run.withIndex().all { (offset, item) ->
                    val trimmed = item.plainText.trim()
                    looksLikeCreditText(trimmed) ||
                        CREDIT_SECTION_BANNER_REGEX.matches(trimmed) ||
                        (offset == 0 && (trimmed.contains(" - ") || trimmed.contains(" – ") || trimmed.contains(" — ")) && item.durationMs <= 3_500L)
                }
                val hasExplicitCreditLabel = run.any { CREDIT_LABEL_REGEX.containsMatchIn(it.plainText.trim()) || CREDIT_SECTION_BANNER_REGEX.matches(it.plainText.trim()) }
                val isShortCreditRun = run.size >= 2 && run.map { it.durationMs }.average() <= 1_800.0 && hasExplicitCreditLabel
                val leavesSingableLine = lines.indices.any { idx -> !creditFlags[idx] && idx !in runStart..runEnd }
                if (leavesSingableLine && (allCreditLike && hasExplicitCreditLabel || isShortCreditRun)) {
                    for (idx in runStart..runEnd) {
                        creditFlags[idx] = true
                    }
                }
            }
        }

        // Pass 3: Mid-song/outro credit runs without ttm:agent="other"
        // (covers line-timed credits in standard/enhanced/word LRC and un-tagged TTML credit blocks)
        if (hasWordTimedDoc || lines.any { !it.hasWordTiming }) {
            fun isStrictCreditBodyLine(line: LyricLine): Boolean {
                if (line.segments.any { it.hasRuby }) return false
                val trimmed = line.plainText.trim()
                if (trimmed.isEmpty() || trimmed.length > 80) return false
                val matchesExplicit = CREDIT_LABEL_REGEX.containsMatchIn(trimmed) ||
                    CREDIT_SECTION_BANNER_REGEX.matches(trimmed) ||
                    CREDIT_PLATFORM_REGEX.containsMatchIn(trimmed) ||
                    (!line.hasWordTiming && CREDIT_TIEIN_REGEX.containsMatchIn(trimmed))
                return matchesExplicit && (!line.hasWordTiming || line.durationMs <= 15_000L)
            }

            fun isGenericCreditKeyValueLine(line: LyricLine): Boolean {
                if (line.segments.any { it.hasRuby }) return false
                if (!line.translation.isNullOrBlank()) return false
                val trimmed = line.plainText.trim()
                if (trimmed.isEmpty() || trimmed.length > 80) return false
                if (line.hasWordTiming && (line.durationMs > 800L || line.segments.size > 1)) return false
                if (!line.hasWordTiming && line.durationMs > 4_000L) return false
                val colonIdx = trimmed.indexOfAny(charArrayOf('：', ':'))
                if (colonIdx !in 2..14) return false
                val prefix = trimmed.substring(0, colonIdx).trim()
                if (prefix.length < 2) return false
                if (prefix.any { it == '，' || it == ',' || it == '。' || it == '！' || it == '!' || it == '？' || it == '?' }) {
                    return false
                }
                return trimmed.substring(colonIdx + 1).trim().isNotEmpty()
            }

            fun isAdjacentHeaderLine(line: LyricLine): Boolean {
                if (line.segments.any { it.hasRuby }) return false
                if (!line.translation.isNullOrBlank()) return false
                val trimmed = line.plainText.trim()
                if (trimmed.isEmpty() || trimmed.length > 80) return false
                val isDashedBanner = isDashedTitleBanner(trimmed)
                return (isDashedBanner && line.durationMs <= 15_000L) ||
                    (CREDIT_TIEIN_REGEX.containsMatchIn(trimmed) && line.durationMs <= 4_000L) ||
                    (CREDIT_BRACKETED_TITLE_REGEX.matches(trimmed) && line.durationMs <= 2_500L)
            }

            var i = 0
            while (i < lines.size) {
                if (creditFlags[i] || !isStrictCreditBodyLine(lines[i])) {
                    i++
                    continue
                }
                var runStart = i
                var prevEndMs = lines[i].endMs
                while (i < lines.size && !creditFlags[i]) {
                    val line = lines[i]
                    val trimmed = line.plainText.trim()
                    val isDashedStart = i == runStart && line.segments.all { !it.hasRuby } &&
                        trimmed.length <= 80 && line.durationMs <= 15_000L &&
                        isDashedTitleBanner(trimmed)
                    val isContiguousKv = i > runStart &&
                        line.startMs - prevEndMs <= 500L &&
                        isGenericCreditKeyValueLine(line)
                    if (isStrictCreditBodyLine(line) || isDashedStart || isContiguousKv) {
                        prevEndMs = maxOf(prevEndMs, line.endMs)
                        i++
                    } else {
                        break
                    }
                }
                val runEnd = i - 1
                val coreRun = lines.subList(runStart, runEnd + 1)
                val hasExplicitCreditLabel = coreRun.any {
                    val trimmed = it.plainText.trim()
                    CREDIT_LABEL_REGEX.containsMatchIn(trimmed) || CREDIT_SECTION_BANNER_REGEX.matches(trimmed)
                }
                if (!hasExplicitCreditLabel) continue

                // Pull in any immediately preceding contiguous unknown key:value credit lines
                while (runStart > 0 && !creditFlags[runStart - 1]) {
                    val prev = lines[runStart - 1]
                    val nextStart = lines[runStart].startMs
                    if (nextStart - prev.endMs <= 500L && isGenericCreditKeyValueLine(prev)) {
                        runStart--
                    } else {
                        break
                    }
                }

                // Pull in up to 2 immediately preceding non-ruby title/tie-in header lines (e.g. 「セツナユメミシ」 or "Song - Artist")
                var pulled = 0
                while (pulled < 2 && runStart > 0 && !creditFlags[runStart - 1]) {
                    val prev = lines[runStart - 1]
                    val nextStart = lines[runStart].startMs
                    if (nextStart - prev.endMs <= 500L && isAdjacentHeaderLine(prev)) {
                        runStart--
                        pulled++
                    } else {
                        break
                    }
                }

                val leavesSingableLine = lines.indices.any { idx ->
                    !creditFlags[idx] && idx !in runStart..runEnd && (!hasWordTimedDoc || lines[idx].hasWordTiming)
                }
                if (leavesSingableLine) {
                    for (idx in runStart..runEnd) {
                        creditFlags[idx] = true
                    }
                }
            }
        }

        if (creditFlags.none { it }) return lines
        return lines.mapIndexed { idx, line ->
            if (creditFlags[idx]) toCreditLine(line) else line
        }
    }

    internal fun maybeSplitSinglePhraseSegments(
        segments: List<LyricSegment>,
        lineStartMs: Long,
        lineEndMs: Long,
        isWordTimingDoc: Boolean,
    ): List<LyricSegment> {
        if (!isWordTimingDoc || segments.size != 1) return segments
        val only = segments.first()
        if (only.isWhitespace || only.hasRuby || only.text.isBlank()) return segments

        val tokens = tokenizePhraseUnits(only.text)
        if (tokens.size <= 1) return segments

        val spanStart = only.startMs.coerceIn(lineStartMs, lineEndMs)
        val spanEnd = only.endMs.coerceAtLeast(spanStart + tokens.size.toLong())
        val totalDuration = (spanEnd - spanStart).coerceAtLeast(tokens.size.toLong())
        val totalWeight = tokens.sumOf { (text, isWs) -> if (isWs) 1 else text.length.coerceAtLeast(1) }
            .coerceAtLeast(1)
            .toDouble()

        var cursorMs = spanStart
        var weightAcc = 0
        return tokens.mapIndexed { idx, (text, isWs) ->
            val weight = if (isWs) 1 else text.length.coerceAtLeast(1)
            weightAcc += weight
            val segEnd = if (idx == tokens.lastIndex) {
                spanEnd
            } else {
                (spanStart + (totalDuration * (weightAcc / totalWeight)).toLong())
                    .coerceIn(cursorMs + 1L, spanEnd)
            }
            val seg = LyricSegment(
                text = text,
                startMs = cursorMs,
                endMs = segEnd.coerceAtLeast(cursorMs + 1L),
                ruby = null,
                rubyPosition = only.rubyPosition,
                isWhitespace = isWs,
            )
            cursorMs = segEnd
            seg
        }
    }

    private fun tokenizePhraseUnits(text: String): List<Pair<String, Boolean>> {
        val result = mutableListOf<Pair<String, Boolean>>()
        var i = 0
        val len = text.length
        while (i < len) {
            val ch = text[i]
            when {
                ch.isWhitespace() -> {
                    val start = i
                    while (i < len && text[i].isWhitespace()) i++
                    result.add(text.substring(start, i) to true)
                }
                ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch in '\u00C0'..'\u024F' -> {
                    val start = i
                    while (i < len) {
                        val c = text[i]
                        if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in '\u00C0'..'\u024F') {
                            i++
                        } else if ((c == '\'' || c == '\u2019' || c == '-') && i + 1 < len &&
                            (text[i + 1] in 'a'..'z' || text[i + 1] in 'A'..'Z' || text[i + 1] in '0'..'9')
                        ) {
                            i++
                        } else {
                            break
                        }
                    }
                    result.add(text.substring(start, i) to false)
                }
                else -> {
                    val cp = text.codePointAt(i)
                    val step = Character.charCount(cp)
                    result.add(text.substring(i, i + step) to false)
                    i += step
                }
            }
        }
        return result
    }

    private fun trimEdgeWhitespace(segments: List<LyricSegment>): List<LyricSegment> {
        if (segments.isEmpty()) return emptyList()
        var start = 0
        var end = segments.lastIndex
        while (start <= end && segments[start].isWhitespace) start++
        while (end >= start && segments[end].isWhitespace) end--
        if (start > end) return emptyList()
        return segments.subList(start, end + 1).toList()
    }

    private fun normalizeInlineWhitespace(raw: String): String {
        if (raw.isEmpty()) return ""
        return raw.replace(LINE_BREAK_REGEX, " ").replace(MULTI_SPACE_REGEX, " ")
    }

    private fun parseRubyPosition(raw: String?): RubyPosition {
        return when (raw?.trim()?.lowercase()) {
            "after", "under" -> RubyPosition.UNDER
            else -> RubyPosition.OVER
        }
    }

    private fun attrAny(element: Element, targetLocalName: String): String? {
        val attrs = element.attributes
        for (i in 0 until attrs.length) {
            val attr = attrs.item(i)
            val name = attr.localName ?: attr.nodeName.substringAfter(':')
            if (name.equals(targetLocalName, ignoreCase = true)) {
                return attr.nodeValue
            }
        }
        return null
    }

    private fun localName(element: Element): String {
        return (element.localName ?: element.tagName.substringAfter(':')).lowercase()
    }

    private fun firstChildElementByLocalName(parent: Element, target: String): Element? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i) as? Element ?: continue
            if (localName(child).equals(target, ignoreCase = true)) return child
        }
        return null
    }

    private fun childElementsByLocalName(parent: Element, target: String): List<Element> {
        val result = mutableListOf<Element>()
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i) as? Element ?: continue
            if (localName(child).equals(target, ignoreCase = true)) result.add(child)
        }
        return result
    }

    private fun nextElementSibling(element: Element): Element? {
        var cur: Node? = element.nextSibling
        while (cur != null) {
            if (cur.nodeType == Node.ELEMENT_NODE) return cur as Element
            if (cur.nodeType == Node.TEXT_NODE && !cur.nodeValue.isNullOrBlank()) return null
            cur = cur.nextSibling
        }
        return null
    }

    private fun hasElementChildren(element: Element): Boolean {
        val children = element.childNodes
        for (i in 0 until children.length) {
            if (children.item(i).nodeType == Node.ELEMENT_NODE) return true
        }
        return false
    }

    private fun extractPlainText(element: Element): String {
        return element.textContent?.replace(LINE_BREAK_REGEX, "")?.trim().orEmpty()
    }
}
