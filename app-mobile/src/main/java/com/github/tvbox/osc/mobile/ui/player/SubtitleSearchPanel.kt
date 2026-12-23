package com.github.tvbox.osc.mobile.ui.player

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.extension.MobileExtensions
import com.github.tvbox.osc.mobile.extension.SubtitleCandidate
import com.github.tvbox.osc.mobile.extension.SubtitleProvider
import com.github.tvbox.osc.mobile.extension.SubtitleSearchContext
import com.orhanobut.hawk.Hawk
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 播放页「在线字幕」：调取已登记的字幕提供者插件（见 SubtitleProvider），
 * 按片名/季集搜索，候选由用户手动选择后下载挂载。
 * 在线源没有本地文件指纹，匹配只到片名/季集一级，所以不自动挂第一条；
 * 选过的字幕按剧+集记住，下次播同一集自动恢复，时间偏移一并记住。
 */
internal object SubtitleChoiceStore {
    private const val KEY_PREFIX = "mobile_sub_choice_"

    class Choice(val path: String, val label: String, val delayMs: Long)

    fun keyOf(context: SubtitleSearchContext): String? {
        if (context.showKey.isBlank() && context.title.isBlank()) return null
        val episodePart = when {
            context.season != null && context.episode != null -> "S${context.season}E${context.episode}"
            context.episode != null -> "E${context.episode}"
            !context.episodeName.isNullOrBlank() -> context.episodeName
            else -> "movie"
        }
        return (context.showKey.ifBlank { context.title }) + "|" + episodePart
    }

    fun remember(context: SubtitleSearchContext, path: String, label: String, delayMs: Long) {
        val key = keyOf(context) ?: return
        Hawk.put(KEY_PREFIX + key, "$path\n$label\n$delayMs")
    }

    fun updateDelay(context: SubtitleSearchContext, delayMs: Long) {
        val key = keyOf(context) ?: return
        val current = recall(context) ?: return
        Hawk.put(KEY_PREFIX + key, "${current.path}\n${current.label}\n$delayMs")
    }

    fun recall(context: SubtitleSearchContext): Choice? {
        val key = keyOf(context) ?: return null
        val raw = Hawk.get<String>(KEY_PREFIX + key, "") ?: return null
        val parts = raw.split("\n")
        if (parts.size < 2 || parts[0].isBlank()) return null
        if (!File(parts[0]).isFile) return null
        return Choice(parts[0], parts[1], parts.getOrNull(2)?.toLongOrNull() ?: 0L)
    }

    /** 把字幕文本写进缓存文件，返回路径；ssa 用 .ass 扩展名让现有解析器走 ASS 分支 */
    fun writeCacheFile(context: Context, content: String, format: String): File {
        val dir = File(context.cacheDir, "subtitles").apply { mkdirs() }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(content.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(24)
        val extension = if (format.equals("ssa", true)) "ass" else format.lowercase()
        val file = File(dir, "$digest.$extension")
        if (!file.isFile) file.writeText(content, Charsets.UTF_8)
        return file
    }
}

private val SubtitleLanguages = listOf(
    "zh-CN" to "简体",
    "zh-TW" to "繁体",
    "en" to "英文",
    "ja" to "日文",
    "ko" to "韩文",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OnlineSubtitleSection(
    session: PlayerSession,
    searchContext: SubtitleSearchContext,
    onMounted: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val providers = remember { MobileExtensions.registry.subtitleProviders }
    var keyword by remember(searchContext.showKey, searchContext.episode) {
        mutableStateOf(searchContext.title)
    }
    var language by remember {
        mutableStateOf(Hawk.get<String>("mobile_sub_search_lang", "zh-CN") ?: "zh-CN")
    }
    var searching by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<Pair<SubtitleProvider, SubtitleCandidate>>>(emptyList()) }
    var downloadingId by remember { mutableStateOf<String?>(null) }

    PanelSection("在线字幕")
    if (providers.isEmpty()) {
        Text(
            text = "未安装字幕插件，装上 ThunderCat 字幕插件后可在这里搜索挂载",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
        return
    }
    val episodeHint = when {
        searchContext.season != null && searchContext.episode != null ->
            "S%02dE%02d".format(searchContext.season, searchContext.episode)
        searchContext.episode != null -> "第 ${searchContext.episode} 集"
        else -> ""
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        OutlinedTextField(
            value = keyword,
            onValueChange = { keyword = it },
            singleLine = true,
            label = { Text(if (episodeHint.isEmpty()) "搜索片名" else "搜索片名（$episodeHint）") },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.padding(vertical = 4.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SubtitleLanguages.forEach { (code, label) ->
                PanelChip(label, language == code) {
                    language = code
                    Hawk.put("mobile_sub_search_lang", code)
                }
            }
            PanelChip(if (searching) "搜索中…" else "搜索字幕", selected = false) {
                if (searching || keyword.isBlank()) return@PanelChip
                searching = true
                searched = true
                errorMessage = null
                val queryContext = SubtitleSearchContext(
                    title = keyword.trim(),
                    alternateTitle = searchContext.alternateTitle,
                    year = searchContext.year,
                    season = searchContext.season,
                    episode = searchContext.episode,
                    episodeName = searchContext.episodeName,
                    durationMs = session.duration,
                    language = language,
                    showKey = searchContext.showKey,
                    sourceKey = searchContext.sourceKey,
                    vodId = searchContext.vodId,
                    tmdbId = searchContext.tmdbId,
                )
                scope.launch {
                    val found = withContext(Dispatchers.IO) {
                        providers.flatMap { provider ->
                            runCatching { provider.search(queryContext) }
                                .getOrDefault(emptyList())
                                .map { provider to it }
                        }
                    }
                    results = found
                    searching = false
                    if (found.isEmpty()) {
                        errorMessage = "没搜到匹配的字幕，换个片名（原名/英文名）或语言试试"
                    }
                }
            }
        }
        if (searching) {
            Row(
                Modifier.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    "正在向 ${providers.joinToString("、") { it.label }} 搜索…",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        errorMessage?.let { message ->
            Text(
                text = message,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
    }
    if (searched && results.isNotEmpty()) {
        results.forEach { (provider, candidate) ->
            val detail = listOf(
                candidate.sourceLabel,
                languageDisplayName(candidate.language),
                candidate.format.uppercase(),
                candidate.detail,
            ).filter { it.isNotBlank() }.joinToString(" · ")
            PanelRow(
                title = candidate.title,
                detail = if (downloadingId == candidate.id) "下载中…" else detail,
                selected = session.subtitleOn && session.externalSubtitleLabel == candidate.title,
            ) {
                if (downloadingId != null) return@PanelRow
                downloadingId = candidate.id
                scope.launch {
                    val mounted = withContext(Dispatchers.IO) {
                        val download = runCatching { provider.download(candidate) }.getOrNull()
                            ?: return@withContext null
                        if (download.content.isBlank()) return@withContext null
                        val file = SubtitleChoiceStore.writeCacheFile(
                            context,
                            download.content,
                            download.format.ifBlank { candidate.format },
                        )
                        file.absolutePath
                    }
                    downloadingId = null
                    if (mounted == null) {
                        Toast.makeText(context, "这条字幕下载失败，换一条试试", Toast.LENGTH_SHORT).show()
                    } else {
                        session.applySubtitleDelay(0)
                        session.selectExternalSubtitle(mounted, candidate.title)
                        SubtitleChoiceStore.remember(searchContext, mounted, candidate.title, 0)
                        Toast.makeText(context, "字幕已挂载，对不上用时间轴偏移微调", Toast.LENGTH_SHORT).show()
                        onMounted()
                    }
                }
            }
        }
    }
}

/** 本地字幕文件导入（SRT / ASS / SSA / VTT），复制进缓存后挂载 */
@Composable
internal fun LocalSubtitleImportSection(
    session: PlayerSession,
    searchContext: SubtitleSearchContext,
    onMounted: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val mounted = withContext(Dispatchers.IO) {
                runCatching {
                    val name = queryDisplayName(context, uri)
                    val format = name.substringAfterLast('.', "srt").lowercase()
                        .takeIf { it in setOf("srt", "ass", "ssa", "vtt") } ?: "srt"
                    val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                        val buffer = ByteArray(8 * 1024 * 1024 + 1)
                        var total = 0
                        while (true) {
                            val read = input.read(buffer, total, buffer.size - total)
                            if (read < 0) break
                            total += read
                            if (total > 8 * 1024 * 1024) error("字幕文件过大")
                        }
                        buffer.copyOf(total)
                    } ?: error("读不到文件")
                    val dir = File(context.cacheDir, "subtitles").apply { mkdirs() }
                    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
                        .joinToString("") { "%02x".format(it) }.take(24)
                    val extension = if (format == "ssa") "ass" else format
                    val file = File(dir, "$digest.$extension")
                    if (!file.isFile) file.writeBytes(bytes)
                    file.absolutePath to name
                }.getOrNull()
            }
            if (mounted == null) {
                Toast.makeText(context, "字幕文件导入失败", Toast.LENGTH_SHORT).show()
            } else {
                session.applySubtitleDelay(0)
                session.selectExternalSubtitle(mounted.first, mounted.second)
                SubtitleChoiceStore.remember(searchContext, mounted.first, mounted.second, 0)
                onMounted()
            }
        }
    }
    PanelRow(title = "导入本地字幕文件", detail = "SRT / ASS / VTT") {
        launcher.launch(arrayOf("*/*"))
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String {
    var name = "本地字幕.srt"
    runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) {
                cursor.getString(index)?.takeIf { it.isNotBlank() }?.let { name = it }
            }
        }
    }
    return name
}

private fun languageDisplayName(code: String): String = when (code.lowercase()) {
    "zh-cn", "zh-hans" -> "简体"
    "zh-tw", "zh-hk", "zh-hant" -> "繁体"
    "en" -> "英文"
    "ja" -> "日文"
    "ko" -> "韩文"
    "es" -> "西班牙文"
    "fr" -> "法文"
    "de" -> "德文"
    else -> code
}

/**
 * 播同一集时自动恢复上次选的字幕（含时间偏移）。
 * 只在还没有外挂字幕时挂，不抢站源自带的外挂字幕。
 */
@Composable
internal fun RememberedSubtitleEffect(session: PlayerSession, searchContext: SubtitleSearchContext?) {
    val key = searchContext?.let { SubtitleChoiceStore.keyOf(it) }
    LaunchedEffect(key, session.playState) {
        if (searchContext == null || key == null) return@LaunchedEffect
        if (session.externalSubtitleUrl.isNotBlank()) return@LaunchedEffect
        val choice = SubtitleChoiceStore.recall(searchContext) ?: return@LaunchedEffect
        session.applySubtitleDelay(choice.delayMs)
        session.selectExternalSubtitle(choice.path, choice.label)
    }
}
