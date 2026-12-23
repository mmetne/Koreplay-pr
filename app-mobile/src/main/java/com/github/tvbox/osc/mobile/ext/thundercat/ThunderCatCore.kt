package com.github.tvbox.osc.mobile.ext.thundercat

import java.net.URI
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * ThunderCat 字幕源核心逻辑：从 drunkleee/Emby.Subtitle.ThunderCat（C#，MIT License，
 * Copyright (c) 2026 drunkleee，https://github.com/drunkleee/Emby.Subtitle.ThunderCat）
 * 的 Utils 移植到 Kotlin。查询构造、季集解析、标题相似度、匹配排名、语言归一化、
 * SubtitleCat HTML 解析和内容校验与原实现保持一致；针对 Koreplay 在线站源的适配点：
 *
 * - 没有本地媒体文件，CID 指纹匹配整段跳过（原 ThunderCidCalculator 需要本地文件）；
 * - 查询可带原名/年份做 fallback（原实现只有标题/文件名/季集）；
 * - 候选没有 SxxExx 标记时（如「绝命毒师1-1.ass」「第一季 01.srt」）用宽松集数
 *   解析兜底，排名低于带标准标记的候选，而不是直接拒绝；
 * - SubtitleCat 详情页按语言偏好顺序选下载链接（原实现按页面锚点顺序，
 *   简繁偏好无法生效）；
 * - 下载后做 charset 探测并转成 UTF-8 文本（原实现把原始 bytes 交给 Emby，
 *   迅雷源常见 GBK/Big5 编码，不转码在安卓上会乱码）。
 */

// ---------------------------------------------------------------- 季集解析

internal class EpisodeIdentity(val season: Int, val episode: Int) {
    val tag: String get() = "S%02dE%02d".format(season, episode)

    companion object {
        // 与原实现一致：S01E01 / s1e1 / S1_E1 / 1x01
        private val MARKER = Regex(
            """(?<![a-z0-9])(?:s([0-9]{1,2})[ ._-]*e|([0-9]{1,2})x)([0-9]{1,3})(?![0-9])""",
            RegexOption.IGNORE_CASE,
        )
        // 宽松标记（Koreplay 适配）：1-01、EP01、第01集
        private val DASH_MARKER = Regex("""(?<![0-9])([0-9]{1,2})-([0-9]{1,3})(?![0-9])""")
        private val EP_MARKER = Regex("""(?<![a-z0-9])ep?[ ._-]?([0-9]{1,3})(?![0-9])""", RegexOption.IGNORE_CASE)
        private val CN_MARKER = Regex("""第\s*([0-9]{1,3})\s*[集话期]""")
        private val CN_SEASON = Regex("""第\s*([0-9]{1,2}|[一二三四五六七八九十])\s*季""")
        private val NUMBER_TOKEN = Regex("""(?<![0-9])([0-9]{1,3})(?![0-9])""")
        private val CHINESE_NUMERALS = mapOf(
            '一' to 1, '二' to 2, '三' to 3, '四' to 4, '五' to 5,
            '六' to 6, '七' to 7, '八' to 8, '九' to 9, '十' to 10,
        )

        /** 返回季集与标记之前的剧名部分；解析不到返回 null */
        fun parse(title: String): Pair<EpisodeIdentity, String>? {
            val match = MARKER.find(title) ?: return null
            val season = (match.groupValues[1].ifEmpty { match.groupValues[2] }).toInt()
            val episode = match.groupValues[3].toInt()
            val series = title.substring(0, match.range.first).trim(' ', '.', '_', '-')
            return EpisodeIdentity(season, episode) to series
        }

        /**
         * 宽松解析：标准标记优先，其次 1-01 / 第01集 / EP01（季号未知时按 1）。
         * 只用于候选过滤，不用于构造查询。
         */
        fun parseLoose(title: String): EpisodeIdentity? {
            parse(title)?.let { return it.first }
            CN_SEASON.find(title)?.let { match ->
                // 「第一季1080P.01」：季号之后第一个独立数字 token 是集号（1080 这类画质不会误中）
                val rest = title.substring(match.range.last + 1)
                val episode = NUMBER_TOKEN.find(rest)?.groupValues?.get(1)?.toIntOrNull()
                if (episode != null) {
                    val seasonText = match.groupValues[1]
                    val season = seasonText.toIntOrNull()
                        ?: CHINESE_NUMERALS[seasonText.first()] ?: 1
                    return EpisodeIdentity(season, episode)
                }
            }
            DASH_MARKER.find(title)?.let {
                return EpisodeIdentity(it.groupValues[1].toInt(), it.groupValues[2].toInt())
            }
            CN_MARKER.find(title)?.let { return EpisodeIdentity(1, it.groupValues[1].toInt()) }
            EP_MARKER.find(title)?.let { return EpisodeIdentity(1, it.groupValues[1].toInt()) }
            return null
        }

        /** 宽松候选去掉集数标记和扩展名后的剧名部分，用于相似度匹配 */
        fun looseSeries(title: String): String {
            var text = title.substringBeforeLast('.', title)
            for (marker in listOf(CN_SEASON, DASH_MARKER, CN_MARKER, EP_MARKER)) {
                val match = marker.find(text) ?: continue
                text = text.substring(0, match.range.first)
                break
            }
            return text.trim(' ', '.', '_', '-', '《', '》', '[', ']', '(', ')')
        }

        /** 从集名里解析集号：「第12集」「12」「EP12」等 */
        fun episodeFromName(name: String?): Int? {
            val text = name?.trim().orEmpty()
            if (text.isEmpty()) return null
            parse(text)?.let { return it.first.episode }
            CN_MARKER.find(text)?.let { return it.groupValues[1].toInt() }
            EP_MARKER.find(text)?.let { return it.groupValues[1].toInt() }
            return text.toIntOrNull()?.takeIf { it in 0..999 }
        }

        fun seasonFromName(name: String?): Int? {
            val text = name?.trim().orEmpty()
            if (text.isEmpty()) return null
            parse(text)?.let { return it.first.season }
            Regex("""第\s*([0-9]{1,2})\s*季""").find(text)?.let { return it.groupValues[1].toInt() }
            Regex("""第\s*([一二三四五六七八九十])\s*季""").find(text)?.let {
                return CHINESE_NUMERALS[it.groupValues[1].first()]
            }
            return null
        }
    }
}

// ---------------------------------------------------------------- 编号提取

internal object MediaCodeExtractor {
    private val FC2 = Regex("""\bFC2[\s._-]*PPV[\s._-]*(\d{5,8})\b""", RegexOption.IGNORE_CASE)
    private val SEPARATED = Regex("""\b(\d*[A-Z]{2,10})[-_]+(\d{2,7})\b""", RegexOption.IGNORE_CASE)
    private val COMPACT = Regex("""\b([A-Z]{2,6})(\d{5,8})\b""", RegexOption.IGNORE_CASE)

    fun extract(title: String?): String? {
        if (title.isNullOrBlank()) return null
        FC2.find(title)?.let { return "FC2-PPV-" + it.groupValues[1] }
        SEPARATED.find(title)?.let {
            if (!isGenericEpisodePrefix(it.groupValues[1])) {
                return (it.groupValues[1] + "-" + it.groupValues[2]).uppercase()
            }
        }
        COMPACT.find(title)?.let {
            if (!isGenericEpisodePrefix(it.groupValues[1])) return it.value.uppercase()
        }
        return null
    }

    fun areEquivalent(first: String?, second: String?): Boolean {
        if (first.isNullOrBlank() || second.isNullOrBlank()) return false
        return removeSeparators(first).equals(removeSeparators(second), ignoreCase = true)
    }

    private fun removeSeparators(value: String) = value.replace("-", "").replace("_", "")

    private fun isGenericEpisodePrefix(prefix: String) =
        prefix.equals("EP", true) || prefix.equals("E", true) || prefix.equals("S", true)
}

// ---------------------------------------------------------------- 相似度

internal object Similarity {
    fun getTitleSimilarity(source: String, target: String): Double {
        val a = normalize(source)
        val b = normalize(target)
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        val tokenScore = jaccard(splitTokens(a), splitTokens(b))
        val gramScore = dice(buildNGrams(a), buildNGrams(b))
        return max(0.0, min(1.0, gramScore * 0.7 + tokenScore * 0.3))
    }

    fun areEquivalentTitles(source: String?, target: String?): Boolean {
        val a = normalize(source.orEmpty())
        return a.isNotEmpty() && a == normalize(target.orEmpty())
    }

    fun normalize(value: String): String {
        if (value.isBlank()) return ""
        val builder = StringBuilder(value.length)
        var previousWasSeparator = true
        for (character in value.lowercase()) {
            if (character.isLetterOrDigit()) {
                builder.append(character)
                previousWasSeparator = false
            } else if (!previousWasSeparator) {
                builder.append(' ')
                previousWasSeparator = true
            }
        }
        return builder.toString().trim()
    }

    private fun splitTokens(value: String): Set<String> =
        value.split(' ').filter { it.isNotEmpty() }.toSet()

    private fun buildNGrams(value: String): Set<String> {
        val compact = value.replace(" ", "")
        if (compact.isEmpty()) return emptySet()
        val size = if (compact.length < 3) 1 else 3
        val grams = HashSet<String>()
        for (index in 0..compact.length - size) grams.add(compact.substring(index, index + size))
        return grams
    }

    private fun jaccard(source: Set<String>, target: Set<String>): Double {
        if (source.isEmpty() || target.isEmpty()) return 0.0
        val intersection = source.intersect(target).size
        val union = source.size + target.size - intersection
        return if (union == 0) 0.0 else intersection.toDouble() / union
    }

    private fun dice(source: Set<String>, target: Set<String>): Double {
        if (source.isEmpty() || target.isEmpty()) return 0.0
        val intersection = source.intersect(target).size
        return 2.0 * intersection / (source.size + target.size)
    }
}

// ---------------------------------------------------------------- 匹配排名

internal enum class SearchMatchKind { Weak, Title, ExactTitle, MediaCode, Cid }

internal class SearchMatch(
    val kind: SearchMatchKind,
    val similarity: Double,
    val rank: Long,
    val isEligible: Boolean,
    val hasIdentifierConflict: Boolean,
)

internal object SearchResultMatcher {
    private const val TITLE_SIMILARITY_THRESHOLD = 0.55
    private const val CODE_AWARE_TITLE_SIMILARITY_THRESHOLD = 0.65

    fun evaluate(queryTitle: String?, candidateTitle: String?, queryCode: String?, cidMatch: Boolean): SearchMatch {
        val similarity = Similarity.getTitleSimilarity(queryTitle.orEmpty(), candidateTitle.orEmpty())
        val similarityRank = (similarity * 10000).roundToLong()
        if (cidMatch) return eligible(SearchMatchKind.Cid, similarity, 1_000_000L + similarityRank)

        val normalizedQueryCode = MediaCodeExtractor.extract(queryCode) ?: queryCode?.trim()
        val candidateCode = MediaCodeExtractor.extract(candidateTitle)
        if (!normalizedQueryCode.isNullOrBlank() && !candidateCode.isNullOrBlank()) {
            return if (MediaCodeExtractor.areEquivalent(normalizedQueryCode, candidateCode)) {
                eligible(SearchMatchKind.MediaCode, similarity, 800_000L + similarityRank)
            } else {
                SearchMatch(SearchMatchKind.Weak, similarity, -1L, isEligible = false, hasIdentifierConflict = true)
            }
        }
        if (Similarity.areEquivalentTitles(queryTitle, candidateTitle)) {
            return eligible(SearchMatchKind.ExactTitle, similarity, 600_000L + similarityRank)
        }
        val threshold = if (normalizedQueryCode.isNullOrBlank()) {
            TITLE_SIMILARITY_THRESHOLD
        } else {
            CODE_AWARE_TITLE_SIMILARITY_THRESHOLD
        }
        if (similarity >= threshold) {
            return eligible(SearchMatchKind.Title, similarity, 300_000L + similarityRank)
        }
        return SearchMatch(SearchMatchKind.Weak, similarity, similarityRank, isEligible = false, hasIdentifierConflict = false)
    }

    fun isSufficientForQuery(query: String?, queryCode: String?, match: SearchMatch): Boolean {
        if (!match.isEligible) return false
        val required = if (!queryCode.isNullOrBlank() && query.equals(queryCode, ignoreCase = true)) {
            SearchMatchKind.MediaCode
        } else {
            SearchMatchKind.Title
        }
        return match.kind >= required
    }

    fun formatDisplayName(name: String, kind: SearchMatchKind): String {
        val prefix = when (kind) {
            SearchMatchKind.Cid -> "[CID] "
            SearchMatchKind.MediaCode -> "[ID] "
            SearchMatchKind.ExactTitle -> "[TITLE] "
            else -> ""
        }
        return prefix + name
    }

    private fun eligible(kind: SearchMatchKind, similarity: Double, rank: Long) =
        SearchMatch(kind, similarity, rank, isEligible = true, hasIdentifierConflict = false)
}

// ---------------------------------------------------------------- 查询构造

internal class SearchQueryPlan(
    val rankingTitle: String,
    val mediaCode: String?,
    val queries: List<String>,
    private val episode: EpisodeIdentity? = null,
    private val alternateSeries: String? = null,
) {
    fun evaluate(candidateTitle: String): SearchMatch {
        if (episode == null) {
            var match = SearchResultMatcher.evaluate(rankingTitle, candidateTitle, mediaCode, cidMatch = false)
            if (!alternateSeries.isNullOrEmpty()) {
                val alternate = SearchResultMatcher.evaluate(alternateSeries, candidateTitle, null, cidMatch = false)
                if (alternate.rank > match.rank) match = alternate
            }
            return match
        }
        val parsed = EpisodeIdentity.parse(candidateTitle)
        if (parsed != null) {
            if (parsed.first.tag != episode.tag) {
                return SearchMatch(SearchMatchKind.Weak, 0.0, -1L, isEligible = false, hasIdentifierConflict = true)
            }
            // 剧名与集数分开比，避免同集数不同剧误配（与原实现一致）
            var match = SearchResultMatcher.evaluate(rankingTitle, parsed.second, null, cidMatch = false)
            if (!alternateSeries.isNullOrEmpty()) {
                val alternate = SearchResultMatcher.evaluate(alternateSeries, parsed.second, null, cidMatch = false)
                if (alternate.rank > match.rank) match = alternate
            }
            return match
        }
        // Koreplay 适配：没有 SxxExx 标记的候选（「绝命毒师1-1.ass」等）宽松解析集数，
        // 集数对上且剧名相似才可用，排名压到带标准标记的候选之后。
        val loose = EpisodeIdentity.parseLoose(candidateTitle)
            ?: return SearchMatch(SearchMatchKind.Weak, 0.0, 0L, isEligible = false, hasIdentifierConflict = false)
        if (loose.episode != episode.episode || (loose.season != episode.season && episode.season != 1)) {
            return SearchMatch(SearchMatchKind.Weak, 0.0, -1L, isEligible = false, hasIdentifierConflict = true)
        }
        val series = EpisodeIdentity.looseSeries(candidateTitle)
        var match = SearchResultMatcher.evaluate(rankingTitle, series, null, cidMatch = false)
        if (!alternateSeries.isNullOrEmpty()) {
            val alternate = SearchResultMatcher.evaluate(alternateSeries, series, null, cidMatch = false)
            if (alternate.rank > match.rank) match = alternate
        }
        if (!match.isEligible) return match
        return SearchMatch(match.kind, match.similarity, match.rank - 100_000L, isEligible = true, hasIdentifierConflict = false)
    }
}

internal object SearchQueryBuilder {
    private const val MAXIMUM_QUERY_LENGTH = 240

    /**
     * 由播放上下文构造查询。剧集："{剧名} SxxExx" → "{原名} SxxExx"；
     * 电影：编号 → "{片名} {年份}" → 片名 → "{原名} {年份}" → 原名。
     */
    fun create(
        title: String,
        alternateTitle: String?,
        year: Int?,
        season: Int?,
        episode: Int?,
    ): SearchQueryPlan {
        val series = normalizeQuery(title)
        val alternate = normalizeQuery(alternateTitle)
        if (episode != null && episode in 0..999 && series.isNotEmpty()) {
            val identity = EpisodeIdentity((season ?: 1).coerceIn(0, 99), episode)
            val queries = ArrayList<String>(2)
            val suffix = " " + identity.tag
            addDistinct(queries, limitLength(series, MAXIMUM_QUERY_LENGTH - suffix.length) + suffix)
            if (alternate.isNotEmpty() && !Similarity.areEquivalentTitles(series, alternate)) {
                addDistinct(queries, limitLength(alternate, MAXIMUM_QUERY_LENGTH - suffix.length) + suffix)
            }
            return SearchQueryPlan(
                rankingTitle = series,
                mediaCode = null,
                queries = queries,
                episode = identity,
                alternateSeries = alternate.ifEmpty { null },
            )
        }
        val rankingTitle = series.ifEmpty { alternate }
        val mediaCode = MediaCodeExtractor.extract(rankingTitle)
        val queries = ArrayList<String>(4)
        addDistinct(queries, mediaCode)
        if (year != null && year in 1900..2100 && rankingTitle.isNotEmpty()) {
            addDistinct(queries, "$rankingTitle $year")
        }
        addDistinct(queries, rankingTitle)
        if (alternate.isNotEmpty() && !Similarity.areEquivalentTitles(rankingTitle, alternate)) {
            if (year != null && year in 1900..2100) addDistinct(queries, "$alternate $year")
            addDistinct(queries, alternate)
        }
        return SearchQueryPlan(
            rankingTitle = rankingTitle,
            mediaCode = mediaCode,
            queries = queries,
            alternateSeries = alternate.ifEmpty { null },
        )
    }

    private fun addDistinct(queries: MutableList<String>, value: String?) {
        val query = normalizeQuery(value)
        if (query.isEmpty()) return
        if (queries.any { it.equals(query, ignoreCase = true) }) return
        queries.add(query)
    }

    private fun normalizeQuery(value: String?): String {
        if (value.isNullOrBlank()) return ""
        return limitLength(value.trim())
    }

    private fun limitLength(value: String, limit: Int = MAXIMUM_QUERY_LENGTH): String {
        if (value.length <= limit) return value
        var limited = value.substring(0, limit)
        if (limited.isNotEmpty() && limited.last().isHighSurrogate()) {
            limited = limited.dropLast(1)
        }
        return limited.trimEnd()
    }
}

// ---------------------------------------------------------------- 语言

internal object LanguageNormalizer {
    /** 归一化为三字母码（与原实现一致；简繁统一 chi） */
    fun normalize(language: String?): String {
        if (language.isNullOrBlank()) return "chi"
        val value = language.trim()
        return when (value.lowercase()) {
            "zh", "zh-cn", "zh-tw", "zh-hk", "zh-hans", "zh-hant", "zho", "chi", "chs", "cht",
            "简体", "繁体", "中文" -> "chi"
            "en", "eng", "英语", "英文", "english" -> "eng"
            "es", "spa" -> "spa"
            "fr", "fra", "fre" -> "fre"
            "de", "deu", "ger" -> "ger"
            "it", "ita" -> "ita"
            "pt", "por" -> "por"
            "ja", "jpn", "日语", "日文", "japanese" -> "jpn"
            "ko", "kor", "韩语", "韩文", "korean" -> "kor"
            "ru", "rus" -> "rus"
            else -> value
        }
    }

    /** 三字母码 / 上报标签 → 展示用 BCP 47（中文按上报标签区分简繁） */
    fun toBcp47(language: String?, reportedLabel: String? = null): String {
        val label = reportedLabel.orEmpty()
        return when (normalize(language)) {
            "chi" -> when {
                label.contains("繁") || language?.contains("tw", true) == true ||
                    language?.contains("hk", true) == true || language?.contains("hant", true) == true -> "zh-TW"
                else -> "zh-CN"
            }
            "eng" -> "en"
            "spa" -> "es"
            "fre" -> "fr"
            "ger" -> "de"
            "ita" -> "it"
            "por" -> "pt"
            "jpn" -> "ja"
            "kor" -> "ko"
            "rus" -> "ru"
            else -> language?.trim().orEmpty()
        }
    }

    fun displayName(bcp47: String): String = when (bcp47.lowercase()) {
        "zh-cn", "zh-hans" -> "简体中文"
        "zh-tw", "zh-hk", "zh-hant" -> "繁体中文"
        "en" -> "英文"
        "ja" -> "日文"
        "ko" -> "韩文"
        "es" -> "西班牙文"
        "fr" -> "法文"
        "de" -> "德文"
        "it" -> "意大利文"
        "pt" -> "葡萄牙文"
        "ru" -> "俄文"
        else -> bcp47
    }

    /** SubtitleCat 详情页 download_<lang> 后缀的偏好顺序（简繁分开排，见文件头说明） */
    fun subtitleCatCandidates(language: String?): List<String> {
        val requested = if (language.isNullOrBlank()) "zh-CN" else language.trim()
        val list = when {
            requested.equals("zh-TW", true) || requested.equals("zh-HK", true) ||
                requested.equals("zh-Hant", true) ->
                listOf(requested, "zh-TW", "zh-Hant", "zh-HK", "zh-CN", "zh-Hans", "zho", "chi", "zh")
            normalize(requested) == "chi" ->
                listOf(requested, "zh-CN", "zh-Hans", "zh-TW", "zh-Hant", "zh-HK", "zho", "chi", "zh")
            normalize(requested) == "eng" -> listOf(requested, "en", "eng")
            normalize(requested) == "spa" -> listOf(requested, "es", "spa")
            normalize(requested) == "fre" -> listOf(requested, "fr", "fra", "fre")
            normalize(requested) == "ger" -> listOf(requested, "de", "deu", "ger")
            normalize(requested) == "ita" -> listOf(requested, "it", "ita")
            normalize(requested) == "por" -> listOf(requested, "pt", "por")
            normalize(requested) == "jpn" -> listOf(requested, "ja", "jpn")
            normalize(requested) == "kor" -> listOf(requested, "ko", "kor")
            normalize(requested) == "rus" -> listOf(requested, "ru", "rus")
            else -> listOf(requested)
        }
        return list.distinctBy { it.lowercase() }
    }

    fun reportsRequestedLanguage(requestedLanguage: String?, reportedLanguages: List<String>?): Boolean {
        val requested = normalize(requestedLanguage)
        if (reportedLanguages == null) return false
        return reportedLanguages.any { label ->
            reportedCandidates(label).any { it.equals(requested, ignoreCase = true) }
        }
    }

    /** 上报语言里挑一个展示：命中请求语言优先，否则第一个可识别的，都没有则用请求语言 */
    fun resolveReportedLanguage(requestedLanguage: String?, reportedLanguages: List<String>?): String {
        val requested = normalize(requestedLanguage)
        var firstRecognized: String? = null
        if (reportedLanguages != null) {
            for (label in reportedLanguages) {
                for (candidate in reportedCandidates(label)) {
                    if (candidate.equals(requested, ignoreCase = true)) return requested
                    if (firstRecognized == null) firstRecognized = candidate
                }
            }
        }
        return firstRecognized ?: requested
    }

    private fun reportedCandidates(language: String?): List<String> {
        if (language.isNullOrBlank()) return emptyList()
        val value = language.trim()
        if (value.equals("默认", true) || value.equals("未知语言", true) ||
            value.equals("SubtitleHandler", true)
        ) {
            return emptyList()
        }
        val candidates = ArrayList<String>(2)
        if (value.contains("简体") || value.contains("繁体") || value.contains("中文") ||
            value.contains("Chinese", true)
        ) {
            candidates.add("chi")
        }
        if (value.contains("英语") || value.contains("英文") || value.contains("English", true)) {
            candidates.add("eng")
        }
        if (value.contains("日语") || value.contains("日文") || value.contains("Japanese", true)) {
            candidates.add("jpn")
        }
        if (value.contains("韩语") || value.contains("韩文") || value.contains("Korean", true)) {
            candidates.add("kor")
        }
        if (candidates.isEmpty()) {
            val normalized = normalize(value)
            if (normalized.lowercase() in KNOWN) candidates.add(normalized)
        }
        return candidates
    }

    private val KNOWN = setOf("chi", "eng", "spa", "fre", "ger", "ita", "por", "jpn", "kor", "rus")
}

// ---------------------------------------------------------------- 格式与内容校验

internal object SubtitleFormat {
    private val SUPPORTED = setOf("srt", "ass", "ssa", "vtt")

    fun normalize(format: String?, urlPath: String? = null): String? {
        var candidate = format
        if (candidate.isNullOrBlank() && urlPath != null) {
            candidate = urlPath.substringAfterLast('.', "")
        }
        if (candidate.isNullOrBlank()) return null
        val normalized = candidate.trim().trimStart('.').lowercase()
        return normalized.takeIf { it in SUPPORTED }
    }
}

internal object SubtitleContentValidator {
    private val ARCHIVE_SIGNATURES = listOf(
        byteArrayOf(0x50, 0x4B, 0x03, 0x04), // ZIP
        byteArrayOf(0x52, 0x61, 0x72, 0x21), // Rar!
        byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte()), // 7z
        byteArrayOf(0x1F, 0x8B.toByte()), // gzip
    )

    /** 拒绝压缩包伪装和 HTML/JSON 错误页（与原实现一致） */
    fun isSupportedText(bytes: ByteArray?): Boolean {
        if (bytes == null || bytes.isEmpty()) return false
        for (signature in ARCHIVE_SIGNATURES) {
            if (startsWith(bytes, signature)) return false
        }
        val text = decodePrefix(bytes, 4096).trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        if (text.isEmpty()) return false
        val lower = text.lowercase()
        if (lower.startsWith("<!doctype html") || lower.startsWith("<html") ||
            lower.startsWith("<head") || lower.startsWith("<body") ||
            lower.startsWith("<?xml") || lower.startsWith("<!--") ||
            lower.startsWith("<script") || looksLikeJson(text)
        ) {
            return false
        }
        return hasAcceptableControlRatio(text)
    }

    private fun looksLikeJson(text: String): Boolean {
        if (text[0] != '{' && text[0] != '[') return false
        var index = 1
        while (index < text.length && text[index].isWhitespace()) index++
        return index < text.length && (text[index] == '"' ||
            (if (text[0] == '[') text[index] == '{' || text[index] == ']' else text[index] == '}'))
    }

    private fun decodePrefix(bytes: ByteArray, maxBytes: Int): String {
        var count = min(bytes.size, maxBytes)
        if (count >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            count -= count % 2
            return String(bytes, 0, count, StandardCharsets.UTF_16LE)
        }
        if (count >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            count -= count % 2
            return String(bytes, 0, count, StandardCharsets.UTF_16BE)
        }
        return String(bytes, 0, count, StandardCharsets.UTF_8)
    }

    private fun hasAcceptableControlRatio(text: String): Boolean {
        var controls = 0
        for (character in text) {
            if (character.isISOControl() && character != '\r' && character != '\n' && character != '\t') {
                controls++
            }
        }
        return controls * 100 <= text.length
    }

    private fun startsWith(bytes: ByteArray, prefix: ByteArray): Boolean {
        if (bytes.size < prefix.size) return false
        for (index in prefix.indices) if (bytes[index] != prefix[index]) return false
        return true
    }
}

// ---------------------------------------------------------------- 编码解码（Koreplay 新增）

internal object SubtitleTextDecoder {
    /**
     * 把下载到的字幕 bytes 解成文本：BOM 优先，严格 UTF-8 次之，
     * 否则按语言提示在 GB18030 / Big5 间选（迅雷源简体多为 GBK、繁体多为 Big5），
     * 无提示时比较两种解码的替换字符数。
     */
    fun decode(bytes: ByteArray, languageHint: String? = null): String {
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, StandardCharsets.UTF_16LE).trimStart('\uFEFF')
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, StandardCharsets.UTF_16BE).trimStart('\uFEFF')
        }
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
        }
        decodeStrict(bytes, StandardCharsets.UTF_8)?.let { return it }
        val hint = languageHint.orEmpty()
        val traditional = hint.contains("繁") || hint.contains("tw", true) ||
            hint.contains("hk", true) || hint.contains("hant", true) || hint.contains("big5", true)
        val gb = decodeWith(bytes, charsetOrNull("GB18030"))
        val big5 = decodeWith(bytes, charsetOrNull("Big5"))
        return when {
            gb == null -> big5 ?: String(bytes, StandardCharsets.UTF_8)
            big5 == null -> gb
            traditional -> big5
            hint.contains("简") || hint.contains("cn", true) || hint.contains("hans", true) -> gb
            else -> if (replacementCount(big5) < replacementCount(gb)) big5 else gb
        }
    }

    private fun charsetOrNull(name: String): Charset? = runCatching { Charset.forName(name) }.getOrNull()

    private fun decodeWith(bytes: ByteArray, charset: Charset?): String? =
        charset?.let { String(bytes, it) }

    private fun decodeStrict(bytes: ByteArray, charset: Charset): String? = runCatching {
        charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    }.getOrNull()

    private fun replacementCount(text: String): Int = text.count { it == '\uFFFD' }
}

// ---------------------------------------------------------------- SubtitleCat HTML

internal class SubtitleCatSearchItem(val detailUrl: String, val title: String)

internal class SubtitleCatDownloadLink(val url: String, val languageSuffix: String)

internal object SubtitleCatHtmlParser {
    private val ANCHOR = Regex("""<a\b([^>]*)>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val ATTRIBUTE = Regex("""([A-Za-z_:][A-Za-z0-9_:.-]*)\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE)
    private val TAG = Regex("""<[^>]+>""", RegexOption.DOT_MATCHES_ALL)

    fun parseSearchResults(html: String, baseUrl: String, maxResults: Int): List<SubtitleCatSearchItem> {
        if (html.isEmpty() || maxResults <= 0) return emptyList()
        val results = ArrayList<SubtitleCatSearchItem>()
        val seen = HashSet<String>()
        for (anchor in ANCHOR.findAll(html)) {
            val attributes = parseAttributes(anchor.groupValues[1])
            val href = attributes["href"] ?: continue
            if (href.startsWith("#")) continue
            val detailUrl = resolveUrl(baseUrl, htmlDecode(href)) ?: continue
            val path = runCatching { URI(detailUrl).path }.getOrNull().orEmpty()
            if (!path.contains("/subs/", ignoreCase = true)) continue
            val title = htmlDecode(TAG.replace(anchor.groupValues[2], "")).trim()
            if (title.isEmpty() || !seen.add(detailUrl.lowercase())) continue
            results.add(SubtitleCatSearchItem(detailUrl, title))
            if (results.size >= maxResults) break
        }
        return results
    }

    /** 详情页全部 download_<lang> 链接 */
    fun findDownloadLinks(html: String, baseUrl: String): List<SubtitleCatDownloadLink> {
        if (html.isEmpty()) return emptyList()
        val links = ArrayList<SubtitleCatDownloadLink>()
        for (anchor in ANCHOR.findAll(html)) {
            val attributes = parseAttributes(anchor.groupValues[1])
            val id = attributes["id"] ?: continue
            val href = attributes["href"] ?: continue
            if (!id.startsWith("download_", ignoreCase = true)) continue
            val url = resolveUrl(baseUrl, htmlDecode(href)) ?: continue
            links.add(SubtitleCatDownloadLink(url, id.substring("download_".length)))
        }
        return links
    }

    /** 按语言偏好顺序选下载链接（原实现按页面顺序，这里有意改，见文件头） */
    fun selectDownloadLink(html: String, baseUrl: String, language: String?): SubtitleCatDownloadLink? {
        val links = findDownloadLinks(html, baseUrl)
        if (links.isEmpty()) return null
        for (preferred in LanguageNormalizer.subtitleCatCandidates(language)) {
            links.firstOrNull { it.languageSuffix.equals(preferred, ignoreCase = true) }?.let { return it }
        }
        return null
    }

    private fun parseAttributes(attributes: String): Map<String, String> {
        val result = HashMap<String, String>()
        for (match in ATTRIBUTE.findAll(attributes)) {
            val value = match.groupValues[2].ifEmpty { match.groupValues[3] }
            result[match.groupValues[1].lowercase()] = value
        }
        return result
    }

    internal fun htmlDecode(text: String): String {
        if (!text.contains('&')) return text
        var result = text
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
        result = Regex("""&#x([0-9a-fA-F]+);""").replace(result) {
            it.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: it.value
        }
        result = Regex("""&#([0-9]+);""").replace(result) {
            it.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: it.value
        }
        return result.replace("&amp;", "&")
    }

    /** 相对 URL 解析；href 里常有未编码空格，先 percent-encode 再解析 */
    internal fun resolveUrl(baseUrl: String, href: String): String? = runCatching {
        val cleaned = href.trim().replace(" ", "%20")
        URI(baseUrl).resolve(cleaned).toString()
    }.getOrNull()

    /** RFC 3986 percent-encoding，空格为 %20（与 .NET Uri.EscapeDataString 一致） */
    internal fun percentEncode(value: String): String {
        val builder = StringBuilder()
        for (byte in value.toByteArray(StandardCharsets.UTF_8)) {
            val c = byte.toInt().toChar()
            if (c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' ||
                c == '-' || c == '_' || c == '.' || c == '~'
            ) {
                builder.append(c)
            } else {
                builder.append('%').append("%02X".format(byte.toInt() and 0xFF))
            }
        }
        return builder.toString()
    }
}
