package com.github.tvbox.osc.mobile.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.BatteryManager
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AvTimer
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Forward5
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.ManageSearch
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PictureInPicture
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Replay30
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.SouthEast
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.github.tvbox.osc.mobile.data.Episode
import com.github.tvbox.osc.mobile.data.PlaySource
import com.github.tvbox.osc.mobile.tmdb.TmdbStore
import com.github.tvbox.osc.mobile.ui.image.rememberPicModel
import com.github.tvbox.osc.mobile.ui.danmaku.warmDanmakuAvatars
import com.github.tvbox.osc.util.PlayerHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import xyz.doikki.videoplayer.player.VideoView

/** 播放器控件自动隐藏延迟：3 秒 */
private const val HIDE_DELAY = 3000L

private val IconShadow = Color(0x80000000)
internal val ScrimBlack = Color(0x33000000)
private val ActiveBlueStart = Color(0xA64FA7FF)
private val ActiveBlueEnd = Color(0x885A8BFF)
private val ActiveIconTint = Color(0xFFBFE2FF)

/** 手势期间显示的提示 */
internal data class GestureHud(val icon: ImageVector, val label: String, val progress: Float)

/**
 * 播放器宿主：内嵌和全屏共用同一个 [PlayerSession]。
 * 非全屏 = 图标行内按钮 + 悬浮中央键；
 * 全屏 = 双行头部（时钟/网速/电量 + 标题/操作条）、玻璃侧栏、进度行 + 影片快照卡 + dock 图标组，锁定时只留左下「已锁定」胶囊（几秒后自动收起，点屏幕唤出）。
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun PlayerHost(
    session: PlayerSession,
    fullscreen: Boolean,
    poster: String,
    resolving: Boolean,
    canPlay: Boolean,
    sources: List<PlaySource>,
    sourceIndex: Int,
    episodes: List<Pair<Int, Episode>>,
    episodeIndex: Int,
    episodeName: String,
    title: String,
    meta: String,
    hasPrev: Boolean,
    hasNext: Boolean,
    onPlay: () -> Unit,
    onBack: () -> Unit,
    /** 半屏顶栏是否带返回箭头（图文正文视频块内嵌时不带，避免误关详情页） */
    showInlineBack: Boolean = true,
    /** 详情页页签自带弹幕开关，非全屏控件里不再重复放一个 */
    showDanmakuToggle: Boolean = true,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onToggleOrientation: () -> Unit,
    onSelectSource: (Int) -> Unit,
    onSelectEpisode: (Int) -> Unit,
    /** 多画质：选集面板播放源下面一行；空则不显示 */
    qualities: List<com.github.tvbox.osc.mobile.data.QualityItem> = emptyList(),
    qualityIndex: Int = 0,
    onSelectQuality: (Int) -> Unit = {},
    onPipChanged: (Boolean) -> Unit = {},
    sheet: PlayerSheet = PlayerSheet.None,
    onOpenSheet: (PlayerSheet) -> Unit = {},
    showKey: String = "",
    tmdbLogoUrl: String = "",
    tmdbTitle: String = "",
    tmdbCast: List<com.github.tvbox.osc.mobile.data.DetailTmdbCast> = emptyList(),
    onOpenTmdbPerson: (Int, String?) -> Unit = { _, _ -> },
    /** TMDB 匹配 id（非 0 时 dock 显示「剧情」按钮） */
    tmdbId: Int = 0,
    onOpenTmdbPlot: () -> Unit = {},
    /** 每集 TMDB 元数据（选集面板富卡片用） */
    episodeMeta: List<com.github.tvbox.osc.mobile.data.EpisodeMeta?> = emptyList(),
    /** 详情页竖屏播放器下缘；弹窗层从该位置开始，不遮挡视频。 */
    sheetAnchorTop: Dp? = null,
    /** 详情页竖屏：整块面板由页面本体平级接管，这里只剩贴着播放器的小浮层 */
    inlinePanels: Boolean = false,
    /** 在线字幕搜索用的原名/年份（片名用 title） */
    subtitleAlternateTitle: String = "",
    subtitleYear: Int? = null,
    modifier: Modifier = Modifier,
) {
    val started = session.playState != VideoView.STATE_IDLE
    // 同一集上次选过的在线/本地字幕自动恢复（不抢站源自带外挂字幕）
    RememberedSubtitleEffect(
        session = session,
        searchContext = if (showKey.isBlank()) {
            null
        } else {
            subtitleSearchContext(
                session = session,
                title = title,
                alternateTitle = subtitleAlternateTitle,
                year = subtitleYear,
                episodes = episodes,
                episodeIndex = episodeIndex,
                episodeMeta = episodeMeta,
                showKey = showKey,
            )
        },
    )
    var controls by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var pip by remember { mutableStateOf(false) }
    var hud by remember { mutableStateOf<GestureHud?>(null) }
    var dragging by remember { mutableFloatStateOf(-1f) }
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val currentOnPrev by rememberUpdatedState(onPrev)
    val currentOnNext by rememberUpdatedState(onNext)

    DisposableEffect(session, session.backgroundPlayback) {
        if (session.backgroundPlayback) {
            BackgroundPlaybackService.enable(context, session, { currentOnPrev() }, { currentOnNext() })
        } else {
            BackgroundPlaybackService.disable(context, session)
        }
        onDispose {
            if (session.backgroundPlayback) BackgroundPlaybackService.disable(context, session)
        }
    }
    // 画中画进出：系统栏由系统接管，界面只留视频。
    // PipController.inPip 由 Activity 回调即时更新（变化时重启这里，控件立刻收起）；
    // 轮询兜底多窗口等不回调的场景
    val pipNow = PipController.inPip
    LaunchedEffect(activity, pipNow) {
        while (true) {
            val inPip = pipNow || activity?.isInPictureInPictureMode == true
            if (inPip != pip) {
                pip = inPip
                onPipChanged(inPip)
                session.onPipModeChanged(inPip)
                if (inPip) {
                    controls = false
                    locked = false
                }
            }
            delay(300)
        }
    }

    // 登记为当前画中画目标：小窗按钮、自动画中画都靠它
    val currentHasPrev by rememberUpdatedState(hasPrev)
    val currentHasNext by rememberUpdatedState(hasNext)
    val pipTarget = remember(session) {
        PipController.Target(
            aspect = { session.videoAspect },
            playing = { session.playing },
            hasPrev = { currentHasPrev },
            hasNext = { currentHasNext },
            onToggle = { session.togglePlay() },
            onPrev = { currentOnPrev() },
            onNext = { currentOnNext() },
            onSeekBack = { session.skipBack() },
            onSeekForward = { session.skipForward() },
            sourceView = { session.host },
        )
    }
    DisposableEffect(pipTarget) {
        PipController.register(pipTarget)
        onDispose { PipController.unregister(pipTarget) }
    }
    LaunchedEffect(pipTarget, session.playing, session.videoAspect, hasPrev, hasNext, started) {
        PipController.refresh()
    }

    val enterPip: () -> Unit = { PipController.enter(context) }

    // 退到后台：没开后台播放就暂停（小窗里 Activity 不会 STOP，照常播）
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, session) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> session.onBackground()
                androidx.lifecycle.Lifecycle.Event.ON_START -> session.onForeground()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    // 起播自动全屏：每次新起播出画面后进一次；用户退出全屏后同一集不再拉回去
    val currentFullscreen by rememberUpdatedState(fullscreen)
    var autoFullscreenToken by remember { mutableIntStateOf(-1) }
    LaunchedEffect(session.playToken, session.playState) {
        if (session.playState != VideoView.STATE_PLAYING || autoFullscreenToken == session.playToken) return@LaunchedEffect
        autoFullscreenToken = session.playToken
        if (PlaybackPrefs.autoFullscreen && !currentFullscreen && !pip) onToggleFullscreen()
    }

    // 演员头像先抓好，徽章弹幕直接取位图
    LaunchedEffect(tmdbCast) {
        warmDanmakuAvatars(context, tmdbCast)
    }

    // 影院样式的 ⋯ 菜单打开期间不自动隐藏控件
    var chromeMenuOpen by remember { mutableStateOf(false) }
    LaunchedEffect(session.playing, controls, dragging, fullscreen, locked, pip, chromeMenuOpen) {
        // 暂停时也要自动隐藏
        if (controls && !locked && dragging < 0f && !pip && !chromeMenuOpen) {
            delay(HIDE_DELAY)
            controls = false
        }
    }
    // 锁定后的解锁入口（左栏锁键 + 左下胶囊）同控件一样自动收起，点屏幕再亮一次
    var lockUi by remember { mutableStateOf(false) }
    LaunchedEffect(locked) {
        if (locked) controls = false
        lockUi = locked
    }
    LaunchedEffect(locked, lockUi) {
        if (locked && lockUi) {
            delay(HIDE_DELAY)
            lockUi = false
        }
    }
    // 顶部提示自动消失，不再一直挂着
    LaunchedEffect(session.message) {
        if (session.message.isNotBlank()) {
            delay(2500)
            session.clearMessage()
        }
    }
    LaunchedEffect(fullscreen) {
        controls = true
        if (!fullscreen) locked = false
    }
    LaunchedEffect(hud) {
        if (hud != null) {
            delay(900)
            hud = null
        }
    }

    val overlayInsets = if (fullscreen) WindowInsets.safeDrawing else WindowInsets(0, 0, 0, 0)
    val statusTop = if (fullscreen) overlayInsets.asPaddingValues().calculateTopPadding()
        else WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val playerTitle = title

    Box(
        modifier
            .background(Color.Black)
            .testTag(if (fullscreen) "playerFullscreen" else "playerInline"),
    ) {
        // Keep the cover behind the Android subtitle views, including bitmap cues.
        if (started && session.audioOnly) {
            AudioVisualLayer(
                poster = session.mediaPoster.ifBlank { poster },
                lyric = if (session.subtitleOn) "" else session.currentLyric,
                nextLyric = if (session.subtitleOn) "" else session.nextLyric,
            )
        }
        AndroidView(factory = { session.host }, modifier = Modifier.fillMaxSize())

        GestureLayer(
            session = session,
            enabled = started && !locked && !pip,
            fullscreen = fullscreen,
            onToggleControls = { controls = !controls },
            onHud = { hud = it },
            onSeekPreview = { dragging = it.toFloat() },
            onSeekCommit = {
                session.seekTo(it)
                dragging = -1f
            },
            onToggleFullscreen = onToggleFullscreen,
        )

        // 锁定时手势层停用，单独接点按来开关解锁入口
        if (locked && !pip) {
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures { lockUi = !lockUi }
                    },
            )
        }

        // 起播准备期间用封面盖住渲染层：换剧/切集时旧帧不会露出来。
        // 排在手势层之后：手势层即使停用也占着命中的最上层，封面的播放键会点不到
        val preparing = session.playState == VideoView.STATE_PREPARING
        if (!started || preparing) {
            PosterLayer(
                poster = session.mediaPoster.ifBlank { poster },
                resolving = resolving || preparing,
                canPlay = canPlay,
                onPlay = onPlay,
            )
        }

        // 控件样式：经典 / 影院，状态和回调两套共用，只换外观
        val cinema = PlaybackPrefs.cinema
        val density = androidx.compose.ui.platform.LocalDensity.current
        val segmentAction = rememberSegmentAction(session, hasNext, onNext,
            started && !locked && !pip && sheet == PlayerSheet.None && !resolving &&
                dragging < 0f && hud == null && !chromeMenuOpen)

        val chrome = remember { androidx.compose.animation.core.MutableTransitionState(false) }
        chrome.targetState = controls && !locked && !pip
        hud?.let { if (cinema) CinemaHud(it) else GestureHudView(it) }

        if (started) {
            AnimatedVisibility(visibleState = chrome, enter = fadeIn(), exit = fadeOut()) {
                if (fullscreen && cinema) {
                    CinemaFullscreenChrome(
                        segmentAction = segmentAction,
                        session = session,
                        statusTop = statusTop,
                        navBottom = navBottom,
                        dragging = dragging,
                        onDrag = { dragging = it },
                        onSeekCommit = {
                            session.seekTo(it)
                            dragging = -1f
                        },
                        title = playerTitle,
                        meta = meta,
                        episodeName = episodeName,
                        tmdbLogoUrl = tmdbLogoUrl,
                        tmdbTitle = tmdbTitle,
                        tmdbCast = tmdbCast,
                        onOpenTmdbPerson = onOpenTmdbPerson,
                        tmdbId = tmdbId,
                        onOpenTmdbPlot = onOpenTmdbPlot,
                        onBack = onBack,
                        onPrev = onPrev,
                        onNext = onNext,
                        hasPrev = hasPrev,
                        hasNext = hasNext,
                        onToggleFullscreen = onToggleFullscreen,
                        onLock = { locked = true; controls = false },
                        onPip = enterPip,
                        onOpen = onOpenSheet,
                        onMenuOpen = { chromeMenuOpen = it },
                    )
                } else if (fullscreen) {
                    FullscreenChrome(
                        segmentAction = segmentAction,
                        session = session,
                        statusTop = statusTop,
                        navBottom = navBottom,
                        dragging = dragging,
                        onDrag = { dragging = it },
                        onSeekCommit = {
                            session.seekTo(it)
                            dragging = -1f
                        },
                        title = playerTitle,
                        meta = meta,
                        episodeName = episodeName,
                        tmdbLogoUrl = tmdbLogoUrl,
                        tmdbTitle = tmdbTitle,
                        tmdbCast = tmdbCast,
                        onOpenTmdbPerson = onOpenTmdbPerson,
                        tmdbId = tmdbId,
                        onOpenTmdbPlot = onOpenTmdbPlot,
                        onBack = onBack,
                        onPrev = onPrev,
                        onNext = onNext,
                        hasPrev = hasPrev,
                        hasNext = hasNext,
                        onToggleFullscreen = onToggleFullscreen,
                        onLock = { locked = true; controls = false },
                        onPip = enterPip,
                        onOpen = onOpenSheet,
                    )
                } else if (cinema) {
                    CinemaInlineChrome(
                        segmentAction = segmentAction,
                        session = session,
                        dragging = dragging,
                        onDrag = { dragging = it },
                        onSeekCommit = {
                            session.seekTo(it)
                            dragging = -1f
                        },
                        title = playerTitle,
                        meta = meta,
                        onBack = onBack,
                        showBack = showInlineBack,
                        onPrev = onPrev,
                        onNext = onNext,
                        hasPrev = hasPrev,
                        hasNext = hasNext,
                        onToggleFullscreen = onToggleFullscreen,
                        onPip = enterPip,
                        onOpen = onOpenSheet,
                        onMenuOpen = { chromeMenuOpen = it },
                        showDanmaku = showDanmakuToggle,
                    )
                } else {
                    InlineChrome(
                        segmentAction = segmentAction,
                        session = session,
                        dragging = dragging,
                        onDrag = { dragging = it },
                        onSeekCommit = {
                            session.seekTo(it)
                            dragging = -1f
                        },
                        title = playerTitle,
                        meta = meta,
                        onBack = onBack,
                        showBack = showInlineBack,
                        onPrev = onPrev,
                        onNext = onNext,
                        hasPrev = hasPrev,
                        hasNext = hasNext,
                        onToggleFullscreen = onToggleFullscreen,
                        onPip = enterPip,
                        onOpen = onOpenSheet,
                    )
                }
            }

            // 侧栏与控件同进退：锁定时只剩锁键，解锁入口收起后一起隐藏
            if (fullscreen && !pip) {
                val toggleLock = {
                    locked = !locked
                    if (!locked) controls = true
                }
                if (cinema) {
                    CinemaSideRails(
                        visible = controls || lockUi,
                        locked = locked,
                        onToggleLock = toggleLock,
                        onDanmakuSearch = { onOpenSheet(PlayerSheet.DanmakuSearch) },
                        onScreenshot = { session.screenshot() },
                        onRotate = onToggleOrientation,
                    )
                } else {
                    SideRails(
                        visible = controls || lockUi,
                        locked = locked,
                        onToggleLock = toggleLock,
                        onDanmakuSearch = { onOpenSheet(PlayerSheet.DanmakuSearch) },
                        onScreenshot = { session.screenshot() },
                        onRotate = onToggleOrientation,
                    )
                }
            }

            val actionReady = !controls && chrome.isIdle && segmentAction != null
            if (actionReady) {
                val edge = if (fullscreen) 16.dp else 10.dp
                val bottom = if (session.osdSpeed) 18.dp + with(density) { session.osdFontSize.sp.toDp() } else edge
                Box(Modifier.align(Alignment.BottomEnd).windowInsetsPadding(overlayInsets)
                    .padding(end = edge, bottom = bottom)) {
                    segmentAction?.invoke()
                }
            }
            if (!controls && !locked && !pip) {
                OsdCorners(session = session, safeInsets = overlayInsets)
            }
            if (showPlayerMiniProgress(session.bottomProgress, fullscreen, controls && !locked, pip, session.duration)) {
                PlayerMiniProgress(
                    progress = session.position.toFloat() / session.duration,
                    buffered = session.buffered / 100f,
                    fullscreen = fullscreen,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }

            // 控件收起后的 logo 水印，没有 logo 就整块不出现
            val watermarkCorner = TmdbStore.playerWatermarkCorner
            AnimatedVisibility(
                visible = fullscreen && !controls && !locked && !pip && !(actionReady && watermarkCorner == 2) &&
                    tmdbLogoUrl.isNotEmpty() && TmdbStore.playerWatermarkEnabled,
                enter = fadeIn(androidx.compose.animation.core.tween(480)),
                exit = fadeOut(androidx.compose.animation.core.tween(220)),
                modifier = Modifier.align(watermarkAlignment(watermarkCorner)),
            ) {
                TmdbLogoWatermark(
                    logoUrl = tmdbLogoUrl,
                    statusTop = statusTop,
                    navBottom = navBottom,
                    corner = watermarkCorner,
                )
            }
            // 解锁入口和锁键同步显隐，淡出而不是硬切
            val unlock = {
                locked = false
                controls = true
            }
            AnimatedVisibility(
                visible = locked && lockUi && !pip,
                enter = fadeIn(androidx.compose.animation.core.tween(180)),
                exit = fadeOut(androidx.compose.animation.core.tween(180)),
                modifier = Modifier.align(Alignment.BottomStart),
            ) {
                if (cinema) {
                    CinemaLockPill(navBottom = navBottom, onClick = unlock)
                } else {
                    LockPill(navBottom = navBottom, onClick = unlock)
                }
            }
        }

        // 长按控件的标题气泡
        PeekTooltipOverlay()

        if (session.message.isNotBlank() && !pip && cinema) {
            CinemaToast(
                text = session.message,
                top = statusTop + if (fullscreen) 72.dp else 52.dp,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        } else if (session.message.isNotBlank() && !pip) {
            Text(
                text = session.message,
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = statusTop + 56.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }

    // 弹层要压在全屏播放器之上；两段式关闭：先收动画（统一 320ms）再卸载，
    // 卸载前不创建空容器，避免空容器挡住控件点击
    var sheetMounted by remember { mutableStateOf(false) }
    var sheetVisible by remember { mutableStateOf(false) }
    // 退出动画期间继续渲染最后一个非空弹层
    var shownSheet by remember { mutableStateOf(PlayerSheet.None) }
    // 页面接管整块面板后，这里只剩倍速、音轨这类贴着播放器的小浮层
    val hostSheet = if (inlinePanels && sheet.isPagePanel()) PlayerSheet.None else sheet
    LaunchedEffect(hostSheet) {
        if (hostSheet != PlayerSheet.None) {
            shownSheet = hostSheet
            sheetMounted = true
            sheetVisible = true
        } else if (sheetMounted) {
            sheetVisible = false
            kotlinx.coroutines.delay(com.github.tvbox.osc.mobile.ui.anim.AppMotion.Duration.toLong())
            sheetMounted = false
            shownSheet = PlayerSheet.None
        }
    }
    if (sheetMounted) {
        // 面板打开时系统返回键先关面板，不退出详情页（退出动画期间不拦截）
        if (hostSheet != PlayerSheet.None) {
            BackHandler { onOpenSheet(PlayerSheet.None) }
        }
        val sheetContent: @Composable () -> Unit = {
            // 播放器全部弹层恢复实底主题，不使用壁纸配色
            com.github.tvbox.osc.mobile.ui.wallpaper.BaseThemeOverlay {
            PlayerSheets(
                sheet = shownSheet,
                session = session,
                fullscreen = fullscreen,
                sources = sources,
                sourceIndex = sourceIndex,
                episodes = episodes,
                episodeIndex = episodeIndex,
                onSelectSource = onSelectSource,
                onSelectEpisode = onSelectEpisode,
                qualities = qualities,
                qualityIndex = qualityIndex,
                onSelectQuality = onSelectQuality,
                onToggleFullscreen = onToggleFullscreen,
                onToggleLock = { locked = !locked },
                onToggleOrientation = onToggleOrientation,
                onOpenSheet = onOpenSheet,
                onDismiss = { onOpenSheet(PlayerSheet.None) },
                showKey = showKey,
                episodeMeta = episodeMeta,
                subtitleTitle = title,
                subtitleAlternateTitle = subtitleAlternateTitle,
                subtitleYear = subtitleYear,
                visible = sheetVisible,
                sheetAnchorTop = sheetAnchorTop.takeUnless { fullscreen },
            )
            }
        }
        if (sheetAnchorTop != null && !fullscreen) {
            Dialog(
                onDismissRequest = { onOpenSheet(PlayerSheet.None) },
                properties = DialogProperties(
                    usePlatformDefaultWidth = false,
                    decorFitsSystemWindows = false,
                ),
            ) {
                Box(Modifier.fillMaxSize().zIndex(3f)) { sheetContent() }
            }
        } else {
            Box(Modifier.fillMaxSize().zIndex(3f)) { sheetContent() }
        }
    }
}

// ---------------------------------------------------------------- 封面

@Composable
private fun PosterLayer(poster: String, resolving: Boolean, canPlay: Boolean, onPlay: () -> Unit) {
    val cover = if (PlaybackPrefs.playerBackground) poster else ""
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (cover.isNotBlank()) {
            coil3.compose.AsyncImage(
                model = com.github.tvbox.osc.mobile.ui.image.rememberPicModel(cover),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.25f),
                            1f to Color.Black.copy(alpha = 0.45f),
                        ),
                    ),
            )
        }
        if (resolving) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.2.dp,
                modifier = Modifier.align(Alignment.Center).size(24.dp),
            )
        } else {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(ScrimBlack)
                    .clickableNoRipple(enabled = canPlay, onClick = onPlay),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = "播放",
                    tint = if (canPlay) Color.White else Color.White.copy(alpha = 0.4f),
                    modifier = Modifier.size(34.dp),
                )
            }
        }
    }
}

@Composable
private fun AudioVisualLayer(
    poster: String,
    lyric: String,
    nextLyric: String,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF101318)),
    ) {
        if (poster.isNotBlank()) {
            AsyncImage(
                model = rememberPicModel(poster),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.72f },
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.24f),
                        0.55f to Color.Black.copy(alpha = 0.42f),
                        1f to Color.Black.copy(alpha = 0.78f),
                    ),
                ),
            )
        }
        if (lyric.isNotBlank() || nextLyric.isNotBlank()) {
            Crossfade(
                targetState = lyric to nextLyric,
                animationSpec = androidx.compose.animation.core.tween(180),
                label = "ktvLyrics",
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 20.dp, end = 20.dp, bottom = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.34f))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) { (active, upcoming) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (active.isNotBlank()) {
                        Text(
                            text = active,
                            color = Color(0xFFFFE56B),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            style = TextStyle(shadow = textShadow()),
                        )
                    }
                    if (upcoming.isNotBlank()) {
                        Text(
                            text = upcoming,
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.padding(top = 3.dp),
                            style = TextStyle(shadow = textShadow()),
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 非全屏

@Composable
private fun InlineChrome(
    segmentAction: (@Composable () -> Unit)?,
    session: PlayerSession,
    dragging: Float,
    onDrag: (Float) -> Unit,
    onSeekCommit: (Long) -> Unit,
    title: String,
    meta: String,
    onBack: () -> Unit,
    showBack: Boolean = true,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    hasPrev: Boolean,
    hasNext: Boolean,
    onToggleFullscreen: () -> Unit,
    onPip: () -> Unit,
    onOpen: (PlayerSheet) -> Unit,
) {
    val shown = if (dragging >= 0f) dragging.toLong() else session.position
    val subtitle = session.videoSizeText.ifBlank { meta }

    // 操作条宽度按播放器自身宽度算：横屏分栏时播放器只占左栏，不能按屏宽
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val chromeWidth = maxWidth
        // 头部：纯图标玻璃按钮 + 标题 + 右上角操作条（无底衬，靠文字阴影保证可读）
        Row(
            Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(start = 14.dp, end = 14.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showBack) {
                ShadowIcon(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    label = "返回",
                    size = 36.dp,
                    iconSize = 20.dp,
                    onClick = onBack,
                )
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.15).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(shadow = textShadow()),
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        color = Color.White.copy(alpha = 0.66f),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                        style = TextStyle(shadow = textShadow(0x80000000)),
                    )
                }
            }
            Row(
                Modifier
                    .widthIn(max = (chromeWidth * 0.52f).coerceIn(120.dp, 240.dp))
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ShadowIcon(Icons.Rounded.Tv, "投屏", 32.dp, 18.dp) { onOpen(PlayerSheet.Cast) }
                ShadowIcon(Icons.Rounded.Link, "播放地址", 32.dp, 18.dp) { onOpen(PlayerSheet.Url) }
                if (session.canReparse) {
                    ShadowIcon(Icons.AutoMirrored.Rounded.AltRoute, "解析线路", 32.dp, 18.dp) { onOpen(PlayerSheet.Parse) }
                }
                ShadowIcon(
                    icon = if (session.engine == 1) Icons.Rounded.SmartDisplay else Icons.Rounded.SurroundSound,
                    label = "切换播放器",
                    size = 32.dp,
                    iconSize = 18.dp,
                ) { onOpen(PlayerSheet.Engine) }
                ShadowIcon(Icons.Rounded.Tune, "高级设置", 32.dp, 18.dp) { onOpen(PlayerSheet.Settings) }
            }
        }

        InlineTransport(
            session = session,
            hasPrev = hasPrev,
            hasNext = hasNext,
            onPrev = onPrev,
            onNext = onNext,
        )

        // 画中画入口：非全屏中央右侧，按钮/图标尺寸为 38/22
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 12.dp)
                .size(38.dp)
                .clip(CircleShape)
                .background(ScrimBlack)
                .clickableNoRipple(onClick = onPip),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.PictureInPictureAlt,
                contentDescription = "画中画",
                tint = Color.White,
                modifier = Modifier.size(22.dp),
            )
        }

        if (segmentAction != null) {
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 50.dp)) {
                segmentAction()
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TimeLabel(formatTime(shown), compact = false)
            Spacer(Modifier.width(8.dp))
            ProSlider(
                segments = session.visibleSegments,
                position = shown,
                duration = session.duration,
                buffered = session.buffered,
                trackHeight = 2.2.dp,
                thumbRadius = 6.dp,
                bufferedColor = Color(0x47FFFFFF),
                inactiveColor = Color(0x1FFFFFFF),
                onDrag = onDrag,
                onCommit = onSeekCommit,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            TimeLabel(formatTime(session.duration), compact = false)
            Spacer(Modifier.width(10.dp))
            ShadowIcon(Icons.Rounded.Subtitles, "弹幕设置", 36.dp, 18.dp) { onOpen(PlayerSheet.DanmakuSettings) }
            Spacer(Modifier.width(10.dp))
            ShadowIcon(
                icon = Icons.Rounded.AvTimer,
                label = "弹幕时延",
                size = 36.dp,
                iconSize = 18.dp,
                tint = if (session.danmakuOffsetMs != 0L) Color(0xFF9CCFFF) else Color.White,
            ) { onOpen(PlayerSheet.DanmakuDelay) }
            Spacer(Modifier.width(10.dp))
            ShadowIcon(Icons.Rounded.Fullscreen, "进入全屏", 36.dp, 18.dp) { onToggleFullscreen() }
        }
    }
}

/** 非全屏中央：悬浮两侧键 + 播放暂停 */
@Composable
private fun InlineTransport(
    session: PlayerSession,
    hasPrev: Boolean,
    hasNext: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        Modifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        FloatCircle(
            icon = if (hasPrev) Icons.Rounded.SkipPrevious else seekBackIcon(),
            label = if (hasPrev) "上一集" else "后退 ${PlaybackPrefs.seekStep} 秒",
            enabled = hasPrev || session.duration > 0,
            size = 44.dp,
            iconSize = 22.dp,
        ) {
            if (hasPrev) onPrev() else session.skipBack()
        }
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier
                .peekTooltip(if (session.playing) "暂停" else "播放")
                .size(58.dp)
                .clip(CircleShape)
                .background(ScrimBlack)
                .clickableNoRipple { session.togglePlay() },
            contentAlignment = Alignment.Center,
        ) {
            if (isBuffering(session)) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.2.dp,
                    modifier = Modifier.size(22.dp),
                )
            } else {
                Icon(
                    imageVector = if (session.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (session.playing) "暂停" else "播放",
                    tint = Color.White,
                    modifier = Modifier.size(if (session.playing) 34.dp else 36.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        FloatCircle(
            icon = if (hasNext) Icons.Rounded.SkipNext else seekForwardIcon(),
            label = if (hasNext) "下一集" else "前进 ${PlaybackPrefs.seekStep} 秒",
            enabled = hasNext || session.duration > 0,
            size = 44.dp,
            iconSize = 22.dp,
        ) {
            if (hasNext) onNext() else session.skipForward()
        }
    }
}

/** 播放中的二次缓冲（初始缓冲不转圈，交给封面层） */
internal fun isBuffering(session: PlayerSession): Boolean =
    (session.playState == VideoView.STATE_BUFFERING || session.playState == VideoView.STATE_PREPARING) &&
        (session.position > 0L || session.duration > 0L)

// ---------------------------------------------------------------- 全屏

@Composable
private fun FullscreenChrome(
    segmentAction: (@Composable () -> Unit)?,
    session: PlayerSession,
    statusTop: Dp,
    navBottom: Dp,
    dragging: Float,
    onDrag: (Float) -> Unit,
    onSeekCommit: (Long) -> Unit,
    title: String,
    meta: String,
    episodeName: String,
    tmdbLogoUrl: String = "",
    tmdbTitle: String = "",
    tmdbCast: List<com.github.tvbox.osc.mobile.data.DetailTmdbCast> = emptyList(),
    onOpenTmdbPerson: (Int, String?) -> Unit = { _, _ -> },
    tmdbId: Int = 0,
    onOpenTmdbPlot: () -> Unit = {},
    onBack: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    hasPrev: Boolean,
    hasNext: Boolean,
    onToggleFullscreen: () -> Unit,
    onLock: () -> Unit,
    onPip: () -> Unit,
    onOpen: (PlayerSheet) -> Unit,
) {
    val shown = if (dragging >= 0f) dragging.toLong() else session.position
    val clock = rememberClock()
    val battery = rememberBatteryLevel()
    val config = LocalConfiguration.current
    val compact = config.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT ||
        config.screenWidthDp < 840

    Column(Modifier.fillMaxSize()) {
        // 头部：状态行 + 标题行
        Column(
            Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.30f),
                        1f to Color.Transparent,
                    ),
                )
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(start = 8.dp, end = 10.dp, top = statusTop + 8.dp, bottom = 12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = clock,
                    color = Color.White,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(start = 6.dp),
                    style = TextStyle(shadow = textShadow()),
                )
                Text(
                    text = formatHeaderSpeed(session.tcpSpeed).orEmpty(),
                    color = Color.White.copy(alpha = 0.76f),
                    fontSize = 11.sp,
                    modifier = Modifier.padding(start = 10.dp),
                    style = TextStyle(shadow = textShadow(0x80000000)),
                )
                Spacer(Modifier.weight(1f))
                BatteryIndicator(level = battery)
            }
            Spacer(Modifier.height(5.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OverlayCircle(Icons.AutoMirrored.Rounded.ArrowBack, "退出全屏", 36.dp, 21.dp, onClick = onBack)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(shadow = textShadow(0xA6000000, 14f)),
                    )
                    val metaLine = listOfNotNull(
                        qualityBadge(session.videoSizeText),
                        if (abs(session.speed - 1f) > 0.001f) formatSpeedLabel(session.speed) else null,
                        episodeName.ifBlank { null },
                    ).joinToString("  ·  ")
                    if (metaLine.isNotBlank()) {
                        Text(
                            text = metaLine,
                            color = Color.White.copy(alpha = 0.64f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 3.dp),
                            style = TextStyle(shadow = textShadow(0x80000000)),
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Row(
                    Modifier
                        .widthIn(max = (config.screenWidthDp * 0.62f).coerceIn(160f, 360f).dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OverlayCircle(Icons.Rounded.PictureInPicture, "画中画", 36.dp, 21.dp, onClick = onPip)
                    OverlayCircleDm(
                        danmakuOn = session.danmakuOn,
                        size = 36.dp,
                        iconSize = 21.dp,
                        onClick = { session.toggleDanmaku() },
                    )
                    OverlayCircle(Icons.Rounded.Tv, "投屏", 36.dp, 21.dp) { onOpen(PlayerSheet.Cast) }
                    OverlayCircle(
                        icon = if (session.engine == 1) Icons.Rounded.SmartDisplay else Icons.Rounded.SurroundSound,
                        label = "切换播放器",
                        size = 36.dp,
                        iconSize = 21.dp,
                    ) { onOpen(PlayerSheet.Engine) }
                    OverlayCircle(Icons.Rounded.MoreHoriz, "高级设置", 36.dp, 21.dp) { onOpen(PlayerSheet.Settings) }
                }
            }
        }

        // 中央
        Box(Modifier.weight(1f).fillMaxWidth()) {
            FullscreenTransport(
                session = session,
                hasPrev = hasPrev,
                hasNext = hasNext,
                onPrev = onPrev,
                onNext = onNext,
                compact = compact,
            )
        }

        // 底部：进度行 + 快照卡 + dock
        Column(
            Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.42f),
                    ),
                )
                .padding(
                    start = 10.dp,
                    end = 10.dp,
                    top = 8.dp,
                    bottom = if (navBottom > 0.dp) navBottom + 6.dp else 14.dp,
                ),
        ) {
            Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                TimeLabel(formatTime(shown), compact = true)
                Spacer(Modifier.width(10.dp))
                ProSlider(
                    segments = session.visibleSegments,
                    position = shown,
                    duration = session.duration,
                    buffered = session.buffered,
                    trackHeight = 2.6.dp,
                    thumbRadius = 3.8.dp,
                    bufferedColor = Color(0x8AFFFFFF),
                    inactiveColor = Color(0x3DFFFFFF),
                    introSec = session.skipIntro,
                    outroSec = session.skipOutro,
                    onDrag = onDrag,
                    onCommit = onSeekCommit,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                TimeLabel(formatTime(session.duration), compact = true)
                segmentAction?.let { Spacer(Modifier.width(6.dp)); it() }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                // 左下角：有 TMDB 匹配时是「logo + 演员头像条」，
                // 否则回退源站快照卡
                val isPortraitFs = config.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
                val previewMaxWidth = (config.screenWidthDp * (if (isPortraitFs) 0.42f else 0.34f))
                    .coerceIn(120f, if (isPortraitFs) 280f else 420f).dp
                if (tmdbLogoUrl.isNotEmpty() || tmdbCast.isNotEmpty()) {
                    TmdbSnapshotRow(
                        logoUrl = tmdbLogoUrl,
                        title = tmdbTitle,
                        cast = tmdbCast,
                        compact = compact,
                        maxWidth = previewMaxWidth,
                        onOpenPerson = onOpenTmdbPerson,
                    )
                } else {
                    DetailSnapshotCard(title = title, episode = episodeName, meta = meta)
                }
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (session.engine == 2 && (session.discChapters.isNotEmpty() || session.discEditions.isNotEmpty())) {
                        DockIcon(Icons.Rounded.Bookmarks, "章节", compact) { onOpen(PlayerSheet.Disc) }
                    }
                    DockIcon(Icons.Rounded.FormatListBulleted, "选集", compact) { onOpen(PlayerSheet.Episodes) }
                    if (session.canReparse) {
                        DockIcon(Icons.AutoMirrored.Rounded.AltRoute, "解析线路", compact) { onOpen(PlayerSheet.Parse) }
                    }
                    if (session.hasDanmaku) {
                        DockIcon(
                            icon = Icons.Rounded.Timer,
                            label = "弹幕时延 ${session.formatDanmakuOffset(session.danmakuOffsetMs)}",
                            compact = compact,
                            active = session.danmakuOffsetMs != 0L,
                        ) { onOpen(PlayerSheet.DanmakuDelay) }
                    }
                    DockIcon(
                        icon = Icons.Rounded.NorthEast,
                        label = if (session.skipIntro > 0) "清除片头" else "设为片头",
                        compact = compact,
                        active = session.skipIntro > 0,
                    ) {
                        if (session.skipIntro > 0) {
                            session.setSkip(0, session.skipOutro)
                        } else {
                            session.setSkip((session.position / 1000L).toInt(), session.skipOutro)
                        }
                    }
                    DockIcon(
                        icon = Icons.Rounded.SouthEast,
                        label = if (session.skipOutro > 0) "清除片尾" else "设为片尾",
                        compact = compact,
                        active = session.skipOutro > 0,
                    ) {
                        if (session.skipOutro > 0) {
                            session.setSkip(session.skipIntro, 0)
                        } else {
                            val remain = ((session.duration - session.position) / 1000L).toInt()
                            session.setSkip(session.skipIntro, remain)
                        }
                    }
                    DockIcon(
                        icon = Icons.Rounded.Speed,
                        label = "倍速 ${formatSpeedLabel(session.speed)}",
                        compact = compact,
                    ) { onOpen(PlayerSheet.Speed) }
                    // 有 TMDB 匹配时的剧情按钮，放在倍速和画面之间
                    if (tmdbId != 0) {
                        DockIcon(Icons.Rounded.Info, "剧情", compact) { onOpenTmdbPlot() }
                    }
                    DockIcon(
                        icon = Icons.Rounded.AspectRatio,
                        label = "画面 ${PlayerHelper.getScaleName(session.scale)}",
                        compact = compact,
                    ) { onOpen(PlayerSheet.Scale) }
                    DockIcon(Icons.Rounded.CloseFullscreen, "退出全屏", compact) { onToggleFullscreen() }
                }
            }
        }
    }
}

/** 全屏中央：两侧 42/23 + 主键 58 */
@Composable
private fun FullscreenTransport(
    session: PlayerSession,
    hasPrev: Boolean,
    hasNext: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    compact: Boolean,
) {
    Row(
        Modifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(if (hasPrev) 42.dp else 44.dp)
                .clip(CircleShape)
                .background(ScrimBlack)
                .clickableNoRipple(enabled = hasPrev || session.duration > 0) {
                    if (hasPrev) onPrev() else session.skipBack()
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (hasPrev) Icons.Rounded.SkipPrevious else seekBackIcon(),
                contentDescription = if (hasPrev) "上一集" else "后退 ${PlaybackPrefs.seekStep} 秒",
                tint = if (hasPrev || session.duration > 0) Color.White else Color(0x47FFFFFF),
                modifier = Modifier.size(if (hasPrev) 23.dp else 24.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier
                .peekTooltip(if (session.playing) "暂停" else "播放")
                .size(58.dp)
                .clip(CircleShape)
                .background(ScrimBlack)
                .clickableNoRipple { session.togglePlay() },
            contentAlignment = Alignment.Center,
        ) {
            if (isBuffering(session)) {
                CircularProgressIndicator(
                    color = Color(0xF5FFFFFF),
                    strokeWidth = 2.3.dp,
                    modifier = Modifier.size(22.dp),
                )
            } else {
                Icon(
                    imageVector = if (session.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (session.playing) "暂停" else "播放",
                    tint = Color.White,
                    modifier = Modifier.size(if (session.playing) 29.dp else 31.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier
                .size(if (hasNext) 42.dp else 44.dp)
                .clip(CircleShape)
                .background(ScrimBlack)
                .clickableNoRipple(enabled = hasNext || session.duration > 0) {
                    if (hasNext) onNext() else session.skipForward()
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (hasNext) Icons.Rounded.SkipNext else seekForwardIcon(),
                contentDescription = if (hasNext) "下一集" else "前进 ${PlaybackPrefs.seekStep} 秒",
                tint = if (hasNext || session.duration > 0) Color.White else Color(0x47FFFFFF),
                modifier = Modifier.size(if (hasNext) 23.dp else 24.dp),
            )
        }
    }
}

// ---------------------------------------------------------------- 侧栏

/** 左右玻璃竖栏：左 = 锁定 + 弹幕搜索，右 = 截图 + 旋转（锁定时只留锁定） */
@Composable
private fun SideRails(
    visible: Boolean,
    locked: Boolean,
    onToggleLock: () -> Unit,
    onDanmakuSearch: () -> Unit,
    onScreenshot: () -> Unit,
    onRotate: () -> Unit,
) {
    // viewPadding.side > 0 ? side + 8 : 10 —— 横屏时避开挖孔/状态栏
    val systemBars = WindowInsets.systemBars.asPaddingValues()
    val cutout = WindowInsets.displayCutout.asPaddingValues()
    val sysLeft = systemBars.calculateLeftPadding(androidx.compose.ui.unit.LayoutDirection.Ltr)
    val sysRight = systemBars.calculateRightPadding(androidx.compose.ui.unit.LayoutDirection.Ltr)
    val cutLeft = cutout.calculateLeftPadding(androidx.compose.ui.unit.LayoutDirection.Ltr)
    val cutRight = cutout.calculateRightPadding(androidx.compose.ui.unit.LayoutDirection.Ltr)
    val leftInset = maxOf(sysLeft, cutLeft).let { if (it > 0.dp) it + 8.dp else 10.dp }
    val rightInset = maxOf(sysRight, cutRight).let { if (it > 0.dp) it + 8.dp else 10.dp }

    androidx.compose.animation.AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxSize()) {
            // 左栏
            Column(
                Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = leftInset)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(Color(0x5A404A54), Color(0x3020272E))))
                    .border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(24.dp))
                    .padding(5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                RailButton(
                    icon = if (locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                    label = if (locked) "解锁控件" else "锁定控件",
                    active = locked,
                    onClick = onToggleLock,
                )
                if (!locked) {
                    RailDivider()
                    RailButton(Icons.Rounded.ManageSearch, "弹幕搜索") { onDanmakuSearch() }
                }
            }
            // 右栏
            if (!locked) {
                Column(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = rightInset)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Brush.linearGradient(listOf(Color(0x5A404A54), Color(0x3020272E))))
                        .border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(24.dp))
                        .padding(5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    RailButton(Icons.Rounded.PhotoCamera, "截图") { onScreenshot() }
                    RailDivider()
                    RailButton(Icons.Rounded.ScreenRotation, "切换全屏方向") { onRotate() }
                }
            }
        }
    }
}

@Composable
private fun RailButton(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .peekTooltip(label)
            .size(38.dp)
            .clip(RoundedCornerShape(19.dp))
            .background(
                if (active) {
                    Brush.linearGradient(listOf(Color(0x4A55B8FF), Color(0x268EC5FF)))
                } else {
                    Brush.linearGradient(listOf(Color(0x08FFFFFF), Color(0x08FFFFFF)))
                },
            )
            .border(
                1.dp,
                if (active) Color(0x559ED1FF) else Color(0x14FFFFFF),
                RoundedCornerShape(19.dp),
            )
            .clickableNoRipple(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) ActiveIconTint else Color.White,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun RailDivider() {
    Box(
        Modifier
            .padding(vertical = 3.dp)
            .width(24.dp)
            .height(1.dp)
            .background(Color(0x14FFFFFF)),
    )
}

/** 锁定态：左下角「已锁定」胶囊 */
@Composable
private fun LockPill(navBottom: Dp, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .padding(start = 16.dp, end = 16.dp, bottom = navBottom + 18.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(ScrimBlack)
            .clickableNoRipple(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.LockOpen, contentDescription = "解锁", tint = Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("已锁定", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

// ---------------------------------------------------------------- 部件

/** 带阴影的纯图标按钮，用于非全屏行内按钮 */
@Composable
private fun ShadowIcon(
    icon: ImageVector,
    label: String,
    size: Dp,
    iconSize: Dp,
    tint: Color = Color.White,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .peekTooltip(label)
            .size(size)
            .clip(CircleShape)
            .clickableNoRipple(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

/** 黑 20% 底衬的圆形图标按钮，用于全屏头部 */
@Composable
private fun OverlayCircle(
    icon: ImageVector,
    label: String,
    size: Dp,
    iconSize: Dp,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .peekTooltip(label)
            .size(size)
            .clip(CircleShape)
            .background(
                if (active) {
                    Brush.linearGradient(listOf(ActiveBlueStart, ActiveBlueEnd))
                } else {
                    Brush.linearGradient(listOf(ScrimBlack, ScrimBlack))
                },
            )
            .clickableNoRipple(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) ActiveIconTint else Color.White,
            modifier = Modifier.size(iconSize),
        )
    }
}

/** 弹幕开关专用：图标使用 custom_icon 字体（dm_on / dm_off） */
@Composable
private fun OverlayCircleDm(
    danmakuOn: Boolean,
    size: Dp,
    iconSize: Dp,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .peekTooltip(if (danmakuOn) "关闭弹幕" else "开启弹幕")
            .size(size)
            .clip(CircleShape)
            .background(
                if (danmakuOn) {
                    Brush.linearGradient(listOf(ActiveBlueStart, ActiveBlueEnd))
                } else {
                    Brush.linearGradient(listOf(ScrimBlack, ScrimBlack))
                },
            )
            .clickableNoRipple(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (danmakuOn) {
            DmOnIcon(iconSize = iconSize, tint = ActiveIconTint)
        } else {
            DmOffIcon(iconSize = iconSize, tint = Color.White)
        }
    }
}

/** 非全屏悬浮圆键 */
@Composable
private fun FloatCircle(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    size: Dp,
    iconSize: Dp,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .peekTooltip(label)
            .size(size)
            .clip(CircleShape)
            .background(ScrimBlack)
            .clickableNoRipple(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (enabled) Color.White else Color(0x57FFFFFF),
            modifier = Modifier.size(iconSize),
        )
    }
}

/** 底部 dock 图标：只显示图标，label 仅语义；active 时蓝紫渐变 */
@Composable
private fun DockIcon(
    icon: ImageVector,
    label: String,
    compact: Boolean,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val size = if (compact) 40.dp else 44.dp
    val radius = if (compact) 15.dp else 17.dp
    Box(
        Modifier
            .peekTooltip(label)
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(
                if (active) {
                    Brush.linearGradient(listOf(ActiveBlueStart, ActiveBlueEnd))
                } else {
                    Brush.linearGradient(listOf(ScrimBlack, ScrimBlack))
                },
            )
            .clickableNoRipple(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) Color.White else Color(0xEBFFFFFF),
            modifier = Modifier.size(if (compact) 19.dp else 21.dp),
        )
    }
}

/**
 * 左下角 TMDB 快照行：
 * 50 高一行 = inset + 标题 logo（无 logo 时显示文字标题）+ gap + 圆形演员头像条；
 * 头像放不下时从尾部裁剪，logo 宽度在 [minLogoWidth, maxLogoWidthWithActors] 内自适应。
 */
@Composable
internal fun TmdbSnapshotRow(
    logoUrl: String,
    title: String,
    cast: List<com.github.tvbox.osc.mobile.data.DetailTmdbCast>,
    compact: Boolean,
    maxWidth: Dp,
    onOpenPerson: (Int, String?) -> Unit,
) {
    val avatarSize = if (compact) 32.dp else 36.dp
    val avatarGap = if (compact) 4.dp else 6.dp
    val logoToAvatarGap = if (compact) 6.dp else 8.dp
    val minLogoWidth = if (compact) 96.dp else 108.dp
    val maxLogoWidthWithActors = if (compact) 168.dp else 208.dp
    val titleGap = if (compact) 8.dp else 10.dp
    val inset = if (compact) 6.dp else 8.dp
    val showInlineTitle = logoUrl.isEmpty() && title.isNotEmpty()

    // 头像按剩余宽度裁剪，逐个去掉最后一个
    var actors = cast
    fun avatarsWidth(list: List<com.github.tvbox.osc.mobile.data.DetailTmdbCast>): Dp =
        if (list.isEmpty()) 0.dp else (avatarSize.value * list.size + avatarGap.value * (list.size - 1)).dp
    if (logoUrl.isNotEmpty()) {
        while (actors.isNotEmpty() &&
            maxWidth - inset - avatarsWidth(actors) - logoToAvatarGap < minLogoWidth
        ) {
            actors = actors.dropLast(1)
        }
    } else {
        val reserved = if (showInlineTitle) 72.dp else 0.dp
        while (actors.isNotEmpty() &&
            maxWidth - inset - reserved - (if (actors.isNotEmpty() && showInlineTitle) titleGap else 0.dp) - avatarsWidth(actors) < 0.dp
        ) {
            actors = actors.dropLast(1)
        }
    }

    val currentAvatarsWidth = avatarsWidth(actors)
    val logoWidth = when {
        logoUrl.isEmpty() -> 0.dp
        actors.isEmpty() -> (maxWidth - inset).coerceAtMost(if (compact) 280.dp else 360.dp)
        else -> (maxWidth - inset - currentAvatarsWidth - logoToAvatarGap).coerceIn(minLogoWidth, maxLogoWidthWithActors)
    }
    val logoHeight = if (compact) 42.dp else 48.dp

    // logo 实际宽度按图片宽高比收缩（Fit 后窄 logo 不占满盒子），
    // 头像紧跟 logo 的真实右缘而不是预留宽度的右缘
    var logoAspect by remember(logoUrl) { mutableStateOf<Float?>(null) }
    val logoPainter = if (logoUrl.isNotEmpty()) {
        coil3.compose.rememberAsyncImagePainter(rememberPicModel(logoUrl))
    } else null
    LaunchedEffect(logoPainter) {
        val size = logoPainter?.intrinsicSize ?: return@LaunchedEffect
        if (size.width > 0f && size.height > 0f) logoAspect = size.width / size.height
    }
    val renderedLogoWidth = logoAspect
        ?.let { (logoHeight.value * it).dp.coerceAtMost(logoWidth) }
        ?: logoWidth

    Row(
        Modifier.height(50.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(inset))
        if (logoUrl.isNotEmpty()) {
            TmdbPlayerLogoArt(
                logoUrl = logoUrl,
                painter = logoPainter,
                modifier = Modifier
                    .width(renderedLogoWidth)
                    .height(logoHeight),
            )
        }
        if (logoUrl.isNotEmpty() && actors.isNotEmpty()) Spacer(Modifier.width(logoToAvatarGap))
        if (showInlineTitle) {
            Text(
                title,
                color = Color.White.copy(alpha = 0.96f),
                fontSize = if (compact) 12.6.sp else 13.4.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.18).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width((maxWidth - inset - currentAvatarsWidth - if (actors.isNotEmpty()) titleGap else 0.dp).coerceAtLeast(72.dp)),
            )
            if (actors.isNotEmpty()) Spacer(Modifier.width(titleGap))
        }
        actors.forEachIndexed { index, actor ->
            if (index > 0) Spacer(Modifier.width(avatarGap))
            TmdbCastAvatar(actor = actor, size = avatarSize, onOpenPerson = onOpenPerson)
        }
    }
}

/** TMDB 标题 logo：上层原图 + 下层黑色剪影模糊投影 */
@Composable
private fun TmdbPlayerLogoArt(
    logoUrl: String,
    painter: coil3.compose.AsyncImagePainter?,
    modifier: Modifier,
) {
    Box(modifier) {
        val shadowModifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = 3.dp.toPx()
                alpha = 0.3f
            }
            .blur(7.dp)
        if (painter != null) {
            androidx.compose.foundation.Image(
                painter = painter,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                alignment = Alignment.CenterStart,
                colorFilter = ColorFilter.tint(Color.Black, BlendMode.SrcIn),
                modifier = shadowModifier,
            )
            androidx.compose.foundation.Image(
                painter = painter,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                alignment = Alignment.CenterStart,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 0.96f },
            )
        } else {
            AsyncImage(
                model = rememberPicModel(logoUrl),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                alignment = Alignment.CenterStart,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** 水印位置：0 左下，1 左上，2 右下，3 右上 */
internal fun watermarkAlignment(corner: Int): Alignment = when (corner) {
    1 -> Alignment.TopStart
    2 -> Alignment.BottomEnd
    3 -> Alignment.TopEnd
    else -> Alignment.BottomStart
}

/** 全屏控件收起后的 logo 水印：位置、大小、深浅来自 TMDB 设置 */
@Composable
private fun TmdbLogoWatermark(
    logoUrl: String,
    statusTop: Dp,
    navBottom: Dp,
    corner: Int,
) {
    val onTop = corner == 1 || corner == 3
    TmdbWatermarkLogo(
        logoUrl = logoUrl,
        height = TmdbStore.playerWatermarkSize.dp,
        opacity = TmdbStore.playerWatermarkAlpha / 100f,
        modifier = Modifier
            .padding(horizontal = 20.dp)
            .padding(top = if (onTop) statusTop + 24.dp else 0.dp, bottom = if (onTop) 0.dp else navBottom + 28.dp),
    )
}

/** 水印 logo：原图 + 一层淡黑影，宽度跟着图片比例走 */
@Composable
internal fun TmdbWatermarkLogo(
    logoUrl: String,
    height: Dp,
    opacity: Float,
    modifier: Modifier = Modifier,
) {
    val model = rememberPicModel(logoUrl)
    Box(modifier) {
        AsyncImage(
            model = model,
            contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
            colorFilter = ColorFilter.tint(Color.Black, BlendMode.SrcIn),
            modifier = Modifier
                .height(height)
                .graphicsLayer {
                    translationY = 2.dp.toPx()
                    alpha = opacity * 0.55f
                }
                .blur(6.dp),
        )
        AsyncImage(
            model = model,
            contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
            modifier = Modifier
                .height(height)
                .graphicsLayer { alpha = opacity },
        )
    }
}

/** 演员头像：圆形 + 白描边 + 投影，点击打开人物弹窗 */
@Composable
private fun TmdbCastAvatar(
    actor: com.github.tvbox.osc.mobile.data.DetailTmdbCast,
    size: Dp,
    onOpenPerson: (Int, String?) -> Unit,
) {
    Box(
        Modifier
            .size(size)
            .shadow(8.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.16f), spotColor = Color.Black.copy(alpha = 0.16f))
            .clip(CircleShape)
            .border(1.1.dp, Color(0xCCFFFFFF), CircleShape)
            .clickable { onOpenPerson(actor.id, actor.name) }
            .background(Color.White.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center,
    ) {
        val url = com.github.tvbox.osc.mobile.tmdb.TmdbApi.getImageUrl(actor.profilePath, "w185")
        if (url.isNotEmpty()) {
            AsyncImage(
                model = rememberPicModel(url),
                contentDescription = actor.name,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                Icons.Rounded.Person,
                contentDescription = actor.name,
                tint = Color.White.copy(alpha = 0.72f),
                modifier = Modifier.size(size * 0.46f),
            )
        }
    }
}

/** 底部左侧影片快照卡 */
@Composable
private fun DetailSnapshotCard(title: String, episode: String, meta: String) {    Row(
        Modifier
            .widthIn(max = 300.dp)
            .height(50.dp)
            .clip(RoundedCornerShape(25.dp))
            .background(Brush.linearGradient(listOf(Color(0x331F252C), Color(0x22101317))))
            .border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(25.dp))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Color(0x1AFFFFFF))
                .border(1.dp, Color(0x1AFFFFFF), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Movie,
                contentDescription = null,
                tint = Color(0xDBFFFFFF),
                modifier = Modifier.size(15.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Column {
            Text(
                text = if (episode.isBlank()) title else "$title · $episode",
                color = Color(0xF5FFFFFF),
                fontSize = 12.4.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.15).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    color = Color(0xADFFFFFF),
                    fontSize = 9.8.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 自绘电量指示：百分比 + 电池框 */
@Composable
private fun BatteryIndicator(level: Int) {
    val isLow = level in 1..19
    val color = if (isLow) Color(0xFFFF3B30) else Color.White.copy(alpha = 0.92f)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "$level%",
            color = color,
            fontSize = 11.sp,
            style = TextStyle(shadow = textShadow(0x80000000)),
        )
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier
                .size(width = 24.dp, height = 12.dp)
                .border(1.4.dp, color.copy(alpha = 0.85f), RoundedCornerShape(3.dp))
                .padding(1.4.dp),
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(level.coerceIn(0, 100) / 100f)
                    .background(color, RoundedCornerShape(1.2.dp)),
            )
        }
        Box(
            Modifier
                .padding(start = 2.dp)
                .size(width = 2.dp, height = 6.dp)
                .background(color.copy(alpha = 0.85f), RoundedCornerShape(999.dp)),
        )
    }
}

@Composable
private fun TimeLabel(text: String, compact: Boolean) {
    Text(
        text = text,
        color = Color.White.copy(alpha = if (compact) 0.74f else 0.72f),
        fontSize = if (compact) 10.5.sp else 11.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        style = TextStyle(shadow = textShadow(0x99000000)),
    )
}

internal fun textShadow(color: Long = 0x99000000, blur: Float = 10f): androidx.compose.ui.graphics.Shadow =
    androidx.compose.ui.graphics.Shadow(
        color = Color(color),
        offset = Offset(0f, 1f),
        blurRadius = blur,
    )

/**
 * 分辨率显示：原样给出「宽×高」像素（如 1920×1080）；未知时显示「未知」。
 * 影院控件用它替代画质分级，让用户看到真实像素。
 */
internal fun resolutionLabel(videoSizeText: String): String =
    videoSizeText.trim().ifBlank { "未知" }.replace('x', '×').replace('X', '×')

/** "1920×1080" → "1080P"；不够 720P 返回 null */
internal fun qualityBadge(videoSizeText: String): String? {
    if (videoSizeText.isBlank()) return null
    val numbers = videoSizeText.split("×", "x", "X").mapNotNull { it.trim().toIntOrNull() }
    if (numbers.size < 2) return null
    val longest = numbers.max()
    return when {
        longest >= 3840 -> "4K"
        longest >= 2560 -> "2K"
        longest >= 1920 -> "1080P"
        longest >= 1280 -> "720P"
        else -> null
    }
}

// ---------------------------------------------------------------- 进度条

/**
 * 进度条：全屏/非全屏两套轨道参数，片头片尾区间画蓝色渐变带和边界线。
 */
@Composable
private fun ProSlider(
    position: Long,
    duration: Long,
    buffered: Int,
    trackHeight: Dp,
    thumbRadius: Dp,
    bufferedColor: Color,
    inactiveColor: Color,
    segments: List<com.github.tvbox.osc.mobile.data.Segment> = emptyList(),
    introSec: Int = 0,
    outroSec: Int = 0,
    onDrag: (Float) -> Unit,
    onCommit: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val total = duration.coerceAtLeast(1L)
    var localFraction by remember { mutableFloatStateOf(-1f) }
    val fraction = if (localFraction >= 0f) localFraction else (position.toFloat() / total).coerceIn(0f, 1f)
    val showSkip = duration > 0 && (introSec > 0 || outroSec > 0)
    // 有片头片尾标记时，轨道上方留 26dp 给时间胶囊，避免压住进度条
    val height = (thumbRadius * 2 + if (showSkip) 38.dp else 12.dp).coerceIn(28.dp, 56.dp)
    val introFraction = if (duration > 0) (introSec * 1000f / duration).coerceIn(0f, 1f) else 0f
    val outroStart = if (duration > 0) ((duration - outroSec * 1000f) / duration).coerceIn(0f, 1f) else 1f

    Box(modifier.fillMaxWidth().height(height).testTag("playerSeekBar")) {
        // 片头/片尾时间标签：占轨道上方的独立一档，按分数定位，首尾自动收边。
        // matchParentSize 撑满外层盒，标签区在顶、轨道贴底，互不重叠
        if (showSkip) {
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.matchParentSize()) {
                val density = androidx.compose.ui.platform.LocalDensity.current
                if (introSec > 0) {
                    val labelWidth = with(density) { 54.dp.toPx() }
                    val offsetDp = with(density) {
                        val maxOffset = (maxWidth.toPx() - labelWidth).coerceAtLeast(0f)
                        ((maxWidth.toPx() * introFraction - labelWidth / 2f)
                            .coerceIn(0f, maxOffset)).toDp()
                    }
                    SkipBoundaryLabel(
                        label = formatTime(introSec * 1000L),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .offset(x = offsetDp),
                    )
                }
                if (outroSec > 0) {
                    val labelWidth = with(density) { 54.dp.toPx() }
                    val offsetDp = with(density) {
                        val maxOffset = (maxWidth.toPx() - labelWidth).coerceAtLeast(0f)
                        ((maxWidth.toPx() * outroStart - labelWidth / 2f)
                            .coerceIn(0f, maxOffset)).toDp()
                    }
                    SkipBoundaryLabel(
                        label = formatTime((duration - outroSec * 1000L).coerceAtLeast(0L)),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .offset(x = offsetDp),
                    )
                }
                Canvas(
                    Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .height(thumbRadius * 2 + 12.dp)
                        .pointerInput(total) {
                            detectTapGestures { offset ->
                                val f = (offset.x / size.width).coerceIn(0f, 1f)
                                onCommit((total * f).toLong())
                            }
                        }
                        .pointerInput(total) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    localFraction = (offset.x / size.width).coerceIn(0f, 1f)
                                    onDrag(total * localFraction)
                                },
                                onDragEnd = {
                                    if (localFraction >= 0f) onCommit((total * localFraction).toLong())
                                    localFraction = -1f
                                },
                                onDragCancel = { localFraction = -1f },
                                onDrag = { change, _ ->
                                    val f = (change.position.x / size.width).coerceIn(0f, 1f)
                                    localFraction = f
                                    onDrag(total * f)
                                },
                            )
                        },
                ) {
                    val centerY = size.height / 2f
                    val track = trackHeight.toPx()
                    val radius = thumbRadius.toPx()
                    val laneHalf = (track / 2f) + 3.dp.toPx()

                    drawLine(inactiveColor, Offset(0f, centerY), Offset(size.width, centerY), track, StrokeCap.Round)
                    drawLine(
                        bufferedColor,
                        Offset(0f, centerY),
                        Offset(size.width * (buffered / 100f), centerY),
                        track,
                        StrokeCap.Round,
                    )
                    // 片头区间：蓝色渐变带
                    if (introSec > 0 && introFraction > 0f) {
                        drawSkipZone(0f, introFraction, centerY, laneHalf, Color(0x469AD7FF), Color(0x269AD7FF))
                        drawBoundary(introFraction, centerY, laneHalf, Color(0xFFBDE7FF))
                    }
                    // 片尾区间：白色渐变带
                    if (outroSec > 0 && outroStart < 1f) {
                        drawSkipZone(outroStart, 1f, centerY, laneHalf, Color(0x1EFFFFFF), Color(0x3AFFFFFF))
                        drawBoundary(outroStart, centerY, laneHalf, Color.White)
                    }
                    drawLine(
                        Color.White,
                        Offset(0f, centerY),
                        Offset(size.width * fraction, centerY),
                        track,
                        StrokeCap.Round,
                    )
                    drawSegments(segments, duration, centerY)
                    drawCircle(
                        Color.White,
                        radius,
                        Offset(sliderThumbX(fraction, radius), centerY),
                    )
                }
            }
        } else {
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.CenterStart)
                    .height(thumbRadius * 2 + 12.dp)
                    .pointerInput(total) {
                        detectTapGestures { offset ->
                            val f = (offset.x / size.width).coerceIn(0f, 1f)
                            onCommit((total * f).toLong())
                        }
                    }
                    .pointerInput(total) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                localFraction = (offset.x / size.width).coerceIn(0f, 1f)
                                onDrag(total * localFraction)
                            },
                            onDragEnd = {
                                if (localFraction >= 0f) onCommit((total * localFraction).toLong())
                                localFraction = -1f
                            },
                            onDragCancel = { localFraction = -1f },
                            onDrag = { change, _ ->
                                val f = (change.position.x / size.width).coerceIn(0f, 1f)
                                localFraction = f
                                onDrag(total * f)
                            },
                        )
                    },
            ) {
                val centerY = size.height / 2f
                val track = trackHeight.toPx()
                val radius = thumbRadius.toPx()
                drawLine(inactiveColor, Offset(0f, centerY), Offset(size.width, centerY), track, StrokeCap.Round)
                drawLine(
                    bufferedColor,
                    Offset(0f, centerY),
                    Offset(size.width * (buffered / 100f), centerY),
                    track,
                    StrokeCap.Round,
                )
                drawLine(
                    Color.White,
                    Offset(0f, centerY),
                    Offset(size.width * fraction, centerY),
                    track,
                    StrokeCap.Round,
                )
                drawSegments(segments, duration, centerY)
                drawCircle(
                    Color.White,
                    radius,
                    Offset(sliderThumbX(fraction, radius), centerY),
                )
            }
        }
    }
}

internal fun androidx.compose.ui.graphics.drawscope.DrawScope.sliderThumbX(
    fraction: Float,
    radius: Float,
): Float {
    val width = size.width
    return if (width <= radius * 2f) width / 2f
    else (width * fraction).coerceIn(radius, width - radius)
}

internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSkipZone(
    startFraction: Float,
    endFraction: Float,
    centerY: Float,
    laneHalf: Float,
    startColor: Color,
    endColor: Color,
) {
    val left = size.width * startFraction
    val right = size.width * endFraction
    if (right - left <= 1f) return
    val brush = Brush.horizontalGradient(listOf(startColor, endColor), left, right)
    drawRoundRect(
        brush = brush,
        topLeft = Offset(left, centerY - laneHalf),
        size = androidx.compose.ui.geometry.Size(right - left, laneHalf * 2),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
    )
}

internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBoundary(
    fraction: Float,
    centerY: Float,
    laneHalf: Float,
    color: Color,
) {
    val x = size.width * fraction
    drawLine(color.copy(alpha = 0.28f), Offset(x, centerY - laneHalf - 2.dp.toPx()), Offset(x, centerY + laneHalf + 2.dp.toPx()), 5.dp.toPx())
    drawLine(color, Offset(x, centerY - laneHalf - 2.dp.toPx()), Offset(x, centerY + laneHalf + 2.dp.toPx()), 1.8.dp.toPx())
}

/** 轨道上方的片头/片尾时刻胶囊 */
@Composable
private fun SkipBoundaryLabel(
    label: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0x660B0D10))
            .border(1.dp, Color(0x24FFFFFF), RoundedCornerShape(999.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.9f),
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------- 手势

@Composable
private fun GestureLayer(
    session: PlayerSession,
    enabled: Boolean,
    fullscreen: Boolean,
    onToggleControls: () -> Unit,
    onHud: (GestureHud) -> Unit,
    onSeekPreview: (Long) -> Unit,
    onSeekCommit: (Long) -> Unit,
    onToggleFullscreen: () -> Unit,
) {
    val context = LocalContext.current
    val audio = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val brightness = rememberPlayerBrightness()

    Box(
        Modifier
            .fillMaxSize()
            // 长按临时倍速：放在最前并在 Initial pass 观察/消费，
            // 触发后吃掉事件，避免和点按、拖动快进互相干扰
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var boosted = false
                    var distance = 0f
                    var lastPos = down.position
                    val slop = viewConfiguration.touchSlop
                    while (true) {
                        val event = if (boosted) {
                            awaitPointerEvent(PointerEventPass.Initial)
                        } else {
                            // 鼠标/手指按住完全不动不会产生 move 事件，必须靠超时推进判定
                            withTimeoutOrNull(100L) { awaitPointerEvent(PointerEventPass.Initial) }
                        }
                        if (event == null) {
                            if (SystemClock.uptimeMillis() - down.uptimeMillis >= 500L) {
                                boosted = true
                                session.applyBoost(true)
                            }
                            continue
                        }
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null) {
                            if (event.changes.all { !it.pressed }) break
                            continue
                        }
                        if (!change.pressed) {
                            if (boosted) {
                                change.consume()
                                session.applyBoost(false)
                            }
                            break
                        }
                        distance += (change.position - lastPos).getDistance()
                        lastPos = change.position
                        if (boosted) {
                            change.consume()
                        } else {
                            // 事件被控件自己的长按气泡消费了：这次按在按钮上，不加速
                            if (change.isConsumed) break
                            if (distance > slop) break
                            if (change.uptimeMillis - down.uptimeMillis >= 500L) {
                                boosted = true
                                session.applyBoost(true)
                            }
                        }
                    }
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onTap = { onToggleControls() },
                    onDoubleTap = { offset ->
                        // 双击模式 1：左三分之一快退、右三分之一快进，中间播放/暂停
                        val third = size.width / 3f
                        when {
                            PlaybackPrefs.doubleTap == 1 && offset.x < third -> {
                                session.skipBack()
                                onHud(GestureHud(seekBackIcon(), "后退 ${PlaybackPrefs.seekStep} 秒", -1f))
                            }
                            PlaybackPrefs.doubleTap == 1 && offset.x > size.width - third -> {
                                session.skipForward()
                                onHud(GestureHud(seekForwardIcon(), "前进 ${PlaybackPrefs.seekStep} 秒", -1f))
                            }
                            else -> session.togglePlay()
                        }
                    },
                )
            }
            .pointerInput(enabled, fullscreen, brightness) {
                if (!enabled) return@pointerInput
                var mode = 0 // 1 进度 2 亮度 3 音量 4 全屏
                var start = Offset.Zero
                var startPosition = 0L
                var totalDrag = Offset.Zero
                var startLevel = 0f
                var level = 0f
                var seekTarget = 0L
                var lastAppliedLevel = Float.NaN
                var lastAppliedVolume = -1
                var lastHudPercent = -1
                detectDragGestures(
                    onDragStart = { offset ->
                        mode = 0
                        start = offset
                        startPosition = session.position
                        totalDrag = Offset.Zero
                        seekTarget = startPosition
                        lastAppliedLevel = Float.NaN
                        lastAppliedVolume = -1
                        lastHudPercent = -1
                        startLevel = when {
                            offset.x < size.width / 3f -> brightness.gestureStart
                            offset.x > size.width * 2 / 3f -> {
                                val max = audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 1
                                (audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0) / max.toFloat()
                            }
                            else -> 0f
                        }
                        level = startLevel
                    },
                    onDragEnd = {
                        when (mode) {
                            1 -> onSeekCommit(seekTarget)
                            2 -> brightness.set(level.coerceIn(0.02f, 1f))
                            3 -> applyVolume(audio, level)
                        }
                        totalDrag = Offset.Zero
                        startLevel = 0f
                        level = 0f
                        seekTarget = 0L
                        lastAppliedLevel = Float.NaN
                        lastAppliedVolume = -1
                        lastHudPercent = -1
                        mode = 0
                    },
                    onDragCancel = {
                        totalDrag = Offset.Zero
                        startLevel = 0f
                        level = 0f
                        seekTarget = 0L
                        lastAppliedLevel = Float.NaN
                        lastAppliedVolume = -1
                        lastHudPercent = -1
                        mode = 0
                    },
                    onDrag = { change, drag ->
                        change.consume()
                        if (start.x < 40f || start.x > size.width - 40f) return@detectDragGestures
                        totalDrag += drag
                        if (mode == 0) {
                            val dx = change.position.x - start.x
                            val dy = change.position.y - start.y
                            mode = when {
                                abs(dx) > abs(dy) * 3 && abs(dx) > 12f ->
                                    if (PlaybackPrefs.gestureSeek) 1 else 0
                                abs(dy) > abs(dx) * 3 && abs(dy) > 12f ->
                                    when {
                                        change.position.x < size.width / 3f -> if (PlaybackPrefs.gestureLevel) 2 else 0
                                        change.position.x > size.width * 2 / 3f -> if (PlaybackPrefs.gestureLevel) 3 else 0
                                        else -> 4
                                    }
                                else -> 0
                            }
                        }
                        when (mode) {
                            1 -> {
                                val total = session.duration.coerceAtLeast(1L)
                                level = totalDrag.x / size.width
                                level = level.coerceIn(
                                    -startPosition.toFloat() / total,
                                    1f - startPosition.toFloat() / total,
                                )
                                seekTarget = (startPosition + level * total).toLong()
                                onSeekPreview(seekTarget)
                                onHud(
                                    GestureHud(
                                        Icons.Rounded.PlayArrow,
                                        "${formatTime(startPosition)} → ${formatTime(seekTarget)}",
                                        (startPosition + level * total) / total,
                                    ),
                                )
                            }

                            2 -> {
                                level = (startLevel - totalDrag.y / size.height).coerceIn(0f, 1f)
                                val percent = (level * 100).roundToInt()
                                if (lastAppliedLevel.isNaN() || abs(level - lastAppliedLevel) >= 0.005f) {
                                    brightness.set(level.coerceIn(0.02f, 1f))
                                    lastAppliedLevel = level
                                }
                                if (percent != lastHudPercent) {
                                    onHud(GestureHud(Icons.Rounded.BrightnessHigh, "亮度 ${percent}%", level))
                                    lastHudPercent = percent
                                }
                            }

                            3 -> {
                                level = (startLevel - totalDrag.y / size.height).coerceIn(0f, 1f)
                                val percent = (level * 100).roundToInt()
                                val max = audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 1
                                val target = (level * max).roundToInt()
                                if (target != lastAppliedVolume) {
                                    applyVolume(audio, level)
                                    lastAppliedVolume = target
                                }
                                if (percent != lastHudPercent) {
                                    onHud(GestureHud(Icons.Rounded.VolumeUp, "音量 ${percent}%", level))
                                    lastHudPercent = percent
                                }
                            }

                            4 -> {
                                val dy = change.position.y - start.y
                                if (abs(dy) > size.height * 0.08f) {
                                    onToggleFullscreen()
                                    mode = 0
                                }
                            }
                        }
                    },
                )
            },
    )
}

private fun applyVolume(audio: AudioManager?, value: Float) {
    audio ?: return
    val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    val target = (value * max).roundToInt().coerceIn(0, max)
    audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
}

@Composable
private fun GestureHudView(hud: GestureHud) {
    Box(
        Modifier
            .fillMaxSize()
            .padding(bottom = 40.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black.copy(alpha = 0.55f))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(hud.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(hud.label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            // progress < 0：一次性提示（双击快进快退），不画进度条
            if (hud.progress >= 0f) {
            Spacer(Modifier.width(10.dp))
            Canvas(Modifier.width(72.dp).height(4.dp)) {
                drawLine(
                    Color.White.copy(alpha = 0.24f),
                    Offset(0f, size.height / 2f),
                    Offset(size.width, size.height / 2f),
                    strokeWidth = size.height,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    Color.White,
                    Offset(0f, size.height / 2f),
                    Offset(size.width * hud.progress.coerceIn(0f, 1f), size.height / 2f),
                    strokeWidth = size.height,
                    cap = StrokeCap.Round,
                )
            }
            }
        }
    }
}

// ---------------------------------------------------------------- 屏显

@Composable
private fun OsdCorners(session: PlayerSession, safeInsets: WindowInsets) {
    val size = session.osdFontSize.sp
    // 上下两行各自分配宽度，右侧状态优先占位，长标题不能盖住时钟。
    val clock = rememberClock(withSeconds = true)
    val pad = 12.dp
    Box(Modifier.fillMaxSize().windowInsetsPadding(safeInsets).clipToBounds().padding(pad)) {
        Row(
            Modifier.fillMaxWidth().align(Alignment.TopCenter),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                Modifier.weight(1f).clipToBounds(),
            ) {
                if (session.osdTitle) {
                    Text(
                        text = osdDisplayTitle(session.title),
                        color = Color.White,
                        fontSize = size,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (session.videoSizeText.isNotBlank()) {
                        Text(
                            text = session.videoSizeText,
                            color = Color.White,
                            fontSize = (session.osdFontSize - 1).coerceAtLeast(8).sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (session.osdTime) {
                Text(
                    text = clock,
                    color = Color.White,
                    fontSize = size,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().align(Alignment.BottomCenter),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (session.osdProgress) {
                Text(
                    text = "${formatTime(session.position)}/${formatTime(session.duration)}",
                    color = Color.White,
                    fontSize = size,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (session.osdSpeed) {
                Text(
                    text = formatOsdSpeed(session.tcpSpeed),
                    color = Color.White,
                    fontSize = size,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/** 部分电影源将相同文件名同时作为片名和集名，只在屏显中去掉重复部分。 */
private fun osdDisplayTitle(title: String): String {
    val name = title.substringBefore(" · ").trim()
    val episode = title.substringAfter(" · ", "").trim()
    return if (episode.equals(name, ignoreCase = true)) name else title.trim()
}

// ---------------------------------------------------------------- 工具

@Composable
internal fun rememberClock(withSeconds: Boolean = false): String {
    var text by remember { mutableStateOf("") }
    LaunchedEffect(withSeconds) {
        val format = SimpleDateFormat(if (withSeconds) "HH:mm:ss" else "HH:mm", Locale.getDefault())
        while (true) {
            text = format.format(Date())
            delay(if (withSeconds) 500 else 1000)
        }
    }
    return text
}

@Composable
internal fun rememberBatteryLevel(): Int {
    val context = LocalContext.current
    var level by remember { mutableIntStateOf(-1) }
    LaunchedEffect(Unit) {
        while (true) {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val raw = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            if (raw >= 0 && scale > 0) level = raw * 100 / scale
            delay(20_000)
        }
    }
    return if (level < 0) 0 else level
}

/** 快退/快进图标跟随设置里的步长 */
internal fun seekBackIcon(): ImageVector = when (PlaybackPrefs.seekStep) {
    5 -> Icons.Rounded.Replay5
    30 -> Icons.Rounded.Replay30
    10 -> Icons.Rounded.Replay10
    else -> Icons.Rounded.FastRewind
}

internal fun seekForwardIcon(): ImageVector = when (PlaybackPrefs.seekStep) {
    5 -> Icons.Rounded.Forward5
    30 -> Icons.Rounded.Forward30
    10 -> Icons.Rounded.Forward10
    else -> Icons.Rounded.FastForward
}

internal fun formatTime(ms: Long): String {
    if (ms <= 0L) return "00:00"
    val total = (ms / 1000).toInt()
    val hour = total / 3600
    val minute = (total % 3600) / 60
    val second = total % 60
    return if (hour > 0) "%d:%02d:%02d".format(hour, minute, second) else "%02d:%02d".format(minute, second)
}

internal fun formatSpeedLabel(value: Float): String =
    if (value == 1f) "1x" else if (value == value.toInt().toFloat()) "${value.toInt()}x" else "${value}x"

private val SpeedUnits = listOf("B/s", "KB/s", "MB/s", "GB/s")

/** 头部网速：单位前带空格，>=100 取整否则一位小数；0 时不显示 */
internal fun formatHeaderSpeed(bytesPerSecond: Long): String? {
    if (bytesPerSecond <= 0L) return null
    var speed = bytesPerSecond.toFloat()
    var unit = 0
    while (speed >= 1024f && unit < SpeedUnits.lastIndex) {
        speed /= 1024f
        unit++
    }
    return "${if (speed >= 100f) "%.0f".format(speed) else "%.1f".format(speed)} ${SpeedUnits[unit]}"
}

/** 屏显网速：无空格，<1 两位小数、<10 一位、其余取整；0 显示 0B/s */
internal fun formatOsdSpeed(bytesPerSecond: Long): String {
    if (bytesPerSecond <= 0L) return "0B/s"
    var speed = bytesPerSecond.toFloat()
    var unit = 0
    while (speed >= 1024f && unit < SpeedUnits.lastIndex) {
        speed /= 1024f
        unit++
    }
    val text = when {
        speed < 1f -> "%.2f".format(speed)
        speed < 10f -> "%.1f".format(speed)
        else -> "%.0f".format(speed)
    }
    return "$text${SpeedUnits[unit]}"
}

internal fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

internal fun Modifier.clickableNoRipple(enabled: Boolean = true, onClick: () -> Unit): Modifier =
    this.clickable(
        enabled = enabled,
        indication = null,
        interactionSource = MutableInteractionSource(),
        onClick = onClick,
    )
