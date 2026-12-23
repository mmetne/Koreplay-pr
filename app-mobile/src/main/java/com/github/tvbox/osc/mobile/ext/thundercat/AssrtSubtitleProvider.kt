package com.github.tvbox.osc.mobile.ext.thundercat

import android.util.Log
import com.github.tvbox.osc.mobile.extension.SubtitleCandidate
import com.github.tvbox.osc.mobile.extension.SubtitleDownload
import com.github.tvbox.osc.mobile.extension.SubtitleProvider
import com.github.tvbox.osc.mobile.extension.SubtitleSearchContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * 伪射手（assrt.net）字幕源：ThunderCat 插件的第三个字幕源，与迅雷 / SubtitleCat 一起出现在
 * 播放页「在线字幕」候选里。
 *
 * - 搜索：GET https://api.assrt.net/v1/sub/search?token=…&q=片名&cnt=15
 * - 下载：GET /v1/sub/detail?token=…&id=字幕ID → filelist 里挑文本字幕直链 → 拉 bytes → 解码为文本
 * - 验证：GET /v1/user/quota?token=…（设置页保存 Token 前先验证）
 *
 * Token 由用户在 设置 → 播放 → ThunderCat 字幕 里填写，只存本机 SharedPreferences。
 * 未填 Token 或关闭开关时本源直接返回空，不影响迅雷与 SubtitleCat。
 */
internal class AssrtSubtitleProvider : SubtitleProvider {
    override val id: String = "assrt"
    override val label: String = "伪射手"

    private class DownloadInfo(
        val subtitleId: Long,
        val title: String,
        /** 请求时选的语言（BCP 47），下载时用来挑简繁/语种文件并做编码提示 */
        val language: String,
    )

    private class Ranked(
        val candidate: SubtitleCandidate,
        val rank: Long,
        val languageMatch: Boolean,
        val chinese: Boolean,
    )

    private val downloads = LinkedHashMap<String, DownloadInfo>()

    private val apiClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .build()
    }

    override suspend fun search(context: SubtitleSearchContext): List<SubtitleCandidate> = withContext(Dispatchers.IO) {
        if (!ThunderCatSettings.enableAssrt) return@withContext emptyList()
        val token = ThunderCatSettings.assrtToken
        if (token.isEmpty()) return@withContext emptyList()
        val plan = SearchQueryBuilder.create(
            title = context.title,
            alternateTitle = context.alternateTitle,
            year = context.year,
            season = context.season,
            episode = context.episode,
        )
        if (plan.queries.isEmpty()) return@withContext emptyList()
        val hasEpisode = context.episode != null && plan.rankingTitle.isNotEmpty()
        val queries = searchQueries(context, plan)
        if (queries.isEmpty()) return@withContext emptyList()

        val found = LinkedHashMap<String, Ranked>()
        for ((index, query) in queries.withIndex()) {
            val items = try {
                fetchSearch(token, query)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // 首条查询失败就直接抛出，后续兜底查询只在已有结果时放弃继续
                if (found.isEmpty()) throw error else break
            }
            var strictAdded = 0
            for (item in items) {
                val id = item.optLong("id", 0L)
                if (id <= 0L) continue
                val rawTitle = item.optString("native_name").trim()
                    .ifBlank { item.optString("videoname").trim() }
                    .ifBlank { "字幕 #$id" }
                val labels = languageLabels(item)
                val resolved = resolveLanguage(context.language, labels)
                val strict = plan.evaluate(rawTitle)
                var match = strict
                var weak = false
                if (!strict.isEligible) {
                    // 剧集兜底：伪射手部分字幕标题不带 SxxExx（如「绝命毒师 第一季 中英字幕」），
                    // 只有剧名相似且集数未被明确排除时才收，排名压低并在详情里标注。
                    if (!hasEpisode) continue
                    val series = seriesPartOf(rawTitle)
                    val loose = SearchResultMatcher.evaluate(plan.rankingTitle, series, plan.mediaCode, cidMatch = false)
                    if (!loose.isEligible) continue
                    match = SearchMatch(
                        kind = loose.kind,
                        similarity = loose.similarity,
                        rank = loose.rank - 200_000L,
                        isEligible = true,
                        hasIdentifierConflict = loose.hasIdentifierConflict,
                    )
                    weak = true
                } else {
                    strictAdded++
                }
                val detailParts = ArrayList<String>(3)
                if (weak) detailParts += "集数可能不符"
                val desc = labels.joinToString(" / ")
                if (desc.isNotEmpty()) detailParts += desc
                val releaseSite = item.optString("release_site").trim()
                if (releaseSite.isNotEmpty()) detailParts += releaseSite
                val format = SubtitleFormat.normalize(item.optString("subtype").trim()) ?: "srt"
                val ranked = Ranked(
                    candidate = SubtitleCandidate(
                        id = registerDownload(DownloadInfo(id, rawTitle, context.language)),
                        title = rawTitle,
                        sourceLabel = label,
                        language = resolved.first,
                        format = format,
                        detail = detailParts.joinToString(" · "),
                    ),
                    rank = match.rank,
                    languageMatch = resolved.second,
                    chinese = resolved.third,
                )
                val key = id.toString()
                val existing = found[key]
                if (existing == null || ranked.rank > existing.rank) found[key] = ranked
            }
            // 已经严格命中本集/本片就不再发兜底查询，省 assrt 每分钟配额
            if (strictAdded > 0 || index >= MAX_QUERIES - 1) break
        }
        found.values
            .sortedWith(
                compareByDescending<Ranked> { it.rank }
                    .thenByDescending { it.languageMatch }
                    .thenByDescending { it.chinese }
                    .thenBy { it.candidate.title.lowercase() },
            )
            .take(RESULT_LIMIT)
            .map { it.candidate }
    }

    override suspend fun download(candidate: SubtitleCandidate): SubtitleDownload? = withContext(Dispatchers.IO) {
        val info = synchronized(downloads) { downloads[candidate.id] } ?: return@withContext null
        try {
            downloadAssrt(info)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "伪射手字幕下载失败：${error.javaClass.simpleName} ${error.message}")
            null
        }
    }

    /** 设置页用：验证 Token 并返回当前配额说明 */
    suspend fun checkToken(rawToken: String): String = withContext(Dispatchers.IO) {
        val value = rawToken.trim()
        if (value.isEmpty()) throw IllegalArgumentException("请先填写 API Token")
        val json = apiGet("user/quota", value)
        val quota = json.optJSONObject("user")?.optInt("quota", -1) ?: -1
        if (quota >= 0) "连接成功，当前配额 $quota 次/分钟" else "连接成功"
    }

    // ------------------------------------------------------------ 搜索

    /**
     * 查询候选：先纯片名（伪射手按标题检索召回最全，年份/季集在本地过滤），
     * 再原名；带 SxxExx / 年份的形式放最后兜底。最多发 [MAX_QUERIES] 条。
     */
    private fun searchQueries(context: SubtitleSearchContext, plan: SearchQueryPlan): List<String> {
        val queries = ArrayList<String>(MAX_QUERIES)
        fun add(value: String?) {
            val text = value?.trim().orEmpty()
            if (text.length < 2) return
            if (queries.any { it.equals(text, ignoreCase = true) }) return
            queries += text
        }
        add(plan.rankingTitle)
        if (plan.rankingTitle.length < 2) {
            add(listOf(plan.rankingTitle, context.episodeName.orEmpty()).joinToString(" ").trim())
        }
        add(context.alternateTitle)
        plan.queries.forEach { add(it) }
        return queries.take(MAX_QUERIES)
    }

    private fun fetchSearch(token: String, query: String): List<JSONObject> {
        val json = apiGet(
            "sub/search",
            token,
            mapOf("q" to query, "cnt" to MAX_RESULTS.toString(), "pos" to "0"),
        )
        return json.optJSONObject("sub")?.objects("subs").orEmpty()
    }

    // ------------------------------------------------------------ 下载

    private fun downloadAssrt(info: DownloadInfo): SubtitleDownload? {
        val token = ThunderCatSettings.assrtToken
        if (token.isEmpty()) return null
        val json = apiGet("sub/detail", token, mapOf("id" to info.subtitleId.toString()))
        val subs = json.optJSONObject("sub")?.objects("subs").orEmpty()
        val detail = subs.firstOrNull { it.optLong("id", -1L) == info.subtitleId }
            ?: subs.firstOrNull()
            ?: return null

        // 压缩包内每个字幕文件在 filelist 里直接给下载地址；顶层 url 兜底单文件字幕
        val files = ArrayList<Pair<String, String>>()
        detail.optJSONArray("filelist")?.let { list ->
            for (i in 0 until list.length()) {
                val file = list.optJSONObject(i) ?: continue
                val name = file.optString("f").ifBlank { file.optString("filename") }.trim()
                val url = file.optString("url").trim()
                if (url.isNotEmpty()) files += name to url
            }
        }
        if (files.isEmpty()) {
            val topUrl = detail.optString("url").trim()
            if (topUrl.isNotEmpty()) files += detail.optString("filename").trim() to topUrl
        }
        if (files.isEmpty()) return null

        val best = files.mapNotNull { (name, rawUrl) ->
            val raw = name.ifBlank { fileNameFromUrl(rawUrl) }
            val normalized = normalizeSubtitleName(raw) ?: return@mapNotNull null
            val url = if (rawUrl.startsWith("//")) "https:$rawUrl" else rawUrl
            val score = languageScore(normalized, info.language) + formatRank(normalized)
            Triple(score, normalized, url)
        }.minByOrNull { it.first } ?: return null

        val format = SubtitleFormat.normalize(null, best.second) ?: "srt"
        val bytes = fetchBytes(best.third)
        if (!SubtitleContentValidator.isSupportedText(bytes)) return null
        // 语言 + 文件名一起给编码提示：伪射手简体多为 GBK、繁体多为 Big5
        val content = SubtitleTextDecoder.decode(bytes, info.language + " " + best.second)
        if (content.isBlank()) return null
        return SubtitleDownload(
            content = content,
            format = format,
            language = info.language,
            fileName = info.title,
        )
    }

    private fun fetchBytes(url: String): ByteArray {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", ASSRT_UA)
            .header("Referer", "https://assrt.net/")
            .header("Accept", "*/*")
            .get()
            .build()
        downloadClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("assrt 文件 HTTP ${response.code()}")
            val body = response.body() ?: throw IOException("assrt 文件响应为空")
            val declared = body.contentLength()
            if (declared > MAX_DOWNLOAD_BYTES) throw IOException("字幕文件超过大小上限")
            body.byteStream().use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_DOWNLOAD_BYTES) throw IOException("字幕文件超过大小上限")
                    out.write(buffer, 0, read)
                }
                return out.toByteArray()
            }
        }
    }

    // ------------------------------------------------------------ 解析工具

    private fun apiGet(path: String, token: String, params: Map<String, String> = emptyMap()): JSONObject {
        val base = HttpUrl.parse("$ASSRT_API_BASE/$path") ?: throw IOException("assrt 接口地址不合法")
        val url = base.newBuilder()
            .addQueryParameter("token", token)
            .apply { params.forEach { (key, value) -> addQueryParameter(key, value) } }
            .build()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", ASSRT_UA)
            .header("Accept", "application/json")
            .get()
            .build()
        apiClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("assrt 接口 HTTP ${response.code()}")
            val body = response.body()?.string().orEmpty()
            val json = try {
                JSONObject(body)
            } catch (e: Exception) {
                throw IOException("assrt 返回内容无法解析")
            }
            val status = json.optInt("status", -1)
            if (status != 0) {
                val raw = json.optString("errmsg").trim()
                throw IOException(
                    when {
                        raw.contains("token", ignoreCase = true) -> "assrt Token 无效或已过期，请到 设置 → 播放 → ThunderCat 字幕 更新"
                        raw.isNotEmpty() -> raw
                        else -> "assrt 返回错误（$status）"
                    },
                )
            }
            return json
        }
    }

    /** 解析 subs：正常是数组，空结果时 assrt 返回 {}；极少数情况是单个对象 */
    private fun JSONObject.objects(key: String): List<JSONObject> {
        val value = opt(key) ?: return emptyList()
        return when (value) {
            is org.json.JSONArray -> (0 until value.length()).mapNotNull { value.optJSONObject(it) }
            is JSONObject -> if (value.length() == 0) emptyList() else listOf(value)
            else -> emptyList()
        }
    }

    /** 从 lang.desc + lang.langlist 提取语言标签（简体/繁体/英文…） */
    private fun languageLabels(item: JSONObject): List<String> {
        val labels = ArrayList<String>(3)
        val lang = item.optJSONObject("lang")
        if (lang != null) {
            val desc = lang.optString("desc").trim()
            if (desc.isNotEmpty()) labels += desc
            lang.optJSONObject("langlist")?.let { list ->
                val keys = list.keys()
                while (keys.hasNext()) {
                    val code = keys.next().lowercase()
                    when {
                        code.startsWith("cht") || code == "tr" || code.contains("hant") -> labels += "繁体"
                        code.startsWith("chs") || code == "sc" || code.contains("hans") -> labels += "简体"
                        code.startsWith("eng") || code == "en" -> labels += "英文"
                        code.startsWith("jpn") || code == "ja" -> labels += "日文"
                        code.startsWith("kor") || code == "ko" -> labels += "韩文"
                    }
                }
            }
        } else {
            val raw = item.optString("lang").trim()
            if (raw.isNotEmpty() && raw != "null") labels += raw
        }
        return labels.distinct()
    }

    /** 返回 (BCP 47 语言, 是否命中请求语言, 是否中文)，简繁按请求偏好和字幕实际标注区分 */
    private fun resolveLanguage(requested: String, labels: List<String>): Triple<String, Boolean, Boolean> {
        val text = labels.joinToString(" ")
        val lower = requested.lowercase()
        val wantsTrad = lower == "zh-tw" || lower == "zh-hk" || lower == "zh-hant"
        val wantsSimp = lower == "zh-cn" || lower == "zh-hans" || lower == "zh"
        val hasTrad = text.contains("繁")
        val hasSimp = text.contains("简")
        val hasChinese = hasTrad || hasSimp || text.contains("中") || text.contains("双") || text.contains("粤")
        if (hasChinese) {
            val bcp47 = when {
                wantsTrad -> if (hasTrad) "zh-TW" else "zh-CN"
                wantsSimp -> if (hasSimp || !hasTrad) "zh-CN" else "zh-TW"
                else -> if (hasTrad && !hasSimp) "zh-TW" else "zh-CN"
            }
            val match = when {
                wantsTrad -> hasTrad
                wantsSimp -> hasSimp || !hasTrad
                else -> true
            }
            return Triple(bcp47, match, true)
        }
        val detected = when {
            text.contains("英") || text.contains("eng", true) || text.contains("english", true) -> "en"
            text.contains("日") || text.contains("jpn", true) || text.contains("japanese", true) -> "ja"
            text.contains("韩") || text.contains("kor", true) || text.contains("korean", true) -> "ko"
            text.contains("法") || text.contains("fre", true) -> "fr"
            text.contains("德") || text.contains("ger", true) -> "de"
            text.contains("西") || text.contains("spa", true) -> "es"
            else -> ""
        }
        if (detected.isEmpty()) return Triple(requested, false, false)
        return Triple(detected, lower.startsWith(detected), false)
    }

    private fun seriesPartOf(title: String): String {
        EpisodeIdentity.parse(title)?.let { return it.second }
        val loose = EpisodeIdentity.looseSeries(title)
        return loose.ifBlank { title }
    }

    private fun fileNameFromUrl(url: String): String =
        url.substringBefore('?').substringBefore('#').substringAfterLast('/')

    /** 只保留文本字幕；SSA 与 ASS 同源，按 ASS 扩展名交给解析器 */
    private fun normalizeSubtitleName(name: String): String? {
        val clean = name.substringBefore('?').substringBefore('#').trim()
        if (clean.isEmpty()) return null
        val dot = clean.lastIndexOf('.')
        if (dot <= 0 || dot == clean.lastIndex) return null
        val ext = clean.substring(dot + 1).lowercase()
        return when (ext) {
            "srt", "ass", "vtt" -> clean
            "ssa" -> clean.substring(0, dot) + ".ass"
            else -> null
        }
    }

    private fun formatRank(name: String): Int = when (name.substringAfterLast('.', "").lowercase()) {
        "ass" -> 0
        "srt" -> 1
        "vtt" -> 2
        else -> 3
    }

    private fun languageScore(name: String, requested: String): Int {
        val lower = name.lowercase()
        fun hasAny(vararg keys: String): Boolean = keys.any { lower.contains(it) || name.contains(it) }
        val req = requested.lowercase()
        return when {
            req.startsWith("zh-tw") || req.startsWith("zh-hk") || req.startsWith("zh-hant") -> when {
                hasAny("繁", "cht", "big5", "hant") -> -4
                hasAny("简", "chs", "gb", "hans") -> 1
                hasAny("中", "zh", "chi", "双语") -> -1
                else -> 2
            }
            req.startsWith("zh") -> when {
                hasAny("简", "chs", "gb", "hans") -> -4
                hasAny("繁", "cht", "big5", "hant") -> 1
                hasAny("中", "zh", "chi", "双语") -> -1
                else -> 2
            }
            req.startsWith("en") -> if (hasAny("eng", "英文", "英语", "english")) -4 else 2
            req.startsWith("ja") -> if (hasAny("jpn", "日", "japanese")) -4 else 2
            req.startsWith("ko") -> if (hasAny("kor", "韩", "korean")) -4 else 2
            else -> 0
        }
    }

    private fun registerDownload(info: DownloadInfo): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest((info.subtitleId.toString() + "\n" + info.language).toByteArray(Charsets.UTF_8))
        val candidateId = "assrt:" + digest.joinToString("") { "%02x".format(it) }.take(32)
        synchronized(downloads) {
            downloads[candidateId] = info
            while (downloads.size > 256) downloads.remove(downloads.keys.first())
        }
        return candidateId
    }

    companion object {
        private const val TAG = "AssrtSubtitle"
        private const val ASSRT_API_BASE = "https://api.assrt.net/v1"
        private const val ASSRT_UA =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
        private const val MAX_RESULTS = 15
        private const val MAX_QUERIES = 2
        private const val RESULT_LIMIT = 15
        private const val MAX_DOWNLOAD_BYTES = 8 * 1024 * 1024
    }
}
