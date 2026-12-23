package com.github.tvbox.osc.mobile.ui.player

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import com.github.tvbox.osc.mobile.data.Episode
import com.github.tvbox.osc.mobile.data.PlaySource
import com.github.tvbox.osc.mobile.ui.danmaku.DanmakuEffectsSettings
import com.github.tvbox.osc.mobile.ui.theme.UiStyle
import com.github.tvbox.osc.mobile.ui.theme.WithUiStyle
import com.github.tvbox.osc.player.TrackInfoBean
import com.github.tvbox.osc.util.DanmuHelper
import com.github.tvbox.osc.util.PlayerHelper
import xyz.doikki.videoplayer.player.VideoView

enum class PlayerSheet {
    None,
    Speed,
    Audio,
    VideoTrack,
    Subtitle,
    Url,
    Cast,
    DanmakuSearch,
    DanmakuSettings,
    DanmakuStyle,
    DanmakuDelay,
    Scale,
    Engine,
    Disc,
    Episodes,
    Settings,
    Parse,
}

/** 占一片区域的整块面板；倍速、比例、音轨这类小菜单仍是贴着播放器弹的浮层 */
internal fun PlayerSheet.isPagePanel(): Boolean = when (this) {
    PlayerSheet.None,
    PlayerSheet.Speed,
    PlayerSheet.Scale,
    PlayerSheet.Audio,
    PlayerSheet.VideoTrack,
    -> false

    else -> true
}

/** 默认档位 */
private val SpeedOptions = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 3f)

private val ScaleOptions = listOf(
    VideoView.SCREEN_SCALE_DEFAULT,
    VideoView.SCREEN_SCALE_16_9,
    VideoView.SCREEN_SCALE_4_3,
    VideoView.SCREEN_SCALE_MATCH_PARENT,
    VideoView.SCREEN_SCALE_ORIGINAL,
    VideoView.SCREEN_SCALE_CENTER_CROP,
)

/**
 * 非全屏时面板不得越过播放器底边：竖屏详情页播放器高 = 屏宽 * 9/16；
 * 横屏分栏时播放器只占左栏，面板改走右侧抽屉，不再按这个高度截断
 */
@Composable
private fun playerMaxHeight(): Dp? {
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    if (config.screenWidthDp > config.screenHeightDp) return null
    return config.screenWidthDp.dp * 9f / 16f
}

@Composable
internal fun PlayerSheets(
    sheet: PlayerSheet,
    session: PlayerSession,
    fullscreen: Boolean,
    sources: List<PlaySource>,
    sourceIndex: Int,
    episodes: List<Pair<Int, Episode>>,
    episodeIndex: Int,
    onSelectSource: (Int) -> Unit,
    onSelectEpisode: (Int) -> Unit,
    /** 多画质：播放器选集面板里播放源下面一行；空则不显示 */
    qualities: List<com.github.tvbox.osc.mobile.data.QualityItem> = emptyList(),
    qualityIndex: Int = 0,
    onSelectQuality: (Int) -> Unit = {},
    showKey: String = "",
    onToggleFullscreen: () -> Unit,
    onToggleLock: () -> Unit,
    onToggleOrientation: () -> Unit,
    onOpenSheet: (PlayerSheet) -> Unit,
    onDismiss: () -> Unit,
    episodeMeta: List<com.github.tvbox.osc.mobile.data.EpisodeMeta?> = emptyList(),
    visible: Boolean = true,
    sheetAnchorTop: Dp? = null,
    /** 在线字幕搜索用的片名/原名/年份；空时从 session 标题推断 */
    subtitleTitle: String = "",
    subtitleAlternateTitle: String = "",
    subtitleYear: Int? = null,
) = WithUiStyle(if (PlaybackPrefs.iosPanels()) UiStyle.MODERN else UiStyle.CLASSIC) {
    when (sheet) {
        PlayerSheet.None -> Unit

        PlayerSheet.Speed -> ProMenuPopover(
            alignment = Alignment.BottomEnd,
            offsetY = (-84).dp,
            visible = visible,
            onDismiss = onDismiss,
            items = SpeedOptions.map { value ->
                ProOption(
                    title = formatSpeedLabel(value),
                    selected = kotlin.math.abs(session.speed - value) < 0.001f,
                    onClick = {
                        session.updateSpeed(value)
                        onDismiss()
                    },
                )
            },
        )

        PlayerSheet.Audio -> TrackPopover(
            tracks = session.tracks(TrackKind.Audio),
            empty = "只有一条音轨",
            visible = visible,
            onPick = { session.selectTrack(TrackKind.Audio, it); onDismiss() },
            onDismiss = onDismiss,
        )

        PlayerSheet.VideoTrack -> TrackPopover(
            tracks = session.tracks(TrackKind.Video),
            empty = "只有一条视轨",
            visible = visible,
            onPick = { session.selectTrack(TrackKind.Video, it); onDismiss() },
            onDismiss = onDismiss,
        )

        PlayerSheet.Subtitle -> PlayerPanel(
            title = "字幕",
            subtitle = if (session.subtitleOn) "已开启" else "已关闭",
            anchorTop = sheetAnchorTop,
            visible = visible,
            onDismiss = onDismiss,
        ) {
            SubtitleSheetContent(
                session = session,
                searchContext = subtitleSearchContext(
                    session = session,
                    title = subtitleTitle,
                    alternateTitle = subtitleAlternateTitle,
                    year = subtitleYear,
                    episodes = episodes,
                    episodeIndex = episodeIndex,
                    episodeMeta = episodeMeta,
                    showKey = showKey,
                ),
                onDismiss = onDismiss,
            )
        }

        PlayerSheet.Url -> PlayerPanel(
            "播放地址",
            anchorTop = sheetAnchorTop,
            visible = visible,
            onDismiss = onDismiss,
        ) {
            val context = LocalContext.current
            val address = session.playerInfo().firstOrNull { it.first == "地址" }?.second.orEmpty()
            PanelInfo("影片", session.title)
            PanelDivider()
            CopyablePanelInfo("地址", address) {
                if (address.isNotBlank()) {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("播放地址", address))
                    Toast.makeText(context, "播放地址已复制", Toast.LENGTH_SHORT).show()
                }
            }
            val headers = session.requestHeaders()
            if (headers.isNotEmpty()) {
                PanelDivider()
                PanelInfo("请求头", "${headers.size} 项")
                headers.forEach { (key, value) -> PanelInfo(key, value) }
            }
        }

        PlayerSheet.Cast -> PlayerPanel(
            "投屏",
            anchorTop = sheetAnchorTop,
            visible = visible,
            onDismiss = onDismiss,
        ) {
            CastSheet(session = session)
        }

        PlayerSheet.DanmakuSearch -> PlayerPanel(
            title = "弹幕搜索",
            scrollable = false,
            anchorTop = sheetAnchorTop,
            visible = visible,
            onDismiss = onDismiss,
        ) {
            DanmakuSearchSheet(session = session, showKey = showKey, onDismiss = onDismiss)
        }

        PlayerSheet.DanmakuSettings -> PlayerPanel(
            "弹幕设置",
            anchorTop = sheetAnchorTop,
            visible = visible,
            onDismiss = onDismiss,
        ) {
            DanmakuSettingsContent(session = session, onOpenStyle = { onOpenSheet(PlayerSheet.DanmakuStyle) })
        }

        PlayerSheet.DanmakuStyle -> PlayerPanel(
            "弹幕外观",
            subtitle = "配色、色池与字体，改动即时生效",
            anchorTop = sheetAnchorTop,
            visible = visible,
            onBack = { onOpenSheet(PlayerSheet.DanmakuSettings) },
            onDismiss = onDismiss,
        ) {
            val style = com.github.tvbox.osc.mobile.ui.danmaku.rememberDanmakuStyleState { session.refreshDanmakuStyle() }
            com.github.tvbox.osc.mobile.ui.danmaku.DanmakuStyleEditor(style, Modifier.padding(horizontal = 8.dp))
        }

        PlayerSheet.DanmakuDelay -> PlayerPanel(
            "弹幕时延",
            anchorTop = sheetAnchorTop,
            visible = visible,
            onDismiss = onDismiss,
        ) {
            DanmakuDelayContent(session = session, onDismiss = onDismiss)
        }

        PlayerSheet.Scale -> ProMenuPopover(
            alignment = Alignment.BottomEnd,
            offsetY = (-84).dp,
            visible = visible,
            onDismiss = onDismiss,
            items = ScaleOptions.map { value ->
                ProOption(
                    title = PlayerHelper.getScaleName(value),
                    selected = session.scale == value,
                    onClick = {
                        session.updateScale(value)
                        onDismiss()
                    },
                )
            },
        )

        PlayerSheet.Engine -> PlayerPanel(
            title = "播放与解码", anchorTop = sheetAnchorTop, visible = visible, onDismiss = onDismiss,
        ) {
            PlayerHelper.getPlayersInfo().filterKeys { it == 1 || it == 2 }.forEach { (type, name) ->
                PanelRow(name, selected = session.engine == type) { session.updateEngine(type) }
            }
            if (session.engine == 2) {
                PanelSection("视频解码")
                listOf(0 to "自动", 1 to "系统解码", 2 to "FFmpeg 软解").forEach { (mode, label) ->
                    PanelRow(label, selected = session.videoDecode == mode) { session.updateVideoDecode(mode) }
                }
                PanelSection("音频解码")
                listOf(0 to "自动", 1 to "系统解码", 2 to "FFmpeg 优先").forEach { (mode, label) ->
                    PanelRow(label, selected = session.audioDecode == mode) { session.updateAudioDecode(mode) }
                }
                PanelSection("Dolby Vision 输出")
                listOf(0 to "自动检测", 2 to "兼容输出").forEach { (mode, label) ->
                    PanelRow(label, selected = session.dolbyVisionOutput == mode) {
                        session.updateDolbyVisionOutput(mode)
                    }
                }
            }
        }

        PlayerSheet.Disc -> PlayerPanel(
            title = "光盘标题与章节", anchorTop = sheetAnchorTop, visible = visible, onDismiss = onDismiss,
        ) {
            if (session.discEditions.isEmpty() && session.discChapters.isEmpty()) {
                PanelInfo("光盘", "当前媒体没有可用的光盘标题或章节")
            }
            if (session.discEditions.isNotEmpty()) {
                PanelSection("标题 / 播放列表")
                session.discEditions.forEach { edition ->
                    PanelRow(edition.label, selected = edition.selected,
                        detail = discTime(edition.durationUs)) { session.selectDiscEdition(edition) }
                }
            }
            if (session.discChapters.isNotEmpty()) {
                PanelSection("章节")
                session.discChapters.forEach { chapter ->
                    PanelRow(chapter.label, selected = chapter.selected, detail = discTime(chapter.timeUs)) {
                        session.selectDiscChapter(chapter)
                        onDismiss()
                    }
                }
            }
        }

        PlayerSheet.Episodes -> PlayerPanel(
            title = null,
            scrollable = false,
            anchorTop = sheetAnchorTop,
            visible = visible,
            onDismiss = onDismiss,
        ) {
            EpisodePanel(
                sources = sources,
                sourceIndex = sourceIndex,
                episodeIndex = episodeIndex,
                onSelectSource = onSelectSource,
                onPickEpisode = onSelectEpisode,
                onDismiss = onDismiss,
                episodeMeta = episodeMeta,
                allowDisplayModeSwitch = true,
                qualities = qualities,
                qualityIndex = qualityIndex,
                onSelectQuality = onSelectQuality,
            )
        }

        PlayerSheet.Settings -> PlayerSettingsPanel(
            session = session,
            fullscreen = fullscreen,
            onOpen = onOpenSheet,
            onToggleFullscreen = onToggleFullscreen,
            onToggleLock = onToggleLock,
            onToggleOrientation = onToggleOrientation,
            onDismiss = onDismiss,
            maxPanelHeight = if (fullscreen) null else playerMaxHeight(),
            anchorTop = sheetAnchorTop,
            visible = visible,
        )

        PlayerSheet.Parse -> PlayerParsePanel(
            session = session,
            anchorTop = sheetAnchorTop,
            maxPanelHeight = if (fullscreen) null else playerMaxHeight(),
            visible = visible,
            onDismiss = onDismiss,
        )
    }
}

private fun discTime(timeUs: Long): String {
    if (timeUs < 0) return ""
    val seconds = timeUs / 1_000_000
    return "%02d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
}

@Composable
private fun TrackPopover(
    tracks: List<TrackInfoBean>,
    empty: String,
    onPick: (TrackInfoBean) -> Unit,
    onDismiss: () -> Unit,
    visible: Boolean = true,
) {
    Popover(Alignment.BottomEnd, (-92).dp, onDismiss, visible = visible) {
        if (tracks.isEmpty()) {
            Text(
                text = empty,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            )
        } else {
            tracks.forEach { track ->
                PopoverRow(
                    title = track.label(),
                    detail = track.language.takeIf { it.isNotBlank() },
                    selected = track.selected,
                ) { onPick(track) }
            }
        }
    }
}

/** 字幕面板内容（沿用旧结构） */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubtitleSheetContent(
    session: PlayerSession,
    searchContext: com.github.tvbox.osc.mobile.extension.SubtitleSearchContext,
    onDismiss: () -> Unit,
) {
    PanelRow(title = "关闭字幕", selected = !session.subtitleOn) {
        session.showSubtitle(false)
        onDismiss()
    }
    PanelDivider()
    val tracks = session.tracks(TrackKind.Subtitle)
    val external = session.externalTextTracks
    external.forEachIndexed { index, track ->
        PanelRow(title = track.label.ifBlank { "外挂字幕 ${index + 1}" },
            selected = session.subtitleOn && track.url == session.externalSubtitleUrl) {
            session.selectExternalSubtitle(track.url)
            onDismiss()
        }
        if (index != external.lastIndex || tracks.isNotEmpty()) PanelDivider()
    }
    if (tracks.isEmpty() && external.isEmpty()) {
        Text(
            text = "这个视频没有内挂字幕",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
        )
    } else {
        tracks.forEachIndexed { index, track ->
            PanelRow(title = track.label(), selected = track.selected && session.subtitleOn &&
                external.none { it.url == session.externalSubtitleUrl }) {
                session.selectTrack(TrackKind.Subtitle, track)
                onDismiss()
            }
            if (index != tracks.lastIndex) PanelDivider()
        }
    }
    OnlineSubtitleSection(session = session, searchContext = searchContext, onMounted = onDismiss)
    LocalSubtitleImportSection(session = session, searchContext = searchContext, onMounted = onDismiss)
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        ProSettingSlider(
            label = "字幕字号",
            value = session.subtitleSize.toFloat(),
            range = 12f..72f,
            valueLabel = "${session.subtitleSize}",
            onReset = { session.setSubtitleTextSize(24) },
            onChange = { session.setSubtitleTextSize(it.toInt(), persist = false) },
            onCommit = { session.setSubtitleTextSize(it.toInt()) },
        )
        ProSettingSlider(
            label = "字幕上移",
            value = session.subtitleOffsetPercent.toFloat(),
            range = 0f..60f,
            valueLabel = "${session.subtitleOffsetPercent}%",
            onReset = { session.applySubtitleOffset(0) },
            onChange = { session.applySubtitleOffset(it.toInt(), persist = false) },
            onCommit = { session.applySubtitleOffset(it.toInt()) },
        )
    }
    PanelSection("样式")
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(0 to "白", 1 to "黄", 2 to "粉").forEach { (style, label) ->
            PanelChip(label, session.subtitleColor == style) { session.applySubtitleColor(style) }
        }
        PanelChip("描边", session.subtitleStroke) { session.toggleSubtitleStroke() }
    }
    PanelSection("时间轴（当前 ${formatSubtitleDelay(session.subtitleDelay)}，正数延后）")
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(-1000 to "-1s", -500 to "-0.5s", 500 to "+0.5s", 1000 to "+1s")
            .forEach { (ms, label) ->
                PanelChip(label, selected = false) {
                    session.shiftSubtitle(ms.toLong())
                    SubtitleChoiceStore.updateDelay(searchContext, session.subtitleDelay)
                }
            }
        PanelChip("归零", selected = session.subtitleDelay == 0L) {
            session.applySubtitleDelay(0)
            SubtitleChoiceStore.updateDelay(searchContext, 0)
        }
    }
}

/** 弹幕设置：开关 + 带重置的滑条，拖动实时预览、松手持久化 */
@Composable
private fun DanmakuSettingsContent(session: PlayerSession, onOpenStyle: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val style = com.github.tvbox.osc.mobile.ui.danmaku.rememberDanmakuStyleState { session.refreshDanmakuStyle() }
    // 拖动期间的全部当前值：任何一根滑条变化都用整组值做引擎预览
    var lines by remember { mutableStateOf(DanmuHelper.getMaxLine()) }
    var scale by remember { mutableStateOf(DanmuHelper.getSizeScale()) }
    var speed by remember { mutableStateOf(DanmuHelper.getSpeed()) }
    var alpha by remember { mutableStateOf(DanmuHelper.getAlpha()) }
    var stroke by remember { mutableStateOf(DanmuHelper.getStroke()) }

    fun preview() = session.previewDanmakuSettings(lines, scale, speed, alpha, stroke)
    fun commit() = session.commitDanmakuSettings(lines, scale, speed, alpha, stroke)

    Column {
        Text(
            text = "拖动实时生效，松手保存",
            fontSize = 11.sp,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, top = 2.dp, bottom = 6.dp),
        )
        com.github.tvbox.osc.mobile.ui.danmaku.DanmakuStylePreview(style, stroke = stroke.toFloat())
        Spacer(Modifier.height(6.dp))
        // 随机色与渐变色互斥：打开一个自动关掉另一个
        ProSwitchRow(
            title = "随机彩色",
            checked = style.colorMode == com.github.tvbox.osc.player.danmu.DanmuStyle.COLOR_RANDOM,
        ) { value ->
            style.selectMode(
                if (value) com.github.tvbox.osc.player.danmu.DanmuStyle.COLOR_RANDOM
                else com.github.tvbox.osc.player.danmu.DanmuStyle.COLOR_ORIGINAL,
            )
        }
        ProSwitchRow(
            title = "渐变彩色",
            checked = style.colorMode == com.github.tvbox.osc.player.danmu.DanmuStyle.COLOR_GRADIENT,
        ) { value ->
            style.selectMode(
                if (value) com.github.tvbox.osc.player.danmu.DanmuStyle.COLOR_GRADIENT
                else com.github.tvbox.osc.player.danmu.DanmuStyle.COLOR_ORIGINAL,
            )
        }
        PanelRow(
            title = "外观、色池与字体",
            detail = com.github.tvbox.osc.mobile.ui.danmaku.DanmakuFontStore.nameOf(style.font),
            icon = androidx.compose.material.icons.Icons.Rounded.Palette,
            onClick = onOpenStyle,
        )
        DanmakuEffectsSettings(onChanged = { session.refreshDanmakuStyle() })

        ProSettingSlider(
            label = "显示行数",
            value = lines.toFloat(),
            range = 1f..10f,
            valueLabel = "$lines 行",
            onReset = {
                lines = 6
                preview()
                commit()
            },
            onChange = {
                lines = it.toInt()
                preview()
            },
            onCommit = { commit() },
        )

        ProSettingSlider(
            label = "字体大小",
            value = scale,
            range = 0.5f..2f,
            valueLabel = "${(scale * 100).toInt()}%",
            onReset = {
                scale = 1f
                preview()
                commit()
            },
            onChange = {
                scale = it
                preview()
            },
            onCommit = { commit() },
        )

        ProSettingSlider(
            label = "弹幕速度",
            value = speed,
            range = 0.5f..2.5f,
            valueLabel = "${(speed * 100).toInt()}%",
            onReset = {
                speed = 1f
                preview()
                commit()
            },
            onChange = {
                speed = it
                preview()
            },
            onCommit = { commit() },
        )

        ProSettingSlider(
            label = "不透明度",
            value = alpha,
            range = 0.1f..1f,
            valueLabel = "${(alpha * 100).toInt()}%",
            onReset = {
                alpha = 1f
                preview()
                commit()
            },
            onChange = {
                alpha = it
                preview()
            },
            onCommit = { commit() },
        )

        ProSettingSlider(
            label = "弹幕描边",
            value = stroke.toFloat(),
            range = 0f..7f,
            valueLabel = stroke.toString(),
            onReset = {
                stroke = 0
                preview()
                commit()
            },
            onChange = {
                stroke = it.toInt()
                preview()
            },
            onCommit = { commit() },
        )

    }
}

/** 弹幕时延：提前/延后 + 分钟/秒微调 + 快捷档 */
@Composable
private fun DanmakuDelayContent(session: PlayerSession, onDismiss: () -> Unit) {
    if (com.github.tvbox.osc.mobile.ui.theme.isModernUi()) {
        ModernDanmakuDelay(session, onDismiss)
        return
    }
    val scheme = MaterialTheme.colorScheme
    val initial = session.danmakuOffsetMs
    var ahead by remember { mutableStateOf(initial >= 0) }
    var minutes by remember { mutableStateOf((kotlin.math.abs(initial) / 60_000L).toInt()) }
    var seconds by remember {
        mutableStateOf(String.format("%.1f", (kotlin.math.abs(initial) % 60_000L) / 1000f))
    }

    fun currentOffsetMs(): Long {
        val total = (minutes.coerceIn(0, 120) * 60_000L) + ((seconds.toFloatOrNull() ?: 0f) * 1000).toLong()
        return (if (ahead) total else -total).coerceIn(-7_200_000L, 7_200_000L)
    }

    Column(Modifier.fillMaxWidth()) {
        Text(
            text = "可以直接按分钟和秒调整整体弹幕时间，正值提前，负值延后。",
            fontSize = 12.sp,
            color = scheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        // 当前值卡
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(scheme.surfaceContainerHighest)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = session.formatDanmakuOffset(currentOffsetMs()),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "支持 0 到 120 分钟，秒数精确到 0.1 秒",
                fontSize = 12.sp,
                color = scheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(14.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = ahead,
                onClick = { ahead = true },
                shape = SegmentedButtonDefaults.itemShape(0, 2),
            ) { Text("提前", fontSize = 13.sp) }
            SegmentedButton(
                selected = !ahead,
                onClick = { ahead = false },
                shape = SegmentedButtonDefaults.itemShape(1, 2),
            ) { Text("延后", fontSize = 13.sp) }
        }
        Spacer(Modifier.height(12.dp))
        DelayAdjustCard(
            title = "分钟",
            subtitle = "可以直接输入自定义分钟数",
            valueLabel = "$minutes 分钟",
            onMinus = { if (minutes > 0) minutes-- },
            onPlus = { if (minutes < 120) minutes++ },
        ) { value -> minutes = (value.toIntOrNull() ?: 0).coerceIn(0, 120) }
        Spacer(Modifier.height(12.dp))
        DelayAdjustCard(
            title = "秒",
            subtitle = "可以直接输入自定义秒数",
            valueLabel = "$seconds 秒",
            onMinus = {
                val current = ((seconds.toFloatOrNull() ?: 0f) - 0.1f).coerceAtLeast(0f)
                seconds = String.format("%.1f", current)
            },
            onPlus = {
                val current = ((seconds.toFloatOrNull() ?: 0f) + 0.1f).coerceAtMost(59.9f)
                seconds = String.format("%.1f", current)
            },
        ) { value ->
            seconds = String.format("%.1f", (value.toFloatOrNull() ?: 0f).coerceIn(0f, 59.9f))
        }
        Spacer(Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                "延后1分" to -60_000L,
                "延后10秒" to -10_000L,
                "重置" to 0L,
                "提前10秒" to 10_000L,
                "提前1分" to 60_000L,
            ).forEach { (label, offset) ->
                Box(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(scheme.secondaryContainer)
                        .clickable {
                            if (offset == 0L) {
                                ahead = true
                                minutes = 0
                                seconds = "0.0"
                            } else {
                                ahead = offset > 0
                                minutes = (kotlin.math.abs(offset) / 60_000L).toInt()
                                seconds = String.format("%.1f", (kotlin.math.abs(offset) % 60_000L) / 1000f)
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(label, fontSize = 13.sp, color = scheme.onSecondaryContainer)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                Text("取消", fontSize = 13.sp)
            }
            Spacer(Modifier.width(12.dp))
            Button(
                onClick = {
                    session.setDanmakuOffset(currentOffsetMs())
                    onDismiss()
                },
                modifier = Modifier.weight(1f),
            ) {
                Text("确认", fontSize = 13.sp)
            }
        }
    }
}

/** 分钟/秒微调卡：标题 + 当前值 + 加减钮 + 数字输入框 */
@Composable
private fun DelayAdjustCard(
    title: String,
    subtitle: String,
    valueLabel: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    onInput: (String) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(valueLabel, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            IconButton(onClick = onMinus, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.RemoveCircleOutline, contentDescription = "减少", modifier = Modifier.size(22.dp))
            }
            IconButton(onClick = onPlus, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.AddCircleOutline, contentDescription = "增加", modifier = Modifier.size(22.dp))
            }
        }
        OutlinedTextField(
            value = text,
            onValueChange = { value ->
                text = value
                onInput(value)
            },
            singleLine = true,
            placeholder = { Text(if (title == "分钟") "输入分钟数" else "输入秒数，可带小数", fontSize = 13.sp) },
            suffix = { Text(if (title == "分钟") "分" else "秒", fontSize = 13.sp) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

internal fun TrackInfoBean.label(): String = name.ifBlank { "轨道 $trackId" }

private fun formatSubtitleDelay(delayMs: Long): String {
    if (delayMs == 0L) return "0s"
    val seconds = delayMs / 1000.0
    return (if (delayMs > 0) "+" else "") + "%.1fs".format(seconds)
}

/**
 * 组装在线字幕搜索上下文：片名优先用详情页传入的，季集优先 TMDB 每集元数据，
 * 其次从集名解析（第12集 / EP12），多集时最后退化为序号+1；单集（电影）不带集号。
 */
internal fun subtitleSearchContext(
    session: PlayerSession,
    title: String,
    alternateTitle: String,
    year: Int?,
    episodes: List<Pair<Int, Episode>>,
    episodeIndex: Int,
    episodeMeta: List<com.github.tvbox.osc.mobile.data.EpisodeMeta?>,
    showKey: String,
): com.github.tvbox.osc.mobile.extension.SubtitleSearchContext {
    val rawTitle = title.ifBlank { session.title.substringBefore(" · ").trim() }
    val meta = episodeMeta.getOrNull(episodeIndex)
    val episodeName = episodes.firstOrNull { it.first == episodeIndex }?.second?.name
        ?: session.episodeTitle.takeIf { it.isNotBlank() }
    val season = meta?.seasonNumber
        ?: parseSeason(rawTitle)
        ?: parseSeason(episodeName)
    val episode = meta?.episodeNumber
        ?: parseEpisode(episodeName)
        ?: if (episodes.size > 1 && episodeIndex >= 0) episodeIndex + 1 else null
    return com.github.tvbox.osc.mobile.extension.SubtitleSearchContext(
        title = cleanShowTitle(rawTitle),
        alternateTitle = alternateTitle.trim().takeIf { it.isNotEmpty() && it != rawTitle }
            ?.let { cleanShowTitle(it) },
        year = year?.takeIf { it in 1900..2100 },
        season = season,
        episode = episode,
        episodeName = episodeName,
        durationMs = session.duration,
        showKey = showKey,
    )
}

private val ChineseNumerals = mapOf(
    '一' to 1, '二' to 2, '三' to 3, '四' to 4, '五' to 5,
    '六' to 6, '七' to 7, '八' to 8, '九' to 9, '十' to 10,
)

private fun parseSeason(text: String?): Int? {
    val value = text?.trim().orEmpty()
    if (value.isEmpty()) return null
    Regex("""第\s*([0-9]{1,2})\s*季""").find(value)?.let { return it.groupValues[1].toInt() }
    Regex("""第\s*([一二三四五六七八九十])\s*季""").find(value)?.let {
        return ChineseNumerals[it.groupValues[1].first()]
    }
    Regex("""(?i)season\s*([0-9]{1,2})""").find(value)?.let { return it.groupValues[1].toInt() }
    Regex("""(?i)(?<![a-z0-9])s([0-9]{1,2})e[0-9]{1,3}""").find(value)?.let {
        return it.groupValues[1].toInt()
    }
    return null
}

private fun parseEpisode(text: String?): Int? {
    val value = text?.trim().orEmpty()
    if (value.isEmpty()) return null
    Regex("""(?i)(?<![a-z0-9])s[0-9]{1,2}[ ._-]*e([0-9]{1,3})""").find(value)?.let {
        return it.groupValues[1].toInt()
    }
    Regex("""第\s*([0-9]{1,3})\s*[集话期]""").find(value)?.let { return it.groupValues[1].toInt() }
    Regex("""(?i)(?<![a-z0-9])ep?[ ._-]?([0-9]{1,3})(?![0-9])""").find(value)?.let {
        return it.groupValues[1].toInt()
    }
    return value.toIntOrNull()?.takeIf { it in 0..999 }
}

/** 去掉片名里的季号后缀，搜索和匹配都更准 */
private fun cleanShowTitle(title: String): String = title
    .replace(Regex("""\s*第[一二三四五六七八九十0-9]+季\s*$"""), "")
    .replace(Regex("""(?i)\s*season\s*[0-9]{1,2}\s*$"""), "")
    .replace(Regex("""(?i)\s*s[0-9]{1,2}\s*$"""), "")
    .trim()
    .ifEmpty { title.trim() }
