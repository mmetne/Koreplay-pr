package com.github.tvbox.osc.mobile.ext.thundercat

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.mobile.extension.SubtitleCandidate
import com.github.tvbox.osc.mobile.extension.SubtitleDownload
import com.github.tvbox.osc.mobile.extension.SubtitleProvider
import com.github.tvbox.osc.mobile.extension.SubtitleSearchContext
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * ThunderCat 字幕源：迅雷字幕 + SubtitleCat 双源搜索/下载，
 * 移植自 drunkleee/Emby.Subtitle.ThunderCat（MIT，见 ThunderCatCore.kt 文件头）。
 *
 * 与 Emby 版的差别：在线站源没有本地文件，CID 匹配不用；候选直接携带下载信息
 * （存在本插件内存里，用不透明 id 引用），不需要 Emby 的下载 token；
 * 两个源并发搜索，合并后按匹配排名排序，交给播放页让用户手动选。
 */
internal object ThunderCatSettings {
    private const val PREFS = "thundercat_subtitle"
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    /** onAppStart 之前被调用时兜底从 Application 取一次，避免设置写不进去 */
    private fun store(): SharedPreferences? {
        prefs?.let { return it }
        val resolved = runCatching {
            App.getInstance().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        }.getOrNull() ?: return null
        prefs = resolved
        return resolved
    }

    var enableThunder: Boolean
        get() = store()?.getBoolean("enable_thunder", true) ?: true
        set(value) { store()?.edit()?.putBoolean("enable_thunder", value)?.apply() }

    var enableSubtitleCat: Boolean
        get() = store()?.getBoolean("enable_subtitlecat", true) ?: true
        set(value) { store()?.edit()?.putBoolean("enable_subtitlecat", value)?.apply() }

    /** 伪射手（assrt）源开关：默认开，但没填 Token 时实际不参与搜索 */
    var enableAssrt: Boolean
        get() = store()?.getBoolean("enable_assrt", true) ?: true
        set(value) { store()?.edit()?.putBoolean("enable_assrt", value)?.apply() }

    /** assrt API Token：只存本机，不写日志、不上传 */
    var assrtToken: String
        get() = store()?.getString("assrt_token", "").orEmpty().trim()
        set(value) { store()?.edit()?.putString("assrt_token", value.trim())?.apply() }
}

internal class ThunderCatSubtitleProvider : SubtitleProvider {
    override val id: String = "thundercat"
    override val label: String = "ThunderCat 字幕"

    private class DownloadInfo(
        val source: String, // thunder / subtitlecat
        val url: String, // 迅雷：字幕直链；SubtitleCat：详情页地址
        val language: String, // BCP 47
        val format: String,
        val title: String,
    )

    private class RankedCandidate(
        val candidate: SubtitleCandidate,
        val rank: Long,
        val languageMatch: Boolean,
        val upstreamScore: Int,
    )

    private val downloads = LinkedHashMap<String, DownloadInfo>()
    private val thunderCache = SearchCache<ByteArray>()
    private val subtitleCatCache = SearchCache<String>()

    override suspend fun search(context: SubtitleSearchContext): List<SubtitleCandidate> {
        val plan = SearchQueryBuilder.create(
            title = context.title,
            alternateTitle = context.alternateTitle,
            year = context.year,
            season = context.season,
            episode = context.episode,
        )
        if (plan.queries.isEmpty()) return emptyList()
        val results = coroutineScope {
            val thunder = async {
                if (ThunderCatSettings.enableThunder) {
                    runCatching { searchThunder(plan, context.language) }
                        .onFailure { if (it is CancellationException) throw it }
                        .getOrDefault(emptyList())
                } else {
                    emptyList()
                }
            }
            val cat = async {
                if (ThunderCatSettings.enableSubtitleCat) {
                    runCatching { searchSubtitleCat(plan, context.language) }
                        .onFailure { if (it is CancellationException) throw it }
                        .getOrDefault(emptyList())
                } else {
                    emptyList()
                }
            }
            thunder.await() + cat.await()
        }
        val seen = HashSet<String>()
        return results
            .sortedWith(
                compareByDescending<RankedCandidate> { it.rank }
                    .thenByDescending { it.languageMatch }
                    .thenByDescending { it.upstreamScore }
                    .thenBy { it.candidate.title.lowercase() },
            )
            .filter { seen.add(it.candidate.sourceLabel + "|" + it.candidate.title.lowercase()) }
            .take(RESULT_LIMIT)
            .map { it.candidate }
    }

    override suspend fun download(candidate: SubtitleCandidate): SubtitleDownload? {
        val info = synchronized(downloads) { downloads[candidate.id] } ?: return null
        return try {
            if (info.source == SOURCE_THUNDER) downloadThunder(info) else downloadSubtitleCat(info)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "字幕下载失败：${error.javaClass.simpleName} ${error.message}")
            null
        }
    }

    // ------------------------------------------------------------ 迅雷

    private suspend fun searchThunder(plan: SearchQueryPlan, language: String): List<RankedCandidate> {
        val collected = ArrayList<ThunderCandidate>()
        withTimeoutOrNull(SEARCH_BUDGET_MS) {
            for (query in plan.queries) {
                // 单个查询失败不丢已收集结果（与原实现预算/超时返回已收集一致）
                val candidates = try {
                    searchThunderQuery(query, plan, language)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    if (collected.isEmpty()) throw error
                    break
                }
                collected += candidates
                if (candidates.any {
                        SearchResultMatcher.isSufficientForQuery(query, plan.mediaCode, it.match)
                    }
                ) {
                    break
                }
            }
        }
        return collected
            .filter { it.match.isEligible }
            .sortedWith(
                compareByDescending<ThunderCandidate> { it.match.rank }
                    .thenByDescending { it.languageMatch }
                    .thenByDescending { it.score }
                    .thenBy { it.name.lowercase() },
            )
            .distinctBy { it.url }
            .take(THUNDER_RESULT_LIMIT)
            .map { item ->
                val candidateId = registerDownload(
                    DownloadInfo(SOURCE_THUNDER, item.url, item.language, item.format, item.name),
                )
                RankedCandidate(
                    candidate = SubtitleCandidate(
                        id = candidateId,
                        title = SearchResultMatcher.formatDisplayName(item.name, item.match.kind),
                        sourceLabel = "迅雷",
                        language = item.language,
                        format = item.format,
                        detail = item.detail,
                    ),
                    rank = item.match.rank,
                    languageMatch = item.languageMatch,
                    upstreamScore = item.score,
                )
            }
    }

    private class ThunderCandidate(
        val name: String,
        val url: String,
        val format: String,
        val language: String,
        val detail: String,
        val match: SearchMatch,
        val score: Int,
        val languageMatch: Boolean,
    )

    private suspend fun searchThunderQuery(
        query: String,
        plan: SearchQueryPlan,
        language: String,
    ): List<ThunderCandidate> {
        val cached = thunderCache.get(query)
        val bytes = cached ?: ThunderCatHttp.getBytes(
            url = THUNDER_API + "?name=" + SubtitleCatHtmlParser.percentEncode(query),
            policy = THUNDER_API_POLICY,
            maxBytes = 1024 * 1024,
            timeoutMs = SEARCH_ATTEMPT_TIMEOUT_MS,
        )
        val payload = runCatching { JSONObject(String(bytes, Charsets.UTF_8)) }.getOrNull()
            ?: return emptyList()
        if (payload.optInt("code", -1) != 0) return emptyList()
        val data = payload.optJSONArray("data") ?: return emptyList()
        if (cached == null && bytes.size <= 512 * 1024) thunderCache.put(query, bytes)

        val results = ArrayList<ThunderCandidate>()
        for (index in 0 until minOf(data.length(), 100)) {
            val item = data.optJSONObject(index) ?: continue
            val name = item.optString("name").trim()
            val url = item.optString("url").trim()
            if (name.isEmpty() || url.isEmpty()) continue
            val format = SubtitleFormat.normalize(item.optString("ext"), urlPathOf(url)) ?: continue
            if (runCatching { ThunderCatHttp.validate(url, THUNDER_DOWNLOAD_POLICY) }.isFailure) continue
            val languages = item.optJSONArray("languages")?.let { array ->
                (0 until array.length()).map { array.optString(it) }
            }.orEmpty()
            val reported = LanguageNormalizer.resolveReportedLanguage(language, languages)
            val label = languages.firstOrNull { it.isNotBlank() }.orEmpty()
            results += ThunderCandidate(
                name = name,
                url = url,
                format = format,
                language = LanguageNormalizer.toBcp47(reported, label),
                detail = label,
                match = plan.evaluate(name),
                score = item.optInt("score", 0).coerceIn(0, 10000),
                languageMatch = LanguageNormalizer.reportsRequestedLanguage(language, languages) &&
                    scriptMatches(language, languages),
            )
        }
        return results
    }

    private suspend fun downloadThunder(info: DownloadInfo): SubtitleDownload? {
        val bytes = ThunderCatHttp.getBytes(
            url = info.url,
            policy = THUNDER_DOWNLOAD_POLICY,
            maxBytes = SUBTITLE_RESPONSE_LIMIT,
            timeoutMs = DOWNLOAD_TIMEOUT_MS,
        )
        if (!SubtitleContentValidator.isSupportedText(bytes)) return null
        return SubtitleDownload(
            content = SubtitleTextDecoder.decode(bytes, info.language),
            format = info.format,
            language = info.language,
            fileName = info.title,
        )
    }

    // ------------------------------------------------------------ SubtitleCat

    private suspend fun searchSubtitleCat(plan: SearchQueryPlan, language: String): List<RankedCandidate> {
        val collected = ArrayList<Pair<SubtitleCatSearchItem, SearchMatch>>()
        withTimeoutOrNull(SEARCH_BUDGET_MS) {
            for (query in plan.queries) {
                val candidates = try {
                    searchSubtitleCatQuery(query, plan)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    if (collected.isEmpty()) throw error
                    break
                }
                collected += candidates
                if (candidates.any {
                        SearchResultMatcher.isSufficientForQuery(query, plan.mediaCode, it.second)
                    }
                ) {
                    break
                }
            }
        }
        return collected
            .filter { it.second.isEligible }
            .sortedWith(
                compareByDescending<Pair<SubtitleCatSearchItem, SearchMatch>> { it.second.rank }
                    .thenBy { it.first.title.lowercase() },
            )
            .distinctBy { it.first.detailUrl }
            .take(SUBTITLECAT_RESULT_LIMIT)
            .map { (item, match) ->
                val candidateId = registerDownload(
                    DownloadInfo(SOURCE_SUBTITLECAT, item.detailUrl, language, "srt", item.title),
                )
                RankedCandidate(
                    candidate = SubtitleCandidate(
                        id = candidateId,
                        title = SearchResultMatcher.formatDisplayName(item.title, match.kind),
                        sourceLabel = "SubtitleCat",
                        language = language,
                        format = "srt",
                        detail = "详情页选语言下载",
                    ),
                    rank = match.rank,
                    languageMatch = true,
                    upstreamScore = 0,
                )
            }
    }

    private suspend fun searchSubtitleCatQuery(
        query: String,
        plan: SearchQueryPlan,
    ): List<Pair<SubtitleCatSearchItem, SearchMatch>> {
        val cached = subtitleCatCache.get(query)
        val html = cached ?: String(
            ThunderCatHttp.getBytes(
                url = SUBTITLECAT_DOMAIN + "index.php?search=" +
                    SubtitleCatHtmlParser.percentEncode(query),
                policy = SUBTITLECAT_POLICY,
                maxBytes = 2 * 1024 * 1024,
                timeoutMs = SEARCH_ATTEMPT_TIMEOUT_MS,
            ),
            Charsets.UTF_8,
        ).also { fetched ->
            if (fetched.length <= 256 * 1024) subtitleCatCache.put(query, fetched)
        }
        return SubtitleCatHtmlParser.parseSearchResults(html, SUBTITLECAT_DOMAIN, 40)
            .filter { item ->
                runCatching { ThunderCatHttp.validate(item.detailUrl, SUBTITLECAT_POLICY) }.isSuccess
            }
            .map { item -> item to plan.evaluate(item.title) }
    }

    private suspend fun downloadSubtitleCat(info: DownloadInfo): SubtitleDownload? {
        val html = String(
            ThunderCatHttp.getBytes(
                url = info.url,
                policy = SUBTITLECAT_POLICY,
                maxBytes = 2 * 1024 * 1024,
                timeoutMs = DOWNLOAD_TIMEOUT_MS,
            ),
            Charsets.UTF_8,
        )
        val link = SubtitleCatHtmlParser.selectDownloadLink(html, info.url, info.language)
            ?: return null
        ThunderCatHttp.validate(link.url, SUBTITLECAT_POLICY)
        val format = SubtitleFormat.normalize(null, urlPathOf(link.url)) ?: return null
        val bytes = ThunderCatHttp.getBytes(
            url = link.url,
            policy = SUBTITLECAT_POLICY,
            maxBytes = SUBTITLE_RESPONSE_LIMIT,
            timeoutMs = DOWNLOAD_TIMEOUT_MS,
        )
        if (!SubtitleContentValidator.isSupportedText(bytes)) return null
        val language = LanguageNormalizer.toBcp47(
            LanguageNormalizer.normalize(link.languageSuffix),
            link.languageSuffix,
        )
        return SubtitleDownload(
            content = SubtitleTextDecoder.decode(bytes, language),
            format = format,
            language = language,
            fileName = info.title,
        )
    }

    // ------------------------------------------------------------ 工具

    private fun registerDownload(info: DownloadInfo): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest((info.source + "\n" + info.url + "\n" + info.language).toByteArray(Charsets.UTF_8))
        val candidateId = "thundercat:" + digest.joinToString("") { "%02x".format(it) }.take(32)
        synchronized(downloads) {
            downloads[candidateId] = info
            while (downloads.size > 256) downloads.remove(downloads.keys.first())
        }
        return candidateId
    }

    /** 简繁区分：请求繁体时只有上报繁体的才算语言命中，简体同理 */
    private fun scriptMatches(requested: String, reported: List<String>): Boolean {
        val label = reported.joinToString(" ")
        return when {
            requested.equals("zh-TW", true) || requested.equals("zh-HK", true) ||
                requested.equals("zh-Hant", true) -> label.contains("繁")
            requested.equals("zh-CN", true) || requested.equals("zh-Hans", true) ->
                label.contains("简") || !label.contains("繁")
            else -> true
        }
    }

    private fun urlPathOf(url: String): String =
        runCatching { java.net.URI(url).path }.getOrNull().orEmpty()

    /** 5 分钟、容量 16、key 大小写不敏感的搜索缓存（与原实现一致） */
    private class SearchCache<T> {
        private class Entry<T>(val value: T, val createdAt: Long)
        private val entries = LinkedHashMap<String, Entry<T>>()

        @Synchronized
        fun get(key: String): T? {
            val entry = entries[key.lowercase()] ?: return null
            if (System.currentTimeMillis() - entry.createdAt > TTL_MS) {
                entries.remove(key.lowercase())
                return null
            }
            return entry.value
        }

        @Synchronized
        fun put(key: String, value: T) {
            entries[key.lowercase()] = Entry(value, System.currentTimeMillis())
            while (entries.size > 16) entries.remove(entries.keys.first())
        }

        companion object {
            private const val TTL_MS = 5 * 60 * 1000L
        }
    }

    companion object {
        private const val TAG = "ThunderCatSubtitle"
        private const val SOURCE_THUNDER = "thunder"
        private const val SOURCE_SUBTITLECAT = "subtitlecat"
        private const val THUNDER_API = "https://api-shoulei-ssl.xunlei.com/oracle/subtitle"
        private const val SUBTITLECAT_DOMAIN = "https://subtitlecat.com/"
        private val THUNDER_API_POLICY = UrlPolicy("api-shoulei-ssl.xunlei.com")
        private val THUNDER_DOWNLOAD_POLICY = UrlPolicy("subtitle.v.geilijiasu.com")
        private val SUBTITLECAT_POLICY = UrlPolicy("subtitlecat.com", "www.subtitlecat.com")
        private const val SEARCH_BUDGET_MS = 12_000L
        private const val SEARCH_ATTEMPT_TIMEOUT_MS = 5_000L
        private const val DOWNLOAD_TIMEOUT_MS = 20_000L
        private const val SUBTITLE_RESPONSE_LIMIT = 8 * 1024 * 1024
        private const val THUNDER_RESULT_LIMIT = 20
        private const val SUBTITLECAT_RESULT_LIMIT = 10
        private const val RESULT_LIMIT = 30
    }
}
