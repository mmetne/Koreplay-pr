package com.github.tvbox.osc.mobile.ui.detail

import com.github.tvbox.osc.mobile.ui.theme.detailTitleFontSize
import com.github.tvbox.osc.mobile.ui.theme.detailTitleLineHeight

import com.github.tvbox.osc.mobile.ui.player.rememberFullscreenRotation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.zIndex
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withTimeoutOrNull
import androidx.core.view.WindowCompat
import com.github.tvbox.osc.mobile.ui.player.DmOffIcon
import com.github.tvbox.osc.mobile.ui.player.DmOnIcon
import com.github.tvbox.osc.mobile.ui.player.PlayerHost
import com.github.tvbox.osc.mobile.ui.player.PlayerSheet
import com.github.tvbox.osc.mobile.ui.player.PlayerSheets
import com.github.tvbox.osc.mobile.ui.player.PlayerSession
import com.github.tvbox.osc.mobile.ui.player.EpisodeNameOverlay
import com.github.tvbox.osc.mobile.ui.player.LocalPlayerPanelInline
import com.github.tvbox.osc.mobile.ui.player.isPagePanel
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import com.github.tvbox.osc.mobile.ui.anim.AppMotion
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import com.github.tvbox.osc.mobile.ui.player.EpisodesPerPage
import com.github.tvbox.osc.mobile.ui.player.episodeRangeLabel
import com.github.tvbox.osc.mobile.ui.player.rememberEpisodePanelPaging
import com.github.tvbox.osc.mobile.ui.player.rememberSelectionRowState
import com.github.tvbox.osc.mobile.ui.player.revealEpisode
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ManageSearch
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Source
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.github.tvbox.osc.mobile.data.DetailInfo
import com.github.tvbox.osc.mobile.data.DetailUiState
import com.github.tvbox.osc.mobile.data.PlayRequest
import com.github.tvbox.osc.mobile.data.Episode
import com.github.tvbox.osc.mobile.data.EpisodeDisplayMode
import com.github.tvbox.osc.mobile.data.episodeLabel
import com.github.tvbox.osc.mobile.data.LoadPhase
import com.github.tvbox.osc.mobile.data.PlaySource
import com.github.tvbox.osc.mobile.data.VodItem
import com.github.tvbox.osc.mobile.ui.home.PosterCard
import com.github.tvbox.osc.mobile.ui.image.rememberPicModel
import com.github.tvbox.osc.mobile.ui.image.rememberBackdropLightIcons
import com.github.tvbox.osc.mobile.ui.theme.SystemBarIconClaim
import com.github.tvbox.osc.mobile.ui.wallpaper.isActive
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.tvbox.osc.mobile.ui.wallpaper.useLightText
import com.github.tvbox.osc.mobile.ui.wallpaper.secondaryTextColor
import com.github.tvbox.osc.mobile.ui.theme.isDarkTone
import kotlinx.coroutines.launch

/** 扩展插件登记的详情页签：插在「简介/剧情」和「推荐/快搜」之间 */
private val extensionDetailTabs by lazy { com.github.tvbox.osc.mobile.extension.MobileExtensions.registry.detailTabs }

/** 沉浸内容区配色：容器全透明贴海报，chips 只有微玻璃 */
private val ImmersiveColorScheme = androidx.compose.material3.darkColorScheme(
    background = Color.Transparent,
    surface = Color.Transparent,
    surfaceContainer = Color.Black.copy(alpha = 0.30f),
    surfaceContainerHighest = Color.Black.copy(alpha = 0.36f),
    surfaceContainerLow = Color.Black.copy(alpha = 0.24f),
    onSurface = Color.White,
    onSurfaceVariant = Color.White.copy(alpha = 0.72f),
    outline = Color.White.copy(alpha = 0.45f),
    outlineVariant = Color.White.copy(alpha = 0.16f),
    primaryContainer = Color.Black.copy(alpha = 0.36f),
    onPrimaryContainer = Color.White,
    primary = Color.White.copy(alpha = 0.92f),
)

/** 播放器下方那块区域的两种状态：页签内容 / 平级面板 */
private sealed interface DetailInlineSlot {
    data object Page : DetailInlineSlot
    data class Panel(val sheet: PlayerSheet) : DetailInlineSlot
    data object Intro : DetailInlineSlot
}

/** 平级面板的进出场：从播放器下缘向下展开、收回时向上收到下缘 */
@Composable
private fun InlineDetailSlot(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = AppMotion.inlineEnter(),
        exit = AppMotion.inlineExit(),
    ) {
        content()
    }
}

/** 详情页：播放框和页签固定，只有页签里的内容各自滚动 */
@Composable
fun DetailScreen(
    state: DetailUiState,
    showKey: String,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onSelectSource: (Int) -> Unit,
    onSelectQuality: (Int) -> Unit = {},
    onSelectEpisode: (Int) -> Unit,
    onPlay: (Int) -> Unit,
    onRefreshLive: (PlayRequest) -> Boolean = { false },
    onPreloadProgress: (android.content.Context, com.github.tvbox.osc.mobile.data.PreloadProgressSnapshot) -> Unit = { _, _ -> },
    onAttachSeamlessDriver: (com.github.tvbox.osc.mobile.data.SeamlessQueueDriver?) -> Unit = {},
    onAdoptSeamless: (android.content.Context, String) -> Unit = { _, _ -> },
    onRecoverPreload: (android.content.Context, PlayRequest) -> Boolean = { _, _ -> false },
    onAbortQueuedPreload: (android.content.Context, PlayRequest) -> Unit = { _, _ -> },
    onEpisodePlaybackReady: () -> Unit = {},
    preloadStatusProvider: () -> String = { "" },
    /** 只预置画面不自动播（图文正文视频首帧） */
    onPrimeEpisode: (Int) -> Unit = {},
    onToggleReversed: () -> Unit,
    onToggleEpisodeLayout: () -> Unit,
    onToggleSummary: () -> Unit,
    onLoadRecommend: () -> Unit,
    onQuickSearch: (String) -> Unit,
    onQuickSelectSource: (Int) -> Unit = {},
    onOpenItem: (VodItem) -> Unit,
    onOpenTmdbDetail: (Int, Boolean, com.github.tvbox.osc.mobile.ui.tmdb.TmdbVodRef?) -> Unit = { _, _, _ -> },
    onOpenPersonSheet: (Int, String?) -> Unit = { _, _ -> },
    onOpenTmdbPlot: (Int, Boolean, String) -> Unit = { _, _, _ -> },
    onOpenVodLink: (VodLinkSpan) -> Unit = {},
    isFavorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    /** 播放控制直接收集源状态，后台不依赖页面的生命周期收集与重组。 */
    playbackState: StateFlow<DetailUiState>? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val modern = com.github.tvbox.osc.mobile.ui.theme.isModernUi()
    // 用户壁纸：有壁纸时海报沉浸背景让位
    val wallpaper by com.github.tvbox.osc.mobile.ui.wallpaper.WallpaperStore.state.collectAsStateWithLifecycle()
    val wallpaperActive = wallpaper.isActive
    // TMDB 沉浸模式：有氛围背景时整页切玻璃深色风格
    // 没开 TMDB 时，「壁纸背景 → 沉浸式详情」开关用详情页封面当氛围背景，版式不变
    // 横屏用横版剧照铺满，竖屏用竖版海报（比例对得上，不会只剩中间一截）
    val landscapeAmbient = com.github.tvbox.osc.mobile.ui.adaptive.windowLayout().landscape
    val ambientUrls = when {
        landscapeAmbient && state.tmdbAmbientLandscape.isNotEmpty() -> state.tmdbAmbientLandscape
        state.tmdbAmbient.isNotEmpty() -> state.tmdbAmbient
        com.github.tvbox.osc.mobile.ui.detail.DetailBackgroundPrefs.immersive ->
            listOfNotNull((state.effectiveInfo ?: state.info)?.pic?.takeIf { it.isNotBlank() })
        else -> emptyList()
    }
    val immersive = ambientUrls.isNotEmpty() && !wallpaperActive
    // 背景 12s 轮换，图标按当前这张取色
    var ambientIndex by remember(ambientUrls) { mutableIntStateOf(0) }
    LaunchedEffect(ambientUrls) {
        if (ambientUrls.size <= 1) return@LaunchedEffect
        while (true) {
            kotlinx.coroutines.delay(12_000L)
            ambientIndex = (ambientIndex + 1) % ambientUrls.size
        }
    }
    val ambientUrl = ambientUrls.getOrElse(ambientIndex) { ambientUrls.firstOrNull().orEmpty() }
    // 状态栏那一条占背景图高度的比例：图标只叠在背景顶部这一带
    val screenConfig = LocalConfiguration.current
    val statusBandFraction = with(LocalDensity.current) {
        WindowInsets.statusBars.asPaddingValues().calculateTopPadding().toPx() /
            screenConfig.screenHeightDp.dp.toPx().coerceAtLeast(1f)
    }
    // 系统栏图标跟随背景：壁纸=文字模式，沉浸=按顶部亮度取深浅，普通=主题基调
    val ambientLightIcons = rememberBackdropLightIcons(
        url = ambientUrl.takeIf { immersive },
        topFraction = statusBandFraction,
        screenAspect = screenConfig.screenWidthDp.toFloat() / screenConfig.screenHeightDp.coerceAtLeast(1),
        fallback = true,
        resetKey = ambientUrls,
    )
    SystemBarIconClaim(
        lightIcons = when {
            wallpaperActive -> wallpaper.useLightText
            immersive -> ambientLightIcons
            else -> scheme.background.isDarkTone()
        },
    )
    // 有 TMDB 匹配时在「简介」后插入「剧情」
    val tabs = remember(state.tmdb) {
        listOfNotNull("简介", if (state.tmdb != null) "剧情" else null) +
            extensionDetailTabs.map { it.title } + listOf("推荐", "快搜")
    }
    val plotTabIndex = if (state.tmdb != null) 1 else -1
    val extensionTabStart = if (state.tmdb != null) 2 else 1
    val recommendTabIndex = tabs.indexOf("推荐")
    val quickSearchTabIndex = tabs.indexOf("快搜")
    var tab by remember(tabs) { mutableIntStateOf(0) }
    var posterOpen by remember { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf(false) }
    // 扩展页签推入的整页，例如单篇剧评详情
    var extensionOverlay by remember { mutableStateOf<(@Composable (() -> Unit) -> Unit)?>(null) }
    // 画中画：进出由播放器回调，pip 中整页只留视频
    var pip by remember { mutableStateOf(false) }
    // 播放器弹层：提升到这里，详情页 bar 的弹幕搜索按钮也能打开
    var playerSheet by remember { mutableStateOf(PlayerSheet.None) }

    val session = remember(context) { PlayerSession(context) }
    val currentState by rememberUpdatedState(state)
    val currentOnPlay by rememberUpdatedState(onPlay)
    val currentOnRefreshLive by rememberUpdatedState(onRefreshLive)
    val currentOnPreloadProgress by rememberUpdatedState(onPreloadProgress)
    val currentOnAttachSeamlessDriver by rememberUpdatedState(onAttachSeamlessDriver)
    val currentOnAdoptSeamless by rememberUpdatedState(onAdoptSeamless)
    val currentOnRecoverPreload by rememberUpdatedState(onRecoverPreload)
    val currentOnAbortQueuedPreload by rememberUpdatedState(onAbortQueuedPreload)
    val currentOnEpisodePlaybackReady by rememberUpdatedState(onEpisodePlaybackReady)
    val currentPreloadStatusProvider by rememberUpdatedState(preloadStatusProvider)
    fun latestPlaybackState() = playbackState?.value ?: currentState
    fun playEpisode(index: Int) {
        val latest = latestPlaybackState()
        if (latest.sourceIndex == latest.playingSourceIndex && session.trySeamlessNext(index)) return
        currentOnPlay(index)
    }
    fun playAdjacentEpisode(offset: Int) {
        val latest = latestPlaybackState()
        val episodes = latest.visibleEpisodes
        val at = episodes.indexOfFirst { it.first == latest.episodeIndex }
        if (at >= 0) {
            val next = episodes.getOrNull(at + offset)
            if (next != null) {
                if (offset == 1 && session.trySeamlessNext(next.first)) return
                currentOnPlay(next.first)
            } else if (offset > 0 && session.repeat == com.github.tvbox.osc.mobile.ui.player.RepeatMode.Loop && episodes.size > 1) {
                val loopFirst = episodes.first().first
                if (session.trySeamlessNext(loopFirst)) return
                currentOnPlay(loopFirst)
            }
        }
    }
    // node 源的 danmuPush：详情页负责接手，播放器没起播时先留在服务端挂起
    LaunchedEffect(showKey) {
        kotlinx.coroutines.coroutineScope {
            launch {
                com.github.tvbox.osc.mobile.node.NodeUiEvents.danmuPushes.collect { url ->
                    if (session.applyPushedDanmaku(url)) {
                        com.github.tvbox.osc.mobile.node.NodeJsSpiderService.acknowledgeDanmuPush(url)
                    }
                }
            }
            kotlinx.coroutines.yield()
            com.github.tvbox.osc.mobile.node.NodeJsSpiderService.dispatchPendingDanmuPushIfAny()
        }
    }
    // 播放进度交给扩展插件（例如追更进度同步，周历里能接着看）
    session.onHistoryProgress = progress@{ media, position, duration ->
        val latest = latestPlaybackState()
        val info = latest.info ?: return@progress
        val entry = media.historyEntry ?: return@progress
        if (info.historyApi != media.historyApi || info.id != entry.id || info.sourceKey != entry.sourceKey) return@progress
        if (position > 0) {
            val progress = com.github.tvbox.osc.mobile.extension.PlaybackProgress(
                tmdbId = latest.tmdb?.tmdbId?.toString(),
                title = info.name,
                sourceKey = info.sourceKey,
                sourceName = info.sourceName,
                vodId = info.id,
                pic = info.pic,
                position = position,
                episodeName = entry.watchedEpisodeName,
                episodeIndex = entry.playIndex,
                duration = duration,
            )
            com.github.tvbox.osc.mobile.extension.MobileExtensions.registry.playbackListeners.forEach { listener ->
                runCatching { listener.onProgress(progress) }
                    .onFailure { android.util.Log.e("DetailScreen", "Playback listener failed", it) }
            }
        }
    }
    // 该协程随页面释放，但不会在 Activity STOP 时暂停；切集和播完续集均走这里。
    // 切换剧集先停止旧播放，再处理新请求，避免两个独立 effect 互相覆盖。
    LaunchedEffect(session, showKey, playbackState) {
        session.stopForSwitch()
        var lastRequest: com.github.tvbox.osc.mobile.data.PlayRequest? = null
        val states = playbackState ?: snapshotFlow { currentState }
        states.collect { latest ->
            session.updateEpisodeTitle(latest.currentEpisode?.name.orEmpty())
            val request = latest.inlinePlay
            if (request != lastRequest) {
                lastRequest = request
                if (request != null && !session.isAdoptedSeamless(request)) {
                    session.play(request)
                    com.github.tvbox.osc.mobile.node.NodeJsSpiderService.dispatchPendingDanmuPushIfAny()
                }
            }
            session.onLiveResolutionState(latest.resolving, request)
        }
    }
    DisposableEffect(session) {
        currentOnAttachSeamlessDriver(session)
        onDispose {
            currentOnAttachSeamlessDriver(null)
            session.release()
        }
    }
    SideEffect {
        session.onRefreshLive = { active -> currentOnRefreshLive(active) }
        session.onPreloadTick = { snap -> currentOnPreloadProgress(context, snap) }
        session.onSeamlessAdopted = { token -> currentOnAdoptSeamless(context, token) }
        session.onRecoverPreload = { failed -> currentOnRecoverPreload(context, failed) }
        session.onAbortQueuedPreload = { failed -> currentOnAbortQueuedPreload(context, failed) }
        session.onEpisodePlaybackReady = { currentOnEpisodePlaybackReady() }
        session.preloadStatusProvider = { currentPreloadStatusProvider() }
        session.onCompleted = {
            // 手动切集正在解析时，旧流刚好播完不能再多跳一集。
            if (!latestPlaybackState().resolving) playAdjacentEpisode(1)
        }
    }

    val rotateFullscreen = rememberFullscreenRotation(fullscreen, session.videoAspect)

    // 返回键由详情页自己收口：全屏先退全屏，再按一次才关详情（否则会被外层直接关页）
    BackHandler(enabled = true) {
        if (fullscreen) fullscreen = false else onBack()
    }

    LaunchedEffect(state.message) {
        if (state.message.isNotBlank()) {
            Toast.makeText(context, state.message, Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(tab, state.info?.sourceKey, state.info?.id, state.detailLoading) {
        if (state.detailLoading) return@LaunchedEffect
        when (tab) {
            recommendTabIndex -> onLoadRecommend()
            quickSearchTabIndex -> onQuickSearch(state.searchKeyword.ifBlank { state.info?.name.orEmpty() })
        }
    }

    // 状态栏高度：视频从状态栏下方开始
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    // 结构化图文详情：整页换成标题+内容块，不铺播放器
    val article = state.effectiveInfo?.article?.takeIf { it.isNotEmpty }
    var articleImage by remember { mutableStateOf<Pair<String, String>?>(null) }
    // 图文里选中的视频块：那块原地播（全程只有一个播放器实例，浮层按块的位置摆过去）
    var articleVideoKey by remember { mutableStateOf<String?>(null) }
    val articleVideoRects = remember { androidx.compose.runtime.mutableStateMapOf<String, androidx.compose.ui.geometry.Rect>() }

    fun playArticleVideo(block: com.github.tvbox.osc.mobile.data.DetailArticleBlock, autoplay: Boolean = true): Boolean {
        val target = block.mediaUrl
        if (target.isBlank()) return false
        fun findIndex(requireSource: Boolean): Int {
            state.sources.forEachIndexed { index, source ->
                if (requireSource && block.source.isNotEmpty() && source.flag != block.source) return@forEachIndexed
                if (source.episodes.any { it.url == target }) return index
            }
            return -1
        }
        val sourceIndex = findIndex(requireSource = true).takeIf { it >= 0 } ?: findIndex(requireSource = false)
        val episodeIndex = state.sources.getOrNull(sourceIndex)
            ?.episodes?.indexOfFirst { it.url == target } ?: -1
        if (sourceIndex < 0 || episodeIndex < 0) {
            // 源里没有这条集就按块自带的地址和请求头直接播
            if (block.headers.isEmpty() && target.isEmpty()) {
                if (autoplay) Toast.makeText(context, "正文视频暂不可播放", Toast.LENGTH_SHORT).show()
                return false
            }
            session.play(
                com.github.tvbox.osc.mobile.data.PlayRequest(
                    historyApi = state.info?.historyApi.orEmpty(),
                    title = block.title.ifBlank { state.info?.name.orEmpty() },
                    url = target,
                    headers = block.headers,
                    autoplay = autoplay,
                ),
            )
            articleVideoKey = com.github.tvbox.osc.mobile.ui.detail.articleVideoKey(block)
            return true
        }
        onSelectSource(sourceIndex)
        if (autoplay) onPlay(episodeIndex) else onPrimeEpisode(episodeIndex)
        articleVideoKey = com.github.tvbox.osc.mobile.ui.detail.articleVideoKey(block)
        return true
    }

    // 进图文页先把第一块正文视频预置成暂停画面（autoplay:false）
    LaunchedEffect(article) {
        if (article == null || articleVideoKey != null) return@LaunchedEffect
        val first = article.blocks.firstOrNull { it.type == "video" && it.mediaUrl.isNotBlank() } ?: return@LaunchedEffect
        playArticleVideo(first, autoplay = false)
    }


    if (article != null && !pip) {
        Box(Modifier.fillMaxSize().background(scheme.background)) {
            ArticleDetailPage(
                article = article,
                title = state.info?.name.orEmpty(),
                onBack = onBack,
                onOpenImage = { url, alt -> articleImage = url to alt },
                onPlayVideo = { playArticleVideo(it) },
                onOpenLink = onOpenVodLink,
                activeVideoKey = articleVideoKey.takeIf { !fullscreen },
                onVideoBounds = { key, rect -> articleVideoRects[key] = rect },
            )
        }
        // 全文只存在这一个播放器实例：全屏时铺满，否则浮在选中块的位置上（换块只挪位置不重挂）
        val rect = articleVideoKey?.let { articleVideoRects[it] }
        val playerVisible = fullscreen || (articleVideoKey != null && rect != null)
        if (playerVisible) {
            val playerModifier = if (fullscreen || rect == null) {
                Modifier.fillMaxSize().zIndex(3f)
            } else {
                val density = androidx.compose.ui.platform.LocalDensity.current
                with(density) {
                    Modifier
                        .offset { androidx.compose.ui.unit.IntOffset(rect.left.toInt(), rect.top.toInt()) }
                        .size(rect.width.toDp(), rect.height.toDp())
                        .zIndex(3f)
                }
            }
            PlayerHost(
                session = session,
                fullscreen = fullscreen,
                poster = state.info?.pic.orEmpty(),
                resolving = state.resolving,
                canPlay = state.currentSource?.episodes.orEmpty().isNotEmpty(),
                sources = state.sources,
                sourceIndex = state.sourceIndex,
                episodes = state.visibleEpisodes,
                episodeIndex = state.episodeIndex,
                episodeName = state.currentEpisode?.name.orEmpty(),
                title = state.info?.name.orEmpty(),
                meta = "",
                hasPrev = false,
                hasNext = false,
                onPlay = { onPlay(state.episodeIndex.coerceAtLeast(0)) },
                onBack = if (fullscreen) ({ fullscreen = false }) else onBack,
                showInlineBack = false,
                onPrev = {},
                onNext = {},
                onToggleFullscreen = { fullscreen = !fullscreen },
                onToggleOrientation = rotateFullscreen,
                onSelectSource = onSelectSource,
                onSelectEpisode = { index -> onPlay(index) },
                qualities = state.qualities,
                qualityIndex = state.qualityIndex,
                onSelectQuality = onSelectQuality,
                onPipChanged = { pip = it },
                sheet = playerSheet,
                onOpenSheet = { playerSheet = it },
                showKey = showKey,
                tmdbLogoUrl = "",
                tmdbTitle = "",
                tmdbCast = emptyList(),
                onOpenTmdbPerson = onOpenPersonSheet,
                tmdbId = 0,
                onOpenTmdbPlot = {},
                episodeMeta = state.episodeMeta,
                subtitleAlternateTitle = state.tmdb?.title.orEmpty(),
                subtitleYear = state.info?.year?.takeIf { it > 0 }
                    ?: state.tmdb?.year?.toIntOrNull(),
                modifier = playerModifier,
            )
        }
        articleImage?.let { (url, alt) ->
            ArticleImageViewer(url = url, alt = alt, onDismiss = { articleImage = null })
        }
        return
    }

    // 横屏（平板/折叠屏横放、手机横放未全屏）：左边播放器 + 正在播信息，右边页签内容
    val layout = com.github.tvbox.osc.mobile.ui.adaptive.windowLayout()
    val split = layout.split
    val startInset = com.github.tvbox.osc.mobile.ui.adaptive.safeStartInset()
    val endInset = com.github.tvbox.osc.mobile.ui.adaptive.safeEndInset()
    val usableWidth = layout.widthDp.dp - startInset - endInset
    // 播放器宽：最多占 58%，且 16:9 的高度放得进状态栏以下
    val playerWidth = if (split) {
        minOf(usableWidth * 0.58f, (layout.heightDp.dp - statusTop) * 16f / 9f).coerceAtLeast(240.dp)
    } else {
        0.dp
    }

    // 竖屏详情页：播放器下方那块区域在「页签 + 内容」和「面板」之间二选一
    val inlineHost = !fullscreen && !pip && !split && layout.portrait
    val inlineSlot = when {
        !inlineHost -> DetailInlineSlot.Page
        playerSheet.isPagePanel() -> DetailInlineSlot.Panel(playerSheet)
        state.summaryExpanded -> DetailInlineSlot.Intro
        else -> DetailInlineSlot.Page
    }
    // 收起动画期间继续渲染最后一块面板
    var shownInlineSlot by remember { mutableStateOf<DetailInlineSlot>(DetailInlineSlot.Page) }
    if (inlineSlot != DetailInlineSlot.Page) shownInlineSlot = inlineSlot
    // 系统返回键先关面板，不退出详情页
    BackHandler(enabled = inlineSlot != DetailInlineSlot.Page) {
        if (inlineSlot is DetailInlineSlot.Panel) playerSheet = PlayerSheet.None else onToggleSummary()
    }

    Box(Modifier.fillMaxSize().background(if (immersive) Color(0xFF0D1014) else scheme.background)) {
        // 沉浸背景：TMDB 用剧照，开关模式用封面
        // 剧照 0.28 清晰层 + 0.74 模糊放大层 + 黑色遮罩组，12s 轮换、1800ms 淡入淡出
        if (immersive) {
            AmbientBackground(url = ambientUrl)
        }
        if (!pip) {
            Row(Modifier.fillMaxSize().padding(start = startInset, end = endInset)) {
            if (split) {
                // 左栏：播放器占位 + 正在播（播放器本体叠在占位上，切全屏不重建画面）
                Column(Modifier.width(playerWidth).fillMaxHeight()) {
                    Spacer(Modifier.fillMaxWidth().height(statusTop))
                    Spacer(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                    LandscapeNowPlaying(state = state, immersive = immersive, modifier = Modifier.weight(1f))
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                // 状态栏留白 + 播放器占位（16:9）；分栏时播放器在左栏，这里只留状态栏
                Spacer(Modifier.fillMaxWidth().height(statusTop))
                if (!split) Spacer(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                // 面板和页签内容是同一块区域的两种状态，面板压在页签上而不是浮在详情页上
                Box(Modifier.weight(1f)) {
                Column(Modifier.fillMaxSize()) {
                if (modern) {
                    ModernDetailTabRow(
                        tabs = tabs,
                        immersive = immersive,
                        selected = tab,
                        onSelect = { tab = it },
                        danmakuOn = session.danmakuOn,
                        onToggleDanmaku = { session.toggleDanmaku() },
                        onDanmakuSearch = { playerSheet = PlayerSheet.DanmakuSearch },
                        isFavorite = isFavorite,
                        onToggleFavorite = onToggleFavorite,
                    )
                } else DetailTabRow(
                    tabs = tabs,
                    immersive = immersive,
                    selected = tab,
                    onSelect = { tab = it },
                    danmakuOn = session.danmakuOn,
                    onToggleDanmaku = { session.toggleDanmaku() },
                    onDanmakuSearch = { playerSheet = PlayerSheet.DanmakuSearch },
                    isFavorite = isFavorite,
                    onToggleFavorite = onToggleFavorite,
                )

            androidx.compose.material3.MaterialTheme(
                colorScheme = if (immersive) ImmersiveColorScheme else scheme,
            ) {
                // 可读文字主题：正文使用白色 94% 不透明度
                // 裸 Text/Icon 读 LocalContentColor（默认黑）而不是 colorScheme，
                // 沉浸时不补这层，没显式给色的文字在海报背景上就是黑的
                CompositionLocalProvider(
                    LocalContentColor provides
                        if (immersive) Color.White.copy(alpha = 0.94f) else LocalContentColor.current,
                ) {
                Box(Modifier.weight(1f)) {
                    when (state.phase) {
                    LoadPhase.Loading -> Box(Modifier.fillMaxSize())

                    LoadPhase.Error -> if (modern) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            com.github.tvbox.osc.mobile.ui.modern.ModernEmpty(
                                icon = com.github.tvbox.osc.mobile.ui.modern.ModernIcons.Refresh,
                                title = "详情加载失败",
                                message = state.message.ifBlank { null },
                                actions = { com.github.tvbox.osc.mobile.ui.modern.ModernButton("重试", onClick = onRetry, height = 40.dp) },
                            )
                        }
                    } else Column(
                        Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(state.message.ifBlank { "加载失败" }, color = scheme.onSurfaceVariant)
                        Spacer(Modifier.height(12.dp))
                        TextButton(onClick = onRetry) { Text("重试") }
                    }

                    else -> Box(
                        Modifier
                            .fillMaxSize()
                            .clipToBounds()
                            .then(
                                // 剧情页签沿用照片背景，只叠 6% 黑色调；
                                // 白字白玻璃由外层暗色 MaterialTheme 提供
                                if (tab != 0 && immersive) Modifier.background(Color.Black.copy(alpha = 0.06f)) else Modifier,
                            ),
                    ) {
                        // Tab 内容不做整页横向位移，避免旧页面在切换时残留在视口内。
                        AnimatedContent(
                            targetState = tab,
                            transitionSpec = { AppMotion.tabSwitch() },
                            label = "detailTab",
                        ) { current ->
                        when (current) {
                        0 -> IntroTab(
                            state = state,
                            immersive = immersive,
                            playing = { session.playing },
                            onSelectSource = onSelectSource,
                            onSelectQuality = onSelectQuality,
                            onSelectEpisode = onSelectEpisode,
                            onPlay = ::playEpisode,
                            onToggleReversed = onToggleReversed,
                            onToggleEpisodeLayout = onToggleEpisodeLayout,
                            onToggleSummary = onToggleSummary,
                            onShowPoster = { posterOpen = true },
                            onOpenLink = onOpenVodLink,
                        )

                        plotTabIndex -> state.tmdb?.let { tmdb ->
                            Box(Modifier.fillMaxSize()) {
                                com.github.tvbox.osc.mobile.ui.tmdb.TmdbPlotTab(
                                    tmdbId = tmdb.tmdbId,
                                    isMovie = tmdb.isMovie,
                                    onOpenPerson = onOpenPersonSheet,
                                )
                            }
                        } ?: EmptyTab("剧情")

                        recommendTabIndex -> ItemGridTab(
                            items = state.recommend,
                            loading = state.recommendLoading,
                            emptyText = state.recommendMessage.ifBlank { "暂无推荐" },
                            onRetry = onLoadRecommend,
                            onOpenItem = onOpenItem,
                        )

                        quickSearchTabIndex -> QuickSearchTab(
                            state = state,
                            onSearch = onQuickSearch,
                            onSelectSource = onQuickSelectSource,
                            onOpenItem = onOpenItem,
                        )

                        in extensionTabStart until extensionTabStart + extensionDetailTabs.size -> {
                            val extensionTab = extensionDetailTabs[current - extensionTabStart]
                            extensionTab.content(
                                com.github.tvbox.osc.mobile.extension.DetailTabContext(
                                    title = state.info?.name.orEmpty(),
                                    vodId = state.info?.id.orEmpty(),
                                    year = state.info?.year?.takeIf { it > 0 }?.toString().orEmpty(),
                                    sourceKey = state.info?.sourceKey,
                                    isMovieHint = state.tmdb?.isMovie,
                                    tmdbId = state.tmdb?.tmdbId?.toString(),
                                    dark = immersive,
                                    showKey = showKey,
                                    showOverlay = { content -> extensionOverlay = content },
                                ),
                            )
                        }

                        else -> EmptyTab(tabs.getOrElse(current) { "" })
                        }
                        }
                    }
                }
                }
            }
            } // MaterialTheme
                }
                if (inlineHost) {
                    InlineDetailSlot(visible = inlineSlot != DetailInlineSlot.Page) {
                        Box(Modifier.fillMaxSize()) {
                        // 面板不跟壁纸配色走，实底
                        com.github.tvbox.osc.mobile.ui.wallpaper.BaseThemeOverlay {
                        CompositionLocalProvider(LocalPlayerPanelInline provides true) {
                            when (val shown = shownInlineSlot) {
                                is DetailInlineSlot.Panel -> PlayerSheets(
                                    sheet = shown.sheet,
                                    session = session,
                                    fullscreen = false,
                                    sources = state.sources,
                                    sourceIndex = state.sourceIndex,
                                    episodes = state.visibleEpisodes,
                                    episodeIndex = state.episodeIndex,
                                    onSelectSource = onSelectSource,
                                    onSelectEpisode = { index -> playEpisode(index) },
                                    qualities = state.qualities,
                                    qualityIndex = state.qualityIndex,
                                    onSelectQuality = onSelectQuality,
                                    onToggleFullscreen = { fullscreen = !fullscreen },
                                    onToggleLock = {},
                                    onToggleOrientation = rotateFullscreen,
                                    onOpenSheet = { playerSheet = it },
                                    onDismiss = { playerSheet = PlayerSheet.None },
                                    showKey = showKey,
                                    episodeMeta = state.episodeMeta,
                                    subtitleTitle = state.effectiveInfo?.name.orEmpty(),
                                    subtitleAlternateTitle = state.tmdb?.title.orEmpty(),
                                    subtitleYear = state.effectiveInfo?.year?.takeIf { it > 0 }
                                        ?: state.tmdb?.year?.toIntOrNull(),
                                )

                                DetailInlineSlot.Intro -> state.effectiveInfo?.let { info ->
                                    IntroDetailSheet(
                                        info = info,
                                        loading = state.detailLoading,
                                        onDismiss = onToggleSummary,
                                        onOpenLink = onOpenVodLink,
                                        inline = true,
                                    )
                                }

                                DetailInlineSlot.Page -> Unit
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

        // 进播放器前把演员头像抓好
        LaunchedEffect(state.tmdbCast) {
            com.github.tvbox.osc.mobile.ui.danmaku.warmDanmakuAvatars(context, state.tmdbCast)
        }

        PlayerHost(
            session = session,
            fullscreen = fullscreen || pip,
            poster = state.tmdb?.posterPath?.takeIf { it.isNotEmpty() }
                ?.let { com.github.tvbox.osc.mobile.tmdb.TmdbApi.getImageUrl(it, "w500") }
                ?: state.effectiveInfo?.pic.orEmpty(),
            resolving = state.resolving,
            canPlay = state.currentSource?.episodes.orEmpty().isNotEmpty(),
            sources = state.sources,
            sourceIndex = state.sourceIndex,
            episodes = state.visibleEpisodes,
            episodeIndex = state.episodeIndex,
            episodeName = state.currentEpisode?.name.orEmpty(),
            title = state.effectiveInfo?.name.orEmpty(),
            meta = detailMeta(state),
            hasPrev = state.visibleEpisodes.indexOfFirst { it.first == state.episodeIndex } > 0,
            hasNext = state.visibleEpisodes.let { episodes ->
                val at = episodes.indexOfFirst { it.first == state.episodeIndex }
                at >= 0 && at < episodes.lastIndex
            },
            onPlay = { onPlay(state.episodeIndex.coerceAtLeast(0)) },
            onBack = { if (fullscreen) fullscreen = false else onBack() },
            onPrev = { playAdjacentEpisode(-1) },
            onNext = { playAdjacentEpisode(1) },
            onToggleFullscreen = { fullscreen = !fullscreen },
            onToggleOrientation = rotateFullscreen,
            onSelectSource = onSelectSource,
            onSelectEpisode = { index -> playEpisode(index) },
            qualities = state.qualities,
            qualityIndex = state.qualityIndex,
            onSelectQuality = onSelectQuality,
            onPipChanged = { pip = it },
            sheet = playerSheet,
            onOpenSheet = { playerSheet = it },
            showKey = showKey,
            tmdbLogoUrl = com.github.tvbox.osc.mobile.tmdb.TmdbApi.getImageUrl(state.tmdb?.displayLogoPath, "original"),
            tmdbTitle = state.tmdb?.title.orEmpty(),
            tmdbCast = state.tmdbCast,
            onOpenTmdbPerson = onOpenPersonSheet,
            tmdbId = state.tmdb?.tmdbId ?: 0,
            onOpenTmdbPlot = {
                state.tmdb?.let { onOpenTmdbPlot(it.tmdbId, it.isMovie, it.title) }
            },
            episodeMeta = state.episodeMeta,
            subtitleAlternateTitle = state.tmdb?.title.orEmpty(),
            subtitleYear = state.effectiveInfo?.year?.takeIf { it > 0 }
                ?: state.tmdb?.year?.toIntOrNull(),
            sheetAnchorTop = if (inlineHost) {
                statusTop + LocalConfiguration.current.screenWidthDp.dp * 9f / 16f
            } else {
                null
            },
            inlinePanels = inlineHost,
            // 页签行本来就有弹幕开关
            showDanmakuToggle = false,
            modifier = when {
                fullscreen || pip -> Modifier.fillMaxSize().zIndex(2f)
                split -> Modifier
                    .align(Alignment.TopStart)
                    .padding(start = startInset)
                    .offset(y = statusTop)
                    .width(playerWidth)
                    .aspectRatio(16f / 9f)
                else -> Modifier
                    .padding(start = startInset, end = endInset)
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .align(Alignment.TopCenter)
                    .offset(y = statusTop)
            },
        )
    }

    if (state.summaryExpanded && !pip && !inlineHost) {
        state.effectiveInfo?.let {
            // 非全屏：顶边贴住播放器底边，底边由弹窗的实际布局空间决定。
            val config = LocalConfiguration.current
            val playerBottom = statusTop + config.screenWidthDp.dp * 9f / 16f
            IntroDetailSheet(
                info = it,
                loading = state.detailLoading,
                onDismiss = onToggleSummary,
                onOpenLink = onOpenVodLink,
                // 分栏/横屏时播放器不在顶部整宽，简介面板按普通底部弹层显示
                anchorTop = if (fullscreen || split || layout.landscape) null else playerBottom,
            )
        }
    }

    // 海报查看：两段式关闭（先淡出再卸载 Dialog），进出统一淡入淡出
    var posterMounted by remember { mutableStateOf(false) }
    var posterVisible by remember { mutableStateOf(false) }
    LaunchedEffect(posterOpen, pip) {
        if (posterOpen && !pip) {
            posterMounted = true
            posterVisible = true
        } else if (posterMounted) {
            posterVisible = false
            kotlinx.coroutines.delay(AppMotion.Duration.toLong())
            posterMounted = false
        }
    }
    if (posterMounted) {
        Dialog(
            onDismissRequest = { posterOpen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            AnimatedVisibility(
                visible = posterVisible,
                enter = AppMotion.scrimEnter(),
                exit = AppMotion.scrimExit(),
            ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable { posterOpen = false },
                contentAlignment = Alignment.Center,
                ) {
                AsyncImage(
                    model = rememberPicModel(
                        state.tmdb?.posterPath?.takeIf { it.isNotEmpty() }
                            ?.let { com.github.tvbox.osc.mobile.tmdb.TmdbApi.getImageUrl(it, "w780") }
                            ?: state.effectiveInfo?.pic.orEmpty(),
                    ),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            }
        }
    }

    // 扩展页签推入的整页覆盖，使用统一页面推入动画
    androidx.activity.compose.BackHandler(enabled = extensionOverlay != null) { extensionOverlay = null }
    AnimatedContent(
        targetState = extensionOverlay,
        transitionSpec = {
            if (targetState != null) AppMotion.pageForward() else AppMotion.pageBackward()
        },
        label = "extensionPush",
    ) { overlay ->
        overlay?.invoke { extensionOverlay = null }
    }
}

@Composable
private fun IntroTab(
    state: DetailUiState,
    immersive: Boolean = false,
    /** 只给选集律动条读：播放状态变化时只重组律动条，不重组整页 */
    playing: () -> Boolean = { false },
    onSelectSource: (Int) -> Unit,
    onSelectQuality: (Int) -> Unit = {},
    onSelectEpisode: (Int) -> Unit,
    onPlay: (Int) -> Unit,
    onToggleReversed: () -> Unit,
    onToggleEpisodeLayout: () -> Unit,
    onToggleSummary: () -> Unit,
    onShowPoster: () -> Unit,
    onOpenLink: (VodLinkSpan) -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val wallpaper by com.github.tvbox.osc.mobile.ui.wallpaper.WallpaperStore.state
        .collectAsStateWithLifecycle()
    val wallpaperActive = wallpaper.isActive
    val scope = rememberCoroutineScope()
    val pageState = rememberScrollState()
    var visibleGridHeight by remember { mutableIntStateOf(0) }
    val gate = remember(pageState) { DetailScrollGate(pageState) }
    val baseInlineHeight = inlineEpisodeHeight()
    val landscapeWindow = com.github.tvbox.osc.mobile.ui.adaptive.windowLayout().landscape
    val rawEpisodes = state.currentSource?.episodes.orEmpty()
    val hasTmdb = remember(state.episodeMeta) { state.hasTmdbEpisodeText }
    val mode = state.episodeDisplayMode.visible(hasTmdb)
    val paging = rememberEpisodePanelPaging(
        sourceIndex = state.sourceIndex,
        flag = state.currentSource?.flag,
        count = rawEpisodes.size,
        current = state.episodeIndex,
        reversed = state.reversed,
        displayMode = mode,
        identityKey = state.info?.id to state.info?.sourceKey,
        visibleHeight = visibleGridHeight,
    )
    val pageItems = paging.items
    val compact = mode == EpisodeDisplayMode.SHORT
    val limitGapPx = with(LocalDensity.current) { ItemTopGap.toPx() }
    val modern = com.github.tvbox.osc.mobile.ui.theme.isModernUi()
    BoxWithConstraints(Modifier.fillMaxSize().testTag("detailIntroViewport")) {
        val viewportHeightPx = constraints.maxHeight
        // 横屏页签区很矮：选集视口不超过页签区高度，滚到限位后整块都在屏内
        val inlineHeight = if (landscapeWindow) minOf(baseInlineHeight, maxHeight) else baseInlineHeight
        // 只把简介高度计入外层的可滚动范围。播放源、合集头和选集视口
        // 在同一个内容面板里移动，但选集的高度/末行补白不增加外层范围。
        Layout(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(pageState, overscrollEffect = null)
                .onGloballyPositioned(gate::setContent),
            content = {
                Box(Modifier.fillMaxWidth()) {
                    if (modern) state.effectiveInfo?.let { info ->
                        ModernIntroCard(
                            info = info,
                            tmdb = state.tmdb,
                            loading = state.detailLoading,
                            onToggle = onToggleSummary,
                            onShowPoster = onShowPoster,
                            onOpenLink = onOpenLink,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                        )
                    } else state.effectiveInfo?.let { info ->
                        IntroCard(
                            info = info,
                            tmdb = state.tmdb,
                            tmdbAmbientActive = immersive,
                            loading = state.detailLoading,
                            onToggle = onToggleSummary,
                            onShowPoster = onShowPoster,
                            onOpenLink = onOpenLink,
                            // 两套模式共用沉浸分支的边距 LTRB(8,6,8,4)
                            modifier = Modifier.padding(start = 8.dp, top = 6.dp, end = 8.dp, bottom = 4.dp),
                        )
                    }
                }
                Column(Modifier.fillMaxWidth()) {
                    if (modern) {
                        // 现代：边距放进横滑列表里，胶囊能滑到屏幕边；限位锚点仍是「线路」块顶部
                        if (state.sources.isNotEmpty()) {
                            ModernSourceSelector(
                                sources = state.sources,
                                selected = state.sourceIndex,
                                onSelect = onSelectSource,
                                modifier = Modifier.padding(top = ItemTopGap).onGloballyPositioned(gate::setLimit),
                            )
                        }
                        if (state.qualities.size > 1) {
                            ModernQualitySelector(
                                qualities = state.qualities,
                                selected = state.qualityIndex,
                                onSelect = onSelectQuality,
                                modifier = Modifier.padding(top = ItemTopGap),
                            )
                        }
                        ModernEpisodeHeader(
                            current = state.currentEpisode,
                            reversed = state.reversed,
                            mode = mode,
                            nextMode = mode.next(hasTmdb),
                            resolving = state.resolving,
                            playing = playing,
                            onToggleReversed = onToggleReversed,
                            onToggleLayout = onToggleEpisodeLayout,
                            onLocate = {
                                if (paging.currentPosition >= 0) paging.jumpTo(paging.currentPosition)
                            },
                            modifier = Modifier
                                .padding(start = 16.dp, end = 16.dp, top = ItemTopGap, bottom = 4.dp)
                                .then(if (state.sources.isEmpty()) Modifier.onGloballyPositioned(gate::setLimit) else Modifier),
                        )
                        if (rawEpisodes.size > EpisodesPerPage) {
                            ModernEpisodeRangeBar(
                                pageCount = paging.pageCount,
                                selectedPage = paging.page,
                                totalCount = rawEpisodes.size,
                                reversed = state.reversed,
                                onSelectPage = { paging.jumpTo(it * EpisodesPerPage) },
                                modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
                            )
                        }
                    } else if (state.sources.isNotEmpty()) {
                        SourceSelector(
                            immersive = immersive,
                            sources = state.sources,
                            selected = state.sourceIndex,
                            onSelect = onSelectSource,
                            modifier = Modifier
                                .padding(start = 16.dp, end = 16.dp, top = ItemTopGap)
                                .onGloballyPositioned(gate::setLimit),
                        )
                    }
                    // 画质行：播放源下面一行，多画质才显示
                    if (!modern && state.qualities.size > 1) {
                        QualitySelector(
                            immersive = immersive,
                            qualities = state.qualities,
                            selected = state.qualityIndex,
                            onSelect = onSelectQuality,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = ItemTopGap),
                        )
                    }
                    if (!modern) EpisodeHeader(
                        immersive = immersive,
                        current = state.currentEpisode,
                        reversed = state.reversed,
                        mode = mode,
                        nextMode = mode.next(hasTmdb),
                        resolving = state.resolving,
                        onToggleReversed = onToggleReversed,
                        onToggleLayout = onToggleEpisodeLayout,
                        onLocate = {
                            if (paging.currentPosition >= 0) paging.jumpTo(paging.currentPosition)
                        },
                        modifier = Modifier
                            .padding(start = 16.dp, end = 8.dp, top = ItemTopGap)
                            .then(
                                if (state.sources.isEmpty()) {
                                    Modifier.onGloballyPositioned(gate::setLimit)
                                } else {
                                    Modifier
                                },
                            ),
                    )
                    if (!modern && rawEpisodes.size > EpisodesPerPage) {
                        EpisodeRangeBar(
                            pageCount = paging.pageCount,
                            selectedPage = paging.page,
                            totalCount = rawEpisodes.size,
                            reversed = state.reversed,
                            immersive = immersive,
                            wallpaperActive = wallpaperActive,
                            wallpaperUseLightText = wallpaper.useLightText,
                            onSelectPage = { paging.jumpTo(it * EpisodesPerPage) },
                            modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
                        )
                    }
                    // 合集下面这块单独滚，最后一行能滚到第一行的位置
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(inlineHeight)
                            .nestedScroll(gate.episodeConnection),
                    ) {
                        if (pageItems.isNotEmpty()) {
                            val episodeCellHeight = if (compact) EpisodeCellHeight else 46.dp
                            LazyVerticalGrid(
                                state = paging.grid,
                                columns = if (compact) GridCells.Adaptive(82.dp) else GridCells.Fixed(1),
                                modifier = Modifier.fillMaxSize().testTag("detailEpisodeViewport").onGloballyPositioned {
                                    // 详情页可裁掉网格下半截，定位时只计入实际露出的高度。
                                    visibleGridHeight = it.boundsInWindow().height.toInt()
                                },
                                overscrollEffect = null,
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 4.dp,
                                    bottom = (inlineHeight - episodeCellHeight - 8.dp).coerceAtLeast(0.dp),
                                ),
                                horizontalArrangement = Arrangement.spacedBy(EpisodeSpacing),
                                verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 6.dp),
                            ) {
                                items(pageItems, key = { it }) { index ->
                                    val episode = rawEpisodes[index]
                                    val meta = state.episodeMeta.getOrNull(index)
                                    val selected = index == state.episodeIndex
                                    val pick = { onPlay(index) }
                                    val label = mode.episodeLabel(episode, index, meta)
                                    if (mode == EpisodeDisplayMode.TMDB && meta != null) {
                                        val description = meta.overview.orEmpty()
                                        val still = com.github.tvbox.osc.mobile.tmdb.TmdbApi.getImageUrl(meta.stillPath, "w300")
                                        if (modern) {
                                            ModernEpisodeCard(label, description, still, selected, playing, pick)
                                        } else {
                                            InlineRichEpisodeCell(label, description, still, selected, pick)
                                        }
                                    } else if (modern) {
                                        ModernEpisodeCell(episode, index, label, selected, compact, playing, pick)
                                    } else {
                                        EpisodeCell(
                                            episode = episode, index = index, label = label, selected = selected,
                                            compact = compact, wallpaperActive = wallpaperActive,
                                            wallpaperUseLightText = wallpaper.useLightText, onClick = pick,
                                        )
                                    }
                                }
                            }
                        } else {
                            Box(Modifier.fillMaxSize().padding(16.dp)) {
                                Text(
                                    text = if (state.sources.isEmpty()) "" else "当前线路暂无剧集",
                                    fontSize = 13.sp,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
        ) { measurables, constraints ->
            val childConstraints = constraints.copy(minHeight = 0)
            val intro = measurables[0].measure(childConstraints)
            val panel = measurables[1].measure(childConstraints)
            // verticalScroll 的 maxValue 从测量结果得到，拖动、fling、
            // 程序化滚动都只能到「播放源」贴住页签，不靠事后回拉或列表下标对齐。
            layout(constraints.maxWidth, intro.height + limitGapPx.toInt() + viewportHeightPx) {
                intro.placeRelative(0, 0)
                panel.placeRelative(0, intro.height)
            }
        }
    }
}

@Composable
private fun ItemGridTab(
    items: List<VodItem>,
    loading: Boolean,
    emptyText: String,
    onOpenItem: (VodItem) -> Unit,
    onRetry: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    if (loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                color = scheme.primary,
                strokeWidth = 2.dp,
                modifier = Modifier.size(26.dp),
            )
        }
        return
    }
    if (items.isEmpty() && com.github.tvbox.osc.mobile.ui.theme.isModernUi()) {
        Box(Modifier.fillMaxSize().padding(top = 36.dp), contentAlignment = Alignment.TopCenter) {
            com.github.tvbox.osc.mobile.ui.modern.ModernEmpty(
                icon = com.github.tvbox.osc.mobile.ui.modern.ModernIcons.Tv,
                title = emptyText,
                actions = { com.github.tvbox.osc.mobile.ui.modern.ModernButton("重试", onClick = onRetry, prominent = false, height = 38.dp) },
            )
        }
        return
    }
    if (items.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = emptyText,
                fontSize = 13.sp,
                color = scheme.onSurfaceVariant,
            )
            TextButton(onClick = onRetry) { Text("重试") }
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
    // 窄屏三列，横屏/平板按页签区宽度加列
    val columns = if (maxWidth < 480.dp) 3 else com.github.tvbox.osc.mobile.ui.adaptive.adaptiveColumns(maxWidth - 32.dp, 110.dp, 10.dp, min = 3, max = 8)
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        items(items.size) { index ->
            val item = items[index]
            PosterCard(item = item, onClick = { onOpenItem(item) }, onLongClick = {})
        }
    }
    }
}

/** 快搜：胶囊输入框+圆形搜索按钮 / 站源 chips / 按源分组小卡网格 */
@Composable
private fun QuickSearchTab(
    state: DetailUiState,
    onSearch: (String) -> Unit,
    onSelectSource: (Int) -> Unit,
    onOpenItem: (VodItem) -> Unit,
) {
    if (com.github.tvbox.osc.mobile.ui.theme.isModernUi()) {
        ModernQuickSearchTab(state, onSearch, onSelectSource, onOpenItem)
        return
    }
    val scheme = MaterialTheme.colorScheme
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var keyword by remember(state.info?.id) {
        mutableStateOf(state.quickKeyword.ifBlank { state.info?.name.orEmpty() })
    }
    // 回车和搜索按钮同一套：收键盘放焦点再发请求，结果不被输入法挡
    fun submit() {
        val word = keyword.trim()
        if (word.isEmpty()) return
        keyboard?.hide()
        focusManager.clearFocus()
        onSearch(word)
    }
    Column(Modifier.fillMaxSize()) {
        // 搜索栏
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(scheme.surfaceContainerHighest.copy(alpha = 0.6f))
                    .border(1.dp, scheme.outline.copy(alpha = 0.1f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Box(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    androidx.compose.foundation.text.BasicTextField(
                        value = keyword,
                        onValueChange = { keyword = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.sp,
                            color = scheme.onSurface,
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submit() }),
                        decorationBox = { inner ->
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                                Box(Modifier.fillMaxWidth().padding(end = 24.dp)) {
                                    if (keyword.isEmpty()) {
                                        Text(
                                            "输入关键词搜索...",
                                            fontSize = 14.sp,
                                            color = scheme.onSurfaceVariant.copy(alpha = 0.5f),
                                        )
                                    }
                                    inner()
                                }
                            }
                        },
                    )
                }
                if (keyword.isNotEmpty()) {
                    Icon(
                        Icons.Rounded.Clear,
                        contentDescription = "清空",
                        tint = scheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier
                            .size(18.dp)
                            .clickable { keyword = "" },
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            // 圆形搜索按钮
            Box(
                Modifier
                    .size(40.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(scheme.primary)
                    .clickable { submit() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = "搜索",
                    tint = scheme.onPrimary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        // 站源 chips 栏（搜索中左侧显示指示器；44dp 高）
        if (state.quickSearching || state.quickResults.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.quickSearching) {
                    Row(
                        Modifier.padding(start = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(
                            color = scheme.primary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "搜索中",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = scheme.primary,
                        )
                    }
                }
                androidx.compose.foundation.lazy.LazyRow(
                    Modifier.weight(1f),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(state.quickResults) { index, result ->
                        val isSelected = state.quickSelected == index
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(
                                    if (isSelected) scheme.primary
                                    else scheme.surfaceContainerHighest.copy(alpha = 0.7f),
                                )
                                .clickable { onSelectSource(index) }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                result.sourceName,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isSelected) scheme.onPrimary else scheme.onSurface,
                            )
                            Spacer(Modifier.width(6.dp))
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (isSelected) scheme.onPrimary.copy(alpha = 0.2f)
                                        else scheme.primary.copy(alpha = 0.15f),
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    "${result.items.size}",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) scheme.onPrimary else scheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
        // 结果网格：ratio 0.72、备注右上角徽标、28dp 文字区
        Box(Modifier.weight(1f)) {
            val selected = state.quickResults.getOrNull(state.quickSelected)
            when {
                state.quickSearching && selected == null ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = scheme.primary, strokeWidth = 3.dp, modifier = Modifier.size(32.dp))
                    }
                selected == null ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(48.dp),
                            )
                            Spacer(Modifier.height(12.dp))
                            Text("暂无搜索结果", fontSize = 15.sp, color = scheme.onSurfaceVariant)
                        }
                    }
                else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                    // 列数按页签区实际宽度算（横屏分栏后比屏宽窄）
                    val columns = kotlin.math.ceil(((maxWidth - 24.dp - 8.dp) / (120.dp + 8.dp)).toDouble())
                        .toInt().coerceAtLeast(2)
                    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                        columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(columns),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 12.dp, end = 12.dp, top = 8.dp, bottom = 100.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(selected.items.size) { index ->
                            QuickSearchCard(item = selected.items[index], onOpen = { onOpenItem(selected.items[index]) })
                        }
                    }
                }
            }
        }
    }
}

/** 快搜小卡：封面 0.72 + 右上备注徽标 + 单行标题 */
@Composable
private fun QuickSearchCard(item: VodItem, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpen),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.72f)
                .clip(RoundedCornerShape(12.dp))
                .background(scheme.surfaceVariant),
        ) {
            if (item.pic.isNotEmpty()) {
                coil3.compose.AsyncImage(
                    model = com.github.tvbox.osc.mobile.ui.image.rememberPicModel(item.pic),
                    contentDescription = item.name,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Rounded.Movie,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp).align(Alignment.Center),
                )
            }
            if (item.note.isNotEmpty()) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .widthIn(max = 92.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(scheme.primary.copy(alpha = 0.92f))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                ) {
                    Text(
                        stripHtmlTag(item.note),
                        color = scheme.onPrimary,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(30.dp)
                .padding(start = 6.dp, top = 6.dp, end = 6.dp, bottom = 2.dp),
        ) {
            Text(
                stripHtmlTag(item.name),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
}

private fun stripHtmlTag(text: String): String = text.replace(Regex("<[^>]*>"), "")

@Composable
private fun EmptyTab(title: String) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Text(
            text = "「$title」还没有接入",
            fontSize = 13.sp,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 40.dp),
        )
    }
}

@Composable
private fun DetailTabRow(
    tabs: List<String>,
    immersive: Boolean = false,
    modifier: Modifier = Modifier,
    selected: Int,
    onSelect: (Int) -> Unit,
    danmakuOn: Boolean,
    onToggleDanmaku: () -> Unit,
    onDanmakuSearch: () -> Unit,
    isFavorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(
                if (immersive) Brush.verticalGradient(
                    listOf(Color(0xE60E1116), Color(0x990E1116), Color(0x330E1116)),
                ) else Brush.verticalGradient(listOf(scheme.background, scheme.background)),
            )
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            items(tabs.size) { index ->
                val isSelected = index == selected
                Column(
                    Modifier
                        .testTag("detailTab$index")
                        .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(index) }),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // 文字在 36dp 行内居中，指示条贴 bar 底部（距底 4dp）
                    Box(Modifier.height(36.dp), contentAlignment = Alignment.Center) {
                        // 两状态同字重：这台设备粗体 CJK 字形的垂直度量与常规体不同，
                        // 行高裁剪也压不平，唯有同字重才能保证基线一致；选中靠颜色+指示条区分
                        Text(
                            text = tabs[index],
                            fontSize = 13.sp,
                            maxLines = 1,
                            fontWeight = FontWeight.SemiBold,
                            color = if (immersive) {
                                if (isSelected) Color.White else Color.White.copy(alpha = 0.6f)
                            } else if (isSelected) scheme.onSurface else scheme.onSurfaceVariant,
                        )
                    }
                    Box(
                        Modifier
                            .padding(bottom = 4.dp)
                            .width(18.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (isSelected) scheme.primary else Color.Transparent),
                    )
                }
            }
        }
        // 详情页 bar：弹幕搜索在左，弹幕开关在右（dm_on/dm_off 字体图标）。
        // 图标中心对齐页签文字中心（36dp 行），而不是整个 44dp bar
        Box(Modifier.height(36.dp)) {
            Row(
                Modifier.fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDanmakuSearch, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Rounded.ManageSearch,
                        contentDescription = "弹幕搜索",
                        tint = if (immersive) Color.White.copy(alpha = 0.8f) else scheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
                IconButton(onClick = onToggleDanmaku, modifier = Modifier.size(36.dp)) {
                    if (danmakuOn) {
                        DmOnIcon(iconSize = 22.dp, tint = if (immersive) Color.White else scheme.primary, label = "关闭弹幕")
                    } else {
                        DmOffIcon(iconSize = 22.dp, tint = if (immersive) Color.White.copy(alpha = 0.8f) else scheme.onSurfaceVariant, label = "开启弹幕")
                    }
                }
                // 弹幕开关右侧是收藏星标，已收藏时用 error 色
                IconButton(onClick = onToggleFavorite, modifier = Modifier.size(36.dp)) {
                    Icon(
                        if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = if (isFavorite) "取消收藏" else "收藏",
                        tint = if (isFavorite) scheme.error else scheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun IntroCard(
    info: DetailInfo,
    tmdb: com.github.tvbox.osc.mobile.data.DetailTmdbInfo?,
    tmdbAmbientActive: Boolean = false,
    loading: Boolean,
    onToggle: () -> Unit,
    onShowPoster: () -> Unit,
    onOpenLink: (VodLinkSpan) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    // 用户壁纸：直接贴上去（有壁纸时提前 return：
    // Padding(8,6,8,4)+Row[海报,元数据]，无卡片无底色无边框无海报水印）
    val wallpaperActive by com.github.tvbox.osc.mobile.ui.wallpaper.WallpaperStore.state
        .collectAsStateWithLifecycle()
    if (wallpaperActive.isActive) {
        val wallpaper = wallpaperActive
        val summaryW = summaryLines(info, tmdb)
        val posterUrlW = tmdb?.posterPath?.takeIf { it.isNotEmpty() }
            ?.let { com.github.tvbox.osc.mobile.tmdb.TmdbApi.getImageUrl(it, "w500") }?.ifEmpty { null }
            ?: info.pic.ifEmpty { null }
        Row(
            modifier
                .padding(start = 8.dp, top = 6.dp, end = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                Modifier
                    .size(width = 105.dp, height = 140.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.Black.copy(alpha = 0.18f))
                    .clickable(onClick = onShowPoster),
            ) {
                if (posterUrlW != null) {
                    AsyncImage(
                        model = rememberPicModel(posterUrlW),
                        contentDescription = info.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = 140.dp)
                    .testTag("detailIntroInfo")
                    .clickable(onClick = onToggle),
            ) {
                Text(
                    text = info.name,
                    fontSize = detailTitleFontSize(16),
                    lineHeight = detailTitleLineHeight(),
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                if (info.sourceName.isNotBlank()) {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(scheme.primaryContainer.copy(alpha = 0.5f))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.Source,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = info.sourceName,
                            fontSize = 13.sp,
                            color = scheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                if (loading) {
                    listOf(1f, 1f, 0.62f).forEachIndexed { index, fraction ->
                        Box(
                            Modifier
                                .padding(top = if (index == 0) 2.dp else 9.dp)
                                .fillMaxWidth(fraction)
                                .height(11.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(scheme.onSurfaceVariant.copy(alpha = 0.12f)),
                        )
                    }
                } else {
                    VodLinkText(
                        text = summaryW.joinToString("\n"),
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        // 元数据摘要 = secondaryTextColor（壁纸模式比 outline 深得多）
                        color = wallpaper.secondaryTextColor(),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        onOpenLink = onOpenLink,
                    )
                }
            }
        }
        return
    }
    val shape = RoundedCornerShape(22.dp)
    // 沉浸模式：黑玻璃卡（black 0.24 + 白 0.08 边框）
    val immersiveCard = tmdbAmbientActive
    // TMDB 匹配时：海报/简介/年份优先用 TMDB
    val posterUrl = tmdb?.posterPath
        ?.takeIf { it.isNotEmpty() }
        ?.let { com.github.tvbox.osc.mobile.tmdb.TmdbApi.getImageUrl(it, "w500") }
        ?.ifEmpty { null }
        ?: info.pic.ifEmpty { null }
    val summary = remember(info, tmdb) { summaryLines(info, tmdb) }
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (immersiveCard) Color.Transparent else scheme.surfaceContainerHighest.copy(alpha = 0.9f))
            .then(
                if (immersiveCard) Modifier
                else Modifier.border(1.dp, scheme.outlineVariant.copy(alpha = 0.28f), shape),
            ),
    ) {
        if (posterUrl != null && !immersiveCard) {
            AsyncImage(
                model = rememberPicModel(posterUrl),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .alpha(0.24f),
            )
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                scheme.surface.copy(alpha = 0.94f),
                                scheme.surface.copy(alpha = 0.72f),
                                scheme.surface.copy(alpha = 0.34f),
                            ),
                            endX = 900f,
                        ),
                    ),
            )
        }
        Row(Modifier.padding(if (immersiveCard) 0.dp else 14.dp)) {
            Box(
                Modifier
                    .size(width = 105.dp, height = 140.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(scheme.surfaceVariant)
                    .clickable(onClick = onShowPoster),
            ) {
                if (posterUrl != null) {
                    AsyncImage(
                        model = rememberPicModel(posterUrl),
                        contentDescription = info.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = 140.dp)
                    .testTag("detailIntroInfo")
                    .clickable(onClick = onToggle),
            ) {
                // 有 TMDB logo 时标题行换成 logo 图（h38 + 投影）
                val logoUrl = tmdb?.displayLogoPath?.takeIf { it.isNotEmpty() }
                    ?.let { com.github.tvbox.osc.mobile.tmdb.TmdbApi.getImageUrl(it, "original") }.orEmpty()
                if (logoUrl.isNotEmpty()) {
                    Box(Modifier.fillMaxWidth().height(38.dp)) {
                        AsyncImage(
                            model = rememberPicModel(logoUrl),
                            contentDescription = info.name,
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.CenterStart,
                            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
                                Color.Black,
                                androidx.compose.ui.graphics.BlendMode.SrcIn,
                            ),
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    translationY = 4.dp.toPx()
                                    alpha = 0.36f
                                }
                                .blur(10.dp),
                        )
                        AsyncImage(
                            model = rememberPicModel(logoUrl),
                            contentDescription = info.name,
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.CenterStart,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                } else {
                    Text(
                        text = info.name,
                        fontSize = detailTitleFontSize(16),
                        lineHeight = detailTitleLineHeight(),
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(8.dp))
                if (info.sourceName.isNotBlank()) {
                    // 沉浸时白玻璃白字，普通模式保持主色样式
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (immersiveCard) Color.White.copy(alpha = 0.15f)
                                else scheme.primaryContainer.copy(alpha = 0.5f),
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.Source,
                            contentDescription = null,
                            tint = if (immersiveCard) Color.White else scheme.primary,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = info.sourceName,
                            fontSize = 13.sp,
                            color = if (immersiveCard) Color.White else scheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                if (loading) {
                    listOf(1f, 1f, 0.62f).forEachIndexed { index, fraction ->
                        Box(
                            Modifier
                                .padding(top = if (index == 0) 2.dp else 9.dp)
                                .fillMaxWidth(fraction)
                                .height(11.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(scheme.onSurfaceVariant.copy(alpha = 0.12f)),
                        )
                    }
                } else {
                    VodLinkText(
                        text = summary.joinToString("\n"),
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        color = if (immersiveCard) androidx.compose.ui.graphics.Color.White.copy(alpha = 0.9f) else scheme.outline,
                        maxLines = 4,
                        style = if (immersiveCard) {
                            androidx.compose.ui.text.TextStyle(
                                shadow = androidx.compose.ui.graphics.Shadow(
                                    color = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.8f),
                                    blurRadius = 12f,
                                ),
                            )
                        } else androidx.compose.ui.text.TextStyle.Default,
                        overflow = TextOverflow.Ellipsis,
                        onOpenLink = onOpenLink,
                    )
                }
            }
        }
    }
}

/** T4IntroDetailPanel：全屏时默认 70% 屏高，非全屏时从播放器底边铺到窗口底部。
 *  详情正文独立滚动，不改变外层限位。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IntroDetailSheet(
    info: DetailInfo,
    loading: Boolean,
    onDismiss: () -> Unit,
    onOpenLink: (VodLinkSpan) -> Unit = {},
    anchorTop: Dp? = null,
    /** 与播放器平级：直接铺在播放器下方那块区域里，不弹窗、不遮罩、不圆角 */
    inline: Boolean = false,
) {
    com.github.tvbox.osc.mobile.ui.wallpaper.BaseThemeOverlay {
    val scheme = MaterialTheme.colorScheme
    val modern = com.github.tvbox.osc.mobile.ui.theme.isModernUi()
    val sheetRadius = if (modern) 22.dp else 16.dp
    if (inline) {
        Column(
            Modifier
                .fillMaxSize()
                .background(scheme.surface)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .testTag("detailIntroSheet"),
        ) {
            if (modern) ModernIntroSheetContent(info, loading, onDismiss, onOpenLink, inline = true)
            else IntroDetailSheetContent(info, loading, onDismiss, onOpenLink, scheme)
        }
    } else if (anchorTop != null) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            // 弹窗有独立 Window，底部图标应跟随面板底色，而不是后面的沉浸播放页。
            val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
            SideEffect {
                dialogWindow?.let { window ->
                    @Suppress("DEPRECATION")
                    window.navigationBarColor = android.graphics.Color.TRANSPARENT
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                        window.isNavigationBarContrastEnforced = false
                    }
                    WindowCompat.getInsetsController(window, window.decorView)
                        .isAppearanceLightNavigationBars = !scheme.surface.isDarkTone()
                }
            }
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)).clickable(onClick = onDismiss),
                )
                Box(Modifier.fillMaxSize().padding(top = anchorTop)) {
                    Column(
                        Modifier
                            // Dialog 是 edge-to-edge，配置中的 screenHeightDp 可能不含系统栏，
                            // 不能用它计算底边；旋转和系统栏恢复后直接跟随窗口重新测量。
                            .fillMaxSize()
                            .clip(RoundedCornerShape(topStart = sheetRadius, topEnd = sheetRadius))
                            .background(scheme.surface)
                            .testTag("detailIntroSheet")
                            .windowInsetsPadding(WindowInsets.navigationBars),
                    ) {
                        if (modern) ModernIntroSheetContent(info, loading, onDismiss, onOpenLink)
                        else IntroDetailSheetContent(info, loading, onDismiss, onOpenLink, scheme)
                    }
                }
            }
        }
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            dragHandle = null,
            shape = RoundedCornerShape(topStart = sheetRadius, topEnd = sheetRadius),
            containerColor = scheme.surface,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(com.github.tvbox.osc.mobile.ui.adaptive.adaptiveSheetHeight(0.7f))
                    .testTag("detailIntroSheet"),
            ) {
                if (modern) ModernIntroSheetContent(info, loading, onDismiss, onOpenLink)
                else IntroDetailSheetContent(info, loading, onDismiss, onOpenLink, scheme)
            }
        }
    }
    }
}

@Composable
private fun ColumnScope.IntroDetailSheetContent(
    info: DetailInfo,
    loading: Boolean,
    onDismiss: () -> Unit,
    onOpenLink: (VodLinkSpan) -> Unit,
    scheme: androidx.compose.material3.ColorScheme,
) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("详情", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "关闭详情") }
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState())
                    .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 100.dp),
            ) {
                Text(info.name, fontSize = detailTitleFontSize(16), lineHeight = detailTitleLineHeight(), fontWeight = FontWeight.Medium)
                Text(
                    listOf(info.type, info.area, info.year.takeIf { it > 0 }?.toString().orEmpty())
                        .filter { it.isNotBlank() }.joinToString(" · "),
                    fontSize = 12.sp, color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                val sections = listOf(
                    "备注" to info.remarks,
                    "演职人员" to info.actor,
                    "导演" to info.director,
                    "简介" to if (loading) "正在加载简介…" else stripHtml(info.content).ifBlank { "暂无简介" },
                )
                sections.filter { it.second.isNotBlank() }.forEach { (title, content) ->
                    Text("$title：", fontSize = 16.sp, modifier = Modifier.padding(top = 20.dp, bottom = 4.dp))
                    VodLinkText(
                        text = stripHtml(content),
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                        color = scheme.onSurfaceVariant,
                        onOpenLink = onOpenLink,
                    )
                }
            }
}

@Composable
private fun SourceSelector(
    sources: List<PlaySource>,
    selected: Int,
    onSelect: (Int) -> Unit,
    immersive: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier) {
        Text(
            text = "播放源",
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = if (immersive) Color.White else scheme.onSurface,
            style = if (immersive) androidx.compose.ui.text.TextStyle(
                shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.8f), blurRadius = 8f),
            ) else androidx.compose.ui.text.TextStyle.Default,
        )
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(sources.size) { index ->
                val source = sources[index]
                val isSelected = index == selected
                Row(
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isSelected) scheme.primaryContainer else Color.Transparent)
                        .border(
                            width = 1.2.dp,
                            color = if (isSelected) scheme.primary
                            else scheme.outlineVariant.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(16.dp),
                        )
                        .clickable { onSelect(index) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = source.flag.ifBlank { "线路${index + 1}" },
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSelected) scheme.primary else scheme.onSurfaceVariant,
                    )
                    if (source.episodes.isEmpty()) {
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = scheme.error.copy(alpha = 0.7f),
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 画质行：播放源下面一行，「画质」标题 + 32dp 横排 chips，选中高亮；
 * 点击直接换地址重播，不重新请求 spider。
 */
@Composable
private fun QualitySelector(
    qualities: List<com.github.tvbox.osc.mobile.data.QualityItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    immersive: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier) {
        Text(
            text = "画质",
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = if (immersive) Color.White else scheme.onSurface,
            style = if (immersive) androidx.compose.ui.text.TextStyle(
                shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.8f), blurRadius = 8f),
            ) else androidx.compose.ui.text.TextStyle.Default,
        )
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(qualities.size) { index ->
                val quality = qualities[index]
                val isSelected = index == selected
                Row(
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isSelected) scheme.primaryContainer else Color.Transparent)
                        .border(
                            width = if (isSelected) 1.6.dp else 1.dp,
                            color = if (isSelected) scheme.primary
                            else scheme.outlineVariant.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(16.dp),
                        )
                        .clickable { onSelect(index) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = quality.name,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSelected) scheme.primary else scheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** 选集格高度 */
private val EpisodeCellHeight = 38.dp

/** 选集格间距 */
private val EpisodeSpacing = 8.dp

/** 每行标题距上一块的留白 */
private val ItemTopGap = 16.dp

/** 合集视口高度：420 起，最多 560，屏高 55% */
@Composable
private fun inlineEpisodeHeight(): Dp {
    val screen = LocalConfiguration.current.screenHeightDp.dp
    return maxOf(420.dp, minOf(560.dp, screen * 0.55f))
}

/**
 * 详情页的滚动分工：外层最多滚到「播放源」贴住页签，
 * 合集下面那块是独立视口，它滚到顶再往下拉，位移还给外层。
 */
private class DetailScrollGate(
    private val pageState: ScrollState,
) {
    private var content: LayoutCoordinates? = null
    private var limit: LayoutCoordinates? = null

    fun setContent(coordinates: LayoutCoordinates) {
        content = coordinates
    }

    fun setLimit(coordinates: LayoutCoordinates) {
        limit = coordinates
    }

    /** 播放源块在内容中的真实偏移 - 当前外层滚动偏移。 */
    private fun remainPx(): Float {
        val content = content
        val limit = limit
        val sourceTop = if (content?.isAttached == true && limit?.isAttached == true) {
            content.localPositionOf(limit, Offset.Zero).y
        } else {
            pageState.maxValue.toFloat()
        }
        return (sourceTop - pageState.value).coerceAtLeast(0f)
    }

    val episodeConnection = object : NestedScrollConnection {
        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource,
        ): Offset {
            // 先让选集消费。只有到顶后的下拉余量才交给外层；向上到末行
            // 的余量在这里截断，不能被父 scrollable 拿去继续收起简介。
            if (available.y > 0f) scrollOuter(-available.y)
            return Offset(0f, available.y)
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
            Velocity(0f, available.y)
    }

    private fun scrollOuter(delta: Float): Float {
        // dispatchRawDelta 会绕过 nested scroll，因此这里仍然先裁剪。
        val allowed = delta.coerceIn(-pageState.value.toFloat(), remainPx())
        return pageState.dispatchRawDelta(allowed)
    }
}

@Composable
private fun EpisodeHeader(
    current: Episode?,
    reversed: Boolean,
    mode: EpisodeDisplayMode,
    nextMode: EpisodeDisplayMode,
    resolving: Boolean,
    immersive: Boolean = false,
    onToggleReversed: () -> Unit,
    onToggleLayout: () -> Unit,
    onLocate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val immersiveShadow = androidx.compose.ui.text.TextStyle(
        shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.8f), blurRadius = 8f),
    )
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("合集", fontSize = 14.sp, color = if (immersive) Color.White else scheme.onSurface, style = if (immersive) immersiveShadow else androidx.compose.ui.text.TextStyle.Default)
        Spacer(Modifier.width(8.dp))
        Text(
            text = if (current != null) "正在播放：${current.name}" else "请选择集数",
            fontSize = 12.sp,
            color = if (immersive) Color.White.copy(alpha = 0.85f) else scheme.onSurfaceVariant,
            style = if (immersive) immersiveShadow else androidx.compose.ui.text.TextStyle.Default,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (resolving) {
            CircularProgressIndicator(
                color = scheme.primary,
                strokeWidth = 2.dp,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        IconButton(onClick = onToggleLayout) {
            Icon(
                imageVector = mode.icon(modern = false),
                contentDescription = "切换为${nextMode.label}",
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
            )
        }
        IconButton(onClick = onLocate) {
            Icon(
                Icons.Rounded.MyLocation,
                contentDescription = "定位当前集",
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
            )
        }
        IconButton(onClick = onToggleReversed) {
            Icon(
                imageVector = if (reversed) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                contentDescription = if (reversed) "切换为正序" else "切换为倒序",
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
private fun EpisodeRangeBar(
    pageCount: Int,
    selectedPage: Int,
    totalCount: Int,
    reversed: Boolean,
    immersive: Boolean,
    wallpaperActive: Boolean,
    wallpaperUseLightText: Boolean,
    onSelectPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val wallpaperBase = if (wallpaperUseLightText) Color.Black else Color.White
    LazyRow(
        modifier.fillMaxWidth().testTag("detailEpisodeRangeBar"),
        state = rememberSelectionRowState(selectedPage),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(pageCount) { index ->
            val label = episodeRangeLabel(index, totalCount, reversed)
            val selected = index == selectedPage
            val bg = when {
                wallpaperActive && selected -> wallpaperBase.copy(alpha = 0.28f)
                wallpaperActive -> wallpaperBase.copy(alpha = 0.12f)
                immersive && selected -> Color.White.copy(alpha = 0.24f)
                immersive -> Color.White.copy(alpha = 0.10f)
                selected -> scheme.primaryContainer
                else -> scheme.surfaceContainerHighest.copy(alpha = 0.45f)
            }
            val fg = when {
                immersive -> if (selected) Color.White else Color.White.copy(alpha = 0.78f)
                wallpaperActive -> scheme.onSurface
                selected -> scheme.primary
                else -> scheme.onSurfaceVariant
            }
            Box(
                Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(bg)
                    .selectable(selected = selected, onClick = { onSelectPage(index) })
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    fontSize = 12.5.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = fg,
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EpisodeCell(
    episode: Episode,
    index: Int,
    label: String,
    selected: Boolean,
    compact: Boolean,
    wallpaperActive: Boolean,
    wallpaperUseLightText: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    val wallpaperContrastBase = if (wallpaperUseLightText) Color.Black else Color.White
    // 长按看完整集名
    var fullName by remember { mutableStateOf<String?>(null) }
    fullName?.let { EpisodeNameOverlay("第 ${index + 1} 集", it) { fullName = null } }
    Box(
        Modifier
            .fillMaxWidth()
            .height(if (compact) EpisodeCellHeight else 46.dp)
            .clip(shape)
            .background(
                when {
                    wallpaperActive && selected -> wallpaperContrastBase.copy(alpha = 0.28f)
                    wallpaperActive -> wallpaperContrastBase.copy(alpha = 0.12f)
                    selected -> scheme.primaryContainer
                    else -> scheme.surfaceContainerHighest.copy(alpha = 0.45f)
                },
            )
            .then(
                when {
                    wallpaperActive && selected -> Modifier.border(1.5.dp, scheme.onSurface.copy(alpha = 0.92f), shape)
                    wallpaperActive -> Modifier
                    selected -> Modifier.border(1.2.dp, scheme.primary, shape)
                    else -> Modifier
                },
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = { fullName = episode.name.ifBlank { "第${index + 1}集" } },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (wallpaperActive) scheme.onSurface else if (selected) scheme.primary else scheme.onSurface,
            lineHeight = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/** 头部简介：TMDB 优先（类型 · 年份 / 简介 / 演员 / 导演），否则用接口数据 */
internal fun summaryLines(info: DetailInfo, tmdb: com.github.tvbox.osc.mobile.data.DetailTmdbInfo?): List<String> {
    val lines = ArrayList<String>(5)
    if (tmdb != null) {
        val head = listOfNotNull(
            tmdb.genres?.takeIf { it.isNotBlank() },
            tmdb.year?.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
        if (head.isNotEmpty()) lines += head
        if (tmdb.rating != null && tmdb.rating > 0) lines += "TMDB 评分：%.1f".format(tmdb.rating)
        if (!tmdb.overview.isNullOrBlank()) {
            lines += "简介：${tmdb.overview.trim()}"
        } else {
            lines += "简介：${stripHtml(info.content).ifBlank { "暂无简介" }}"
        }
        return lines
    }
    val head = listOfNotNull(
        info.type.takeIf { it.isNotBlank() },
        info.area.takeIf { it.isNotBlank() },
        info.year.takeIf { it > 0 }?.toString(),
    ).joinToString(" · ")
    if (head.isNotEmpty()) lines += head
    if (info.remarks.isNotBlank()) lines += "备注：${info.remarks}"
    if (info.actor.isNotBlank()) lines += "演员：${info.actor}"
    if (info.director.isNotBlank()) lines += "导演：${info.director}"
    lines += "简介：${stripHtml(info.content).ifBlank { "暂无简介" }}"
    return lines
}

/** 接口里的简介常带 HTML，简单压成纯文本 */
internal fun stripHtml(raw: String): String {
    if (raw.isBlank()) return ""
    var text = raw
    repeat(2) { text = text.replace("&amp;", "&") }
    return text
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("(?i)</p>"), "\n")
        .replace(Regex("<[^>]+>"), "")
        .replace(Regex("&#[0-9]+;"), "")
        .replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace(Regex("[ \\t]{2,}"), " ")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()
}

/** 播放器底部影片卡第二行：备注 / 导演 / 演员 */
/** 横屏左栏播放器下面的正在播：片名、当前集、线路与演职员，内容多时自己滚动 */
@Composable
private fun LandscapeNowPlaying(state: DetailUiState, immersive: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val info = state.effectiveInfo ?: state.info ?: return
    val primary = if (immersive) Color.White else scheme.onSurface
    val secondary = if (immersive) Color.White.copy(alpha = 0.72f) else scheme.onSurfaceVariant
    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 12.dp),
    ) {
        Text(
            info.name,
            color = primary,
            fontSize = detailTitleFontSize(17),
            lineHeight = detailTitleLineHeight(),
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val episode = state.currentEpisode?.name.orEmpty()
        val line = listOfNotNull(
            episode.takeIf { it.isNotBlank() }?.let { "正在播放 $it" },
            state.currentSource?.flag?.takeIf { it.isNotBlank() },
            info.year.takeIf { it > 0 }?.toString(),
            info.area.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
        if (line.isNotBlank()) {
            Text(line, color = secondary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        }
        val meta = detailMeta(state)
        if (meta.isNotBlank()) {
            Text(meta, color = secondary, fontSize = 12.sp, lineHeight = 17.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

private fun detailMeta(state: DetailUiState): String {
    val info = state.info ?: return ""
    return listOfNotNull(
        info.remarks.takeIf { it.isNotBlank() }?.let { "备注 $it" },
        info.director.takeIf { it.isNotBlank() }?.let { "导演 $it" },
        info.actor.takeIf { it.isNotBlank() }?.let { "演员 $it" },
    ).joinToString("  /  ")
}

/**
 * 沉浸背景：双层大图（清晰 0.28 + 模糊 24dp 0.74 放大 1.12），黑色遮罩组（8% 纯色 + 纵向/横向/径向渐变），换图 1800ms 交叉淡入（轮换在调用方）。
 */
@Composable
private fun AmbientBackground(url: String) {
    Box(Modifier.fillMaxSize()) {
        Crossfade(
            targetState = url,
            animationSpec = tween(1800),
            label = "ambient",
        ) { current ->
            // 同一张图两层：底层原图清晰 28%，
            // 上层模糊 24dp 74% 放大 1.12 浮在清晰层上（不是糊在黑底上），
            // 视觉上"看得清又柔和"就是这么来的
            Box(Modifier.fillMaxSize()) {
                AsyncImage(
                    model = rememberPicModel(current),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(0.28f),
                )
                AsyncImage(
                    model = rememberPicModel(current),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(24.dp)
                        .graphicsLayer {
                            scaleX = 1.12f
                            scaleY = 1.12f
                            alpha = 0.74f
                        },
                )
            }
        }
        // 遮罩组：纯黑8% + 纵向 2/8/16/26% + 横向 8/0/5% + 径向 primary 泛光
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.08f)))
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color.Black.copy(alpha = 0.02f),
                        0.18f to Color.Black.copy(alpha = 0.08f),
                        0.56f to Color.Black.copy(alpha = 0.16f),
                        1.0f to Color.Black.copy(alpha = 0.26f),
                    ),
                ),
            ),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0.0f to Color.Black.copy(alpha = 0.08f),
                        0.5f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.05f),
                    ),
                ),
            ),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to Color.White.copy(alpha = 0.02f),
                        0.22f to MaterialTheme.colorScheme.primary.copy(alpha = 0.07f),
                        0.56f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.1f),
                    ),
                    center = androidx.compose.ui.geometry.Offset(0.5f, 0.09f),
                    radius = 1.66f,
                ),
            ),
        )
    }
}

/** 详情页内嵌选集的富集卡：剧照 + 第X集标题 + 简介 */
@Composable
private fun InlineRichEpisodeCell(
    title: String,
    description: String,
    still: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) scheme.primaryContainer else scheme.surfaceContainerHighest.copy(alpha = 0.45f))
            .then(if (selected) Modifier.border(1.2.dp, scheme.primary, shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(width = 96.dp, height = 54.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(scheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            if (still.isNotEmpty()) {
                AsyncImage(
                    model = rememberPicModel(still),
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) scheme.primary else scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (description.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = description,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
