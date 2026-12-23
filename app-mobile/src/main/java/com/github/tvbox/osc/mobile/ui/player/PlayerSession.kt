package com.github.tvbox.osc.mobile.ui.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.ConnectivityManager
import android.os.Handler
import android.widget.Toast
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.PixelCopy
import android.view.View
import android.widget.FrameLayout
import androidx.media3.common.MediaChapter
import androidx.media3.common.MediaEdition
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.github.tvbox.osc.api.DanmakuApi
import com.github.tvbox.osc.bean.DanmuSearchResult
import com.github.tvbox.osc.cache.CacheManager
import com.github.tvbox.osc.mobile.data.ExternalSubtitle
import com.github.tvbox.osc.mobile.data.PlayRequest
import com.github.tvbox.osc.mobile.data.Segment
import com.github.tvbox.osc.mobile.data.SegmentRepository
import com.github.tvbox.osc.mobile.data.PlaybackHistory
import com.github.tvbox.osc.mobile.data.PreloadProgressSnapshot
import com.github.tvbox.osc.mobile.data.SeamlessQueueDriver
import com.github.tvbox.osc.mobile.data.WatchTimeStore
import com.github.tvbox.osc.mobile.data.push.MobilePlayResolver
import com.github.tvbox.osc.player.ExoPlayer
import com.github.tvbox.osc.player.IjkMediaPlayer
import com.github.tvbox.osc.player.MyVideoView
import com.github.tvbox.osc.player.TrackInfoBean
import com.github.tvbox.osc.player.danmu.DanmuController
import com.github.tvbox.osc.player.danmu.DanmuLoadController
import com.github.tvbox.osc.player.danmu.FrameDanmakuView
import com.github.tvbox.osc.player.danmu.FrameDanmuController
import com.github.tvbox.osc.player.danmu.DanmuStateListener
import com.github.tvbox.osc.subtitle.widget.SimpleSubtitleView
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.util.DanmuHelper
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.MD5
import com.github.tvbox.osc.util.PlayerHelper
import com.orhanobut.hawk.Hawk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okio.ByteString.Companion.encodeUtf8
import kotlin.math.abs
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode
import org.json.JSONObject
import xyz.doikki.videoplayer.player.PlaybackEventLog
import xyz.doikki.videoplayer.player.ProgressManager
import xyz.doikki.videoplayer.player.VideoView

/** 音轨 / 视轨 / 内挂字幕 */
enum class TrackKind { Audio, Video, Subtitle }

/** 播放顺序 */
enum class RepeatMode(val label: String) {
    Order("顺序播放"),
    Loop("列表循环"),
    One("单集循环"),
}

/**
 * 一个播放会话：视频、弹幕、字幕三块视图都挂在它自己的宿主里。
 * 内嵌和全屏只是宿主尺寸不同，播放器实例始终是同一个，切全屏不重播。
 */
private const val PLAYBACK_ERROR_HINT = "播放出错，换条线路或换播放内核试试"

class PlayerSession(context: Context) : SeamlessQueueDriver {

    private val media3Available get() = com.github.tvbox.osc.mobile.bootstrap.CapabilityBootstrap.hasCapability("media3")
    private val ijkAvailable get() = com.github.tvbox.osc.mobile.bootstrap.CapabilityBootstrap.hasCapability("ijk")
    private fun xyz.doikki.videoplayer.player.AbstractPlayer?.installedExo(): ExoPlayer? =
        if (media3Available) this as? ExoPlayer else null

    private val appContext = context.applicationContext

    /** 视频 + 弹幕 + 字幕，交给 Compose 的 AndroidView 承载 */
    val host = FrameLayout(context)

    val videoView = MyVideoView(context)

    /** 弹幕渲染引擎按设置挑：逐帧引擎跟随屏幕刷新，旧引擎保留作对照和回退 */
    private val frameDanmaku = DanmuHelper.useFrameEngine()
    private val danmakuView: android.view.View =
        if (frameDanmaku) FrameDanmakuView(context) else MobileDanmakuView(context)
    private val subtitleView = SimpleSubtitleView(context)
    internal val exoSubtitleView = MobileSubtitleView(context)
    private var subtitleGeneration = 0
    internal var externalSubtitleUrl by mutableStateOf("")
        private set
    /** 当前外挂字幕的展示名（在线搜索/本地导入挂载时记录，面板高亮用） */
    internal var externalSubtitleLabel by mutableStateOf("")
        private set
    internal val externalTextTracks: List<ExternalSubtitle>
        get() = request?.let { active ->
            active.externalSubtitles.ifEmpty {
                if (active.subtitle.isBlank()) emptyList() else listOf(ExternalSubtitle(active.subtitle))
            }.filterNot { isPgsSubtitle(it.url) }
        }.orEmpty()
    private var audioModeOverridden = false
    private var subtitleColorValue = android.graphics.Color.WHITE
    private var boundSubtitlePlayer: Any? = null
    private var danmuController: DanmuController? = null

    /** WS 实时弹幕：弹幕地址为 ws:// 时起连接，逐条推入弹幕层 */
    private var wsDanmaku: WsDanmakuService? = null

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var autoMatchKey: String? = null
    /** 预置画面：prepared 后立刻暂停，停在首帧 */
    private var pauseOnPrepared = false

    private val main = Handler(Looper.getMainLooper())
    private val watchTimer = PlaybackWatchTimer()
    private var watchTimeActive = false
    private val ticker = object : Runnable {
        override fun run() {
            updateWatchTime()
            syncProgress()
            // 会话还在（未结束/未出错）就持续轮询，不依赖 playing，防止状态卡死
            val alive = playState != VideoView.STATE_IDLE &&
                playState != VideoView.STATE_ERROR &&
                playState != VideoView.STATE_PLAYBACK_COMPLETED
            if (alive) main.postDelayed(this, 400)
        }
    }

    var title by mutableStateOf("")
        private set
    var playing by mutableStateOf(false)
        private set
    var position by mutableLongStateOf(0L)
        private set
    var duration by mutableLongStateOf(0L)
        private set
    var buffered by mutableIntStateOf(0)
        private set
    var playState by mutableIntStateOf(VideoView.STATE_IDLE)
        private set
    var speed by mutableFloatStateOf(if (PlaybackPrefs.rememberSpeed) Hawk.get<Float>(HawkConfig.PLAY_SPEED, 1f) else 1f)
        private set
    var scale by mutableIntStateOf(Hawk.get<Int>(HawkConfig.PLAY_SCALE, 0))
        private set
    var engine by mutableIntStateOf(Hawk.get<Int>(HawkConfig.PLAY_TYPE, 2))
        private set
    /** 当前地址的解析器名，空 = 直连 */
    var parseFrom by mutableStateOf("")
        private set
    /** 能不能换解析：只有接口按解析列表（jx / VIP flag）解析的才算 */
    var canReparse by mutableStateOf(false)
        private set
    /** 换解析进行中，解析面板显示进度 */
    var reparseBusy by mutableStateOf(false)
        private set
    var message by mutableStateOf("")
        private set

    /** 出错后过一会儿还在错才提示：本地代理冷启动那次失败通常会被播放器自己重试掉 */
    private val errorWatchdog = Runnable {
        if (videoView.currentPlayState == VideoView.STATE_ERROR) {
            // A failed signed live URL must be resolved again, not opened in a loop.
            if (request?.isLive == true && !liveRecoveryAttempted) {
                liveRecoveryAttempted = true
                if (refreshLivePlayback()) return@Runnable
            }
            message = PLAYBACK_ERROR_HINT
        }
    }
    private var liveRecoveryAttempted = false
    private var pendingLiveRefresh: PlayRequest? = null
    private var preloadRecoveryAttempted = false
    private var preloadPreparedOnce = false
    private var lastPreloadHitSummary = ""
    private var episodeWatchedMs = 0L
    private var lastWatchTickElapsedMs = 0L
    private var queuedSeamlessToken: String? = null
    private var queuedSeamlessRequest: PlayRequest? = null
    private var adoptedSeamlessToken: String? = null
    var hasDanmaku by mutableStateOf(false)
        private set
    var danmakuOn by mutableStateOf(DanmuHelper.isOpen())
        private set
    var subtitleOn by mutableStateOf(false)
        private set
    var subtitleDelay by mutableLongStateOf(0L)
        private set
    var videoDecode by mutableIntStateOf(PlaybackPrefs.videoDecode)
        private set
    var audioDecode by mutableIntStateOf(PlaybackPrefs.audioDecode)
        private set
    var dolbyVisionOutput by mutableIntStateOf(PlaybackPrefs.dolbyVisionOutput)
        private set
    var discChapters by mutableStateOf<List<MediaChapter>>(emptyList())
        private set
    var discEditions by mutableStateOf<List<MediaEdition>>(emptyList())
        private set
    var subtitlePosition by mutableIntStateOf(Hawk.get<Int>("mobile_sub_pos", 0))
        private set
    var subtitleOffsetPercent by mutableIntStateOf(
        Hawk.get<Int>("mobile_sub_offset_percent", (subtitleLift(subtitlePosition) * 100).toInt()).coerceIn(0, 60),
    )
        private set
    var subtitleSize by mutableIntStateOf(Hawk.get<Int>("mobile_sub_text_size", 24).coerceIn(12, 72))
        private set
    var subtitleColor by mutableIntStateOf(Hawk.get<Int>("mobile_sub_color", 0))
        private set
    var subtitleStroke by mutableStateOf(Hawk.get<Boolean>("mobile_sub_stroke", false))
        private set
    var danmakuLines by mutableIntStateOf(DanmuHelper.getMaxLine())
        private set
    var danmakuScale by mutableFloatStateOf(DanmuHelper.getSizeScale())
        private set
    var danmakuSpeed by mutableFloatStateOf(DanmuHelper.getSpeed())
        private set
    var danmakuAlpha by mutableFloatStateOf(DanmuHelper.getAlpha())
        private set
    var danmakuStroke by mutableIntStateOf(DanmuHelper.getStroke())
        private set
    var danmakuMargin by mutableIntStateOf(DanmuHelper.getMargin())
        private set
    var muted by mutableStateOf(false)
    /** 视频本身宽高比，0 表示还没拿到 */
    var videoAspect by mutableFloatStateOf(0f)
        private set
    var videoSizeText by mutableStateOf("")
        private set
    /** 实时网速，字节/秒 */
    var tcpSpeed by mutableLongStateOf(0L)
        private set
    var mirrored by mutableStateOf(false)
        private set
    var flipY by mutableStateOf(false)
        private set
    /** 纯音频：画面变透明，声音继续 */
    var audioOnly by mutableStateOf(false)
        private set
    /** 当前播放请求提供的封面、歌手和歌词行，供纯音频视觉层使用。 */
    var mediaPoster by mutableStateOf("")
        private set
    var singer by mutableStateOf("")
        private set
    var currentLyric by mutableStateOf("")
        private set
    var nextLyric by mutableStateOf("")
        private set
    var backgroundPlayback by mutableStateOf(Hawk.get<Boolean>("mobile_bg_play", false))
        private set
    var sleepMinutes by mutableIntStateOf(0)
        private set
    var skipIntro by mutableIntStateOf(0)
        private set
    var skipOutro by mutableIntStateOf(0)
        private set
    var repeat by mutableStateOf(RepeatMode.Order)
        private set
    var longPressSpeed by mutableFloatStateOf(PlaybackPrefs.longPressSpeed)
        private set
    var boostActive by mutableStateOf(false)
        private set
    var osdTime by mutableStateOf(Hawk.get<Boolean>("mobile_osd_time", true))
        private set
    var osdSpeed by mutableStateOf(Hawk.get<Boolean>("mobile_osd_speed", true))
        private set
    var osdProgress by mutableStateOf(Hawk.get<Boolean>("mobile_osd_progress", true))
        private set
    var osdTitle by mutableStateOf(Hawk.get<Boolean>("mobile_osd_title", true))
        private set
    var osdFontSize by mutableIntStateOf(Hawk.get<Int>("mobile_osd_font", 12))
        private set
    /** 0 总是显示，1 仅非全屏，2 总是隐藏 */
    var bottomProgress by mutableIntStateOf(Hawk.get<Int>("mobile_btm_progress", 0))
        private set
    private var sleepTask: Runnable = Runnable { }
    private var introApplied = false
    private var outroStopped = false

    /** 播完一集，交给页面决定下一集 */
    var onCompleted: (() -> Unit)? = null

    /** The detail owner can renew the current episode through playerContent. */
    var onRefreshLive: ((PlayRequest) -> Boolean)? = null

    /** 400ms 播放心跳透出，驱动 DetailViewModel 执行 L1 预加载 / L2 预缓存 / L3 无缝入队。 */
    var onPreloadTick: ((PreloadProgressSnapshot) -> Unit)? = null

    /** L3 无缝衔播已由 Media3 原地切入下一集，通知详情页同步选中态、历史和缓存释放。 */
    var onSeamlessAdopted: ((String) -> Unit)? = null

    /** 预加载或无缝衔播的集在起播前失败时，通知详情页静默清缓存并实时重解析兜底。 */
    var onRecoverPreload: ((PlayRequest) -> Boolean)? = null

    /** 本集尚在正常播放时，队列里的下一集后台预读出错：只作废预载并清缓存，不提前切集。 */
    var onAbortQueuedPreload: ((PlayRequest) -> Unit)? = null

    /** 集成功进入 PREPARED 后回调，用于清零线路预载退避计数。 */
    var onEpisodePlaybackReady: (() -> Unit)? = null

    /** 获取当前下一集预载实时状态，供「播放信息」展示。 */
    var preloadStatusProvider: (() -> String)? = null

    /**
     * spider 的弹幕匹配是异步的：匹配完成后通过
     * /action?do=refresh&type=danmaku 发事件通知壳子用新地址重新加载。
     */
    @Subscribe(threadMode = ThreadMode.MAIN)
    fun onRefreshEvent(event: RefreshEvent) {
        if (event.type != RefreshEvent.TYPE_DANMU_REFRESH) return
        val path = event.obj as? String ?: return
        val req = request ?: return
        if (path.isBlank()) return
        loadDanmaku(
            danmu = path,
            title = req.title.substringBefore(" · ").trim(),
            episode = req.title.substringAfter(" · ", "").trim(),
        )
    }

    private var request: PlayRequest? = null
    private var resumePosition = 0L
    private data class LyricLine(val at: Long, val text: String)
    private var lyricLines: List<LyricLine> = emptyList()

    var onHistoryProgress: ((media: PlayRequest, position: Long, duration: Long) -> Unit)? = null
    private var mediaRequest: PlayRequest? = null
    private var history: PlaybackHistory.Session? = null

    private fun progressKey(request: PlayRequest): String {
        val entry = request.historyEntry
        val identity = if (entry == null) request.url else listOf(
            entry.sourceKey, entry.id, entry.playFlag, entry.watchedEpisodeName, entry.playIndex
        ).joinToString("\u0000")
        return "vod-progress:" + "${request.historyApi}\u0000$identity".encodeUtf8().sha256().hex()
    }

    private val progress = object : ProgressManager() {
        override fun saveProgress(url: String, progress: Long) {
            // Live playback has no ProgressManager. The previous VOD can still
            // save here while play() switches this.request to the next stream.
            val media = mediaRequest ?: return
            if (url != progressKey(media)) return
            CacheManager.save(url, progress)
            history?.save(progress, duration)
            if (duration > 0) onHistoryProgress?.invoke(media, progress.coerceAtLeast(0L), duration)
        }

        override fun getSavedProgress(url: String): Long {
            // 设置里关掉「记忆播放进度」：每次从头播，进度照常保存
            if (request?.isLive == true || !PlaybackPrefs.resumeProgress) return 0L
            if (resumePosition > 0) return resumePosition
            val cache = CacheManager.getCache(url)
            return when (cache) {
                is Long -> cache
                is String -> cache.toLongOrNull() ?: 0L
                else -> 0L
            }
        }
    }

    /** 耳机拔出 / 蓝牙断开：外放之前先停住 */
    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (PlaybackPrefs.noisyPause && videoView.isPlaying) {
                pause()
                message = "耳机已断开，已暂停"
            }
        }
    }

    /** 本次起播使用的渲染方式：设置页改了，下次起播才换 */
    private var activeRender = PlaybackPrefs.render

    /** 当前流量是否计费（移动数据），同一会话只提示一次 */
    private var meteredHinted = false

    init {
        WatchTimeStore.initialize(appContext)
        EventBus.getDefault().register(this)
        host.setBackgroundColor(android.graphics.Color.BLACK)
        host.addView(videoView, FrameLayout.LayoutParams(-1, -1))
        danmakuView.isClickable = false
        danmakuView.isFocusable = false
        host.addView(danmakuView, FrameLayout.LayoutParams(-1, -1))
        subtitleView.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        subtitleView.setPadding(48, 0, 48, 72)
        subtitleView.setTextSize(subtitleSize.toFloat())
        subtitleView.visibility = View.GONE
        subtitleView.isClickable = false
        host.addView(
            subtitleView,
            FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL),
        )
        exoSubtitleView.visibility = View.GONE
        host.addView(exoSubtitleView, FrameLayout.LayoutParams(-1, -1))
        // 外挂字幕的留白按画面高度算：转屏、进出全屏后重新算一次
        host.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) layoutExternalSubtitle()
        }
        exoSubtitleView.setSubtitleSize(subtitleSize)
        applySubtitleOffset(subtitleOffsetPercent, persist = false)
        applySubtitleColor(subtitleColor)
        exoSubtitleView.setSubtitleStyle(subtitleColorValue, subtitleStroke)
        val danmuListener = DanmuStateListener { has -> hasDanmaku = has }
        danmuController = if (danmakuView is FrameDanmakuView) {
            danmakuView.setStatsEnabled(
                (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
            )
            FrameDanmuController(videoView, danmuListener, danmakuView)
        } else {
            DanmuLoadController(videoView, danmuListener, danmakuView as MobileDanmakuView)
        }
        videoView.setProgressManager(progress)
        videoView.setScreenScaleType(scale)
        videoView.addOnStateChangeListener(object : VideoView.OnStateChangeListener {
            override fun onPlayerStateChanged(playerState: Int) = Unit

            override fun onPlayStateChanged(state: Int) {
                // Settle the previous state before completion can start the next episode.
                updateWatchTime(playing = shouldCountWatchTime(state))
                playState = state
                // 本地代理冷启动时首包可能失败一次，播放器随后自己就播起来了；别把错误留在画面上
                if (state != VideoView.STATE_ERROR && message == PLAYBACK_ERROR_HINT) message = ""
                // doikki 的 Exo 封装在 seek 完成后只发 BUFFERED 不再发 PLAYING，
                // 这里用底层真实状态兜底，否则拖动快进后播放按钮会永远停在暂停
                playing = state == VideoView.STATE_PLAYING ||
                    (state == VideoView.STATE_BUFFERED && videoView.isPlaying)
                if (playing) history?.start()
                when (state) {
                    VideoView.STATE_PREPARED -> {
                        preloadPreparedOnce = true
                        onEpisodePlaybackReady?.invoke()
                        applyPlaybackSpeed()
                        duration = videoView.duration.coerceAtLeast(0L)
                        syncVideoSize()
                        bindSubtitle()
                        attachSeamlessListener()
                        danmuController?.startIfReady()
                        if (resumePosition > 0 && request?.isLive != true && videoView.isSeekable) {
                            seekPlayerTo(resumePosition)
                        }
                        resumePosition = 0
                    }
                    VideoView.STATE_ERROR -> {
                        val activeReq = request
                        if (activeReq != null && activeReq.fromPreload && !preloadPreparedOnce && !preloadRecoveryAttempted) {
                            preloadRecoveryAttempted = true
                            message = ""
                            main.removeCallbacks(errorWatchdog)
                            if (onRecoverPreload?.invoke(activeReq) == true) {
                                return
                            }
                        }
                        // 本地代理/分片首包偶尔失败一次，播放器自己会重试成功；
                        // 先不弹提示，等一会儿确认还是播不起来再报
                        message = ""
                        main.removeCallbacks(errorWatchdog)
                        main.postDelayed(errorWatchdog, 1500L)
                    }
                    VideoView.STATE_PLAYBACK_COMPLETED -> when {
                        request?.isLive == true -> {
                            // A live connection ending is not the end of an episode/quality.
                            if (!liveRecoveryAttempted) {
                                liveRecoveryAttempted = true
                                if (!refreshLivePlayback()) message = PLAYBACK_ERROR_HINT
                            } else message = PLAYBACK_ERROR_HINT
                        }
                        repeat == RepeatMode.One -> videoView.replay(true)
                        PlaybackPrefs.autoNext -> onCompleted?.invoke()
                        else -> message = "播放完毕"
                    }
                }
                // 预置画面：doikki 的 pause 只有真在播时才吃，没吃住就等下一次
                if (pauseOnPrepared && videoView.isPlaying) finishPrime()
                // 每次状态变化都推进一次弹幕加载。check() 若发生在起播前
                // （切集/搜索/自动匹配都是），pendingPrepare 要等到真正播放才开始，
                // 这里不补刀的话弹幕永远出不来
                danmuController?.startIfReady()
                // ticker 只要会话还活着就一直跑，任何状态失同步 400ms 内自愈
                main.removeCallbacks(ticker)
                val alive = state != VideoView.STATE_IDLE &&
                    state != VideoView.STATE_ERROR &&
                    state != VideoView.STATE_PLAYBACK_COMPLETED
                if (alive) main.post(ticker)
            }
        })
        ContextCompat.registerReceiver(
            appContext,
            noisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    /** 快进快退步长，毫秒（设置 → 播放设置） */
    val seekStepMs: Long get() = PlaybackPrefs.seekStep * 1000L

    fun skipBack() = skip(-seekStepMs)

    fun skipForward() = skip(seekStepMs)

    /** 换集/换片时 +1（重载、切画质、换内核不算），起播自动全屏按它判断「新的一次起播」 */
    var playToken by mutableIntStateOf(0)
        private set

    /** 起播：同一个 videoView 反复换地址，不新建实例 */
    fun play(request: PlayRequest) {
        val capability = if (engine == 1) "ijk" else "media3"
        if (!com.github.tvbox.osc.mobile.bootstrap.CapabilityBootstrap.hasCapability(capability)) {
            message = "尚未安装 ${if (engine == 1) "IJK" else "Exo"} 插件，请到设置的插件管理中自行安装。"
            Toast.makeText(appContext, message, Toast.LENGTH_LONG).show()
            return
        }
        updateWatchTime(playing = false, flush = true)
        clearSubtitleOutput()
        discChapters = emptyList()
        discEditions = emptyList()
        val previous = this.request
        val continuingLiveRecovery = pendingLiveRefresh?.title == request.title
        pendingLiveRefresh = null
        if (!continuingLiveRecovery) liveRecoveryAttempted = false
        preloadRecoveryAttempted = false
        preloadPreparedOnce = false
        lastPreloadHitSummary = request.preloadHitSummary
        episodeWatchedMs = 0L
        lastWatchTickElapsedMs = 0L
        queuedSeamlessToken = null
        queuedSeamlessRequest = null
        adoptedSeamlessToken = null
        resetSegments()
        manualSeekPosition = -1L
        segmentResumeAt = if (!request.isLive && PlaybackPrefs.resumeProgress) {
            request.startPositionMs.coerceAtLeast(0L)
        } else 0L
        this.request = request
        parseFrom = request.parseFrom.trim()
        canReparse = request.origin != null
        if (request.autoplay && previous?.title != request.title) playToken++
        pauseOnPrepared = !request.autoplay
        title = request.title
        mediaPoster = request.poster.trim()
        singer = request.singer.trim()
        lyricLines = parseLrc(request.lrc)
        currentLyric = ""
        nextLyric = lyricLines.firstOrNull()?.text.orEmpty()
        audioModeOverridden = false
        audioOnly = request.audioOnly || isAudioUrl(request.url)
        applyAudioOnlyView()
        message = ""
        if (parseFrom.isNotBlank()) toast("解析来自：$parseFrom")
        main.removeCallbacks(errorWatchdog)
        // 续播定位（历史/收藏点进来）：Room 记录的 playPosition 作为起播位置。
        // 尊重「记忆播放进度」开关；与 doikki 的 URL 缓存 getSavedProgress 互相兜底，
        // PREPARED 时统一 seek（缓存丢了这个仍生效）。切画质分支会再覆盖成当前进度。
        resumePosition = if (!request.isLive && PlaybackPrefs.resumeProgress) {
            request.startPositionMs.coerceAtLeast(0L)
        } else {
            0L
        }
        // 切画质：同集只换地址，起播前记住进度，
        // STATE_PREPARED 后 seek 回去；换集时标题不同，自然不走这段。
        // 带续播定位（startPositionMs）时以续播为准，不被"当前进度"覆盖。
        if (!request.isLive && request.startPositionMs <= 0 && previous != null && previous.historyApi == request.historyApi &&
            previous.title == request.title && (request.historyEntry == null || progressKey(previous) == progressKey(request)) &&
            previous.url != request.url && videoView.currentPlayState != VideoView.STATE_IDLE
        ) {
            resumePosition = videoView.currentPosition
        }
        PlayerHelper.updateCfg(videoView)
        activeRender = PlaybackPrefs.render
        // 换成 SurfaceView 后左右翻转失效，状态也一起清掉
        if (!canMirror && mirrored) {
            mirrored = false
            applyFlip()
        }
        videoView.setEnableAudioFocus(PlaybackPrefs.audioFocus)
        hintMeteredNetwork(request.url)
        // 本地代理和 spider 的弹幕自动匹配（wexautodanmu → /media）都从
        // App.getVodInfo() 读当前片名/集数，必须在起播前注入
        runCatching {
            val info = com.github.tvbox.osc.bean.VodInfo()
            info.name = request.title.substringBefore(" · ").trim()
            val episodeName = request.title.substringAfter(" · ", "").trim()
            val series = com.github.tvbox.osc.bean.VodInfo.VodSeries()
            series.name = episodeName
            series.url = request.url
            series.selected = true
            info.pic = ""
            info.playFlag = "mobile"
            info.playIndex = 0
            info.seriesMap = LinkedHashMap()
            info.seriesMap["mobile"] = listOf(series)
            com.github.tvbox.osc.base.App.getInstance().setVodInfo(info)
        }
        val captured = request
        // doikki 的 start() 在已播放状态只会继续旧流，setUrl 不会触发重新 prepare；
        // 切集/换线路必须先释放回 IDLE，start() 才会走 startPlay() 用新地址起播
        if (videoView.currentPlayState != VideoView.STATE_IDLE) {
            releasePlayer()
        }
        videoView.setLive(request.isLive)
        videoView.setProgressManager(if (request.isLive) null else progress)
        videoView.setScreenScaleType(scale)
        mediaRequest = request
        history = PlaybackHistory.Session(request)
        videoView.setProgressKey(progressKey(request))
        android.util.Log.i("Tvbox-runtime", "echo-play-headers: " + request.headers)
        val playHeaders = HashMap(request.headers)
        if (!request.preloadCacheKey.isNullOrBlank() && engine != 1 && media3Available) {
            playHeaders[NextEpisodePrecacheBridge.HEADER_CACHE_KEY] = request.preloadCacheKey
        }
        videoView.setUrl(request.url, playHeaders)
        videoView.start()
        attachSeamlessListener()
        // start() 已创建视频层，按实际渲染方式选择弹幕绘制线程。
        (danmakuView as? FrameDanmakuView)?.setSurfaceMode(videoView.surfaceView != null)
        // release 之后画面层是新建的，纯音频状态要再套一次
        applyAudioOnlyView()
        // 只预置画面：静音起播再暂停，避免抓首帧时出声
        if (pauseOnPrepared) videoView.setMute(true)
        // 只预置画面：缓冲期 pause 会被忽略，按拍轮询到真压住为止（最多约 5 秒）
        if (pauseOnPrepared) primePause(0)
        // spider 的 wexautodanmu 匹配依赖 title/episode 上下文，分别使用片名和集名，
        // 必须分开传，episode 传空会导致接口匹配拿不到剧名集数而返回空
        loadDanmaku(
            danmu = request.danmaku,
            title = request.title.substringBefore(" · ").trim(),
            episode = request.title.substringAfter(" · ", "").trim(),
            onFailed = {
                // 接口推送的弹幕加载失败（空结果/0 条）→ 回退自动匹配
                if (this@PlayerSession.request === captured) autoMatchDanmaku(captured, fromFallback = true)
            },
            onLoaded = { count ->
                if (request.danmaku.isNotBlank() && this@PlayerSession.request === captured) {
                    showLoadedToast(count, autoLoad = true)
                }
            },
        )
        autoMatchDanmaku(request)
        // 起播后补发 node 源挂起的弹幕推送（推送早于播放器就绪时留在服务端）
        com.github.tvbox.osc.mobile.node.NodeJsSpiderService.dispatchPendingDanmuPushIfAny()
        danmakuOn = DanmuHelper.isOpen()
        introApplied = false
        outroStopped = false
        val key = skipKey(request.title)
        skipIntro = Hawk.get<Int>("mobile_skip_intro_$key", 0)
        skipOutro = Hawk.get<Int>("mobile_skip_outro_$key", 0)
        if (skipIntro == 0 && skipOutro == 0) {
            // 旧版按「剧名 · 集名」存
            val episodeKey = request.title.ifBlank { request.url }
            skipIntro = Hawk.get<Int>("mobile_skip_intro_$episodeKey", 0)
            skipOutro = Hawk.get<Int>("mobile_skip_outro_$episodeKey", 0)
        }
        repeat = runCatching {
            RepeatMode.valueOf(Hawk.get<String>("mobile_play_repeat", RepeatMode.Order.name))
        }.getOrDefault(RepeatMode.Order)
        main.removeCallbacks(ticker)
        main.post(ticker)
    }

    /**
     * 弹幕加载统一入口：
     * 地址是 ws:// / danmaku: 前缀 → 走 WS 实时弹幕连接；
     * 其余照旧 check→Parser 拉取解析。切集/换线路时旧连接在这里统一断开。
     */
    private fun loadDanmaku(
        danmu: String,
        title: String,
        episode: String,
        onFailed: (() -> Unit)? = null,
        onLoaded: ((Int) -> Unit)? = null,
    ) {
        val shifted = applyDanmakuOffset(danmu)
        val controller = danmuController
        if (controller == null) {
            onFailed?.invoke()
            return
        }
        if (DanmuLoadController.isWsDanmakuUrl(shifted)) {
            // 先 check（进 live 模式：挂上 hasDanmaku、清掉旧弹幕层、不触发解析）
            controller.check(shifted, title, episode, null)
            connectWsDanmaku(shifted)
            return
        }
        wsDanmaku?.close()
        val callback = if (onFailed != null || onLoaded != null) {
            object : DanmuLoadController.LoadCallback {
                override fun onFailed() {
                    onFailed?.invoke()
                }

                override fun onLoaded(count: Int) {
                    onLoaded?.invoke(count)
                }
            }
        } else null
        controller.check(shifted, title, episode, callback)
    }

    /** 移动数据起播提醒：每个播放会话只提示一次，本地/局域网地址不算 */
    private fun hintMeteredNetwork(url: String) {
        if (meteredHinted || !PlaybackPrefs.cellularHint) return
        val lower = url.lowercase()
        if (!lower.startsWith("http") || lower.contains("://127.0.0.1") || lower.contains("://localhost")) return
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        if (!cm.isActiveNetworkMetered) return
        meteredHinted = true
        Toast.makeText(appContext, "正在使用移动数据播放，注意流量消耗", Toast.LENGTH_SHORT).show()
    }

    /** 小窗里弹幕挤成一团，按设置收起；字幕保留。显隐归弹幕开关管，这里只动透明度 */
    fun onPipModeChanged(inPip: Boolean) {
        val hide = inPip && PlaybackPrefs.pipHideDanmaku
        // 逐帧引擎收起绘制层，同时保留弹幕内容和时钟。
        val frame = danmakuView as? FrameDanmakuView
        if (frame != null) frame.setSuppressed(hide) else danmakuView.alpha = if (hide) 0f else 1f
    }

    /** 预置画面：播起来再压住，停在首帧；seek 一拍确保解码器出过一帧 */
    private fun finishPrime() {
        videoView.pause()
        if (videoView.isPlaying) return
        pauseOnPrepared = false
        seekPlayerTo(videoView.currentPosition.coerceAtLeast(1L))
    }

    /** 预置画面：反复试到真的暂停住（缓冲期 pause 会被 doikki 忽略） */
    private fun primePause(attempt: Int) {
        if (!pauseOnPrepared) return
        if (attempt > 40) {
            pauseOnPrepared = false
            return
        }
        main.postDelayed({
            if (!pauseOnPrepared) return@postDelayed
            if (videoView.isPlaying) finishPrime()
            if (pauseOnPrepared) primePause(attempt + 1)
        }, 300)
    }

    /** 起连 WS 实时弹幕；每条消息解码后立即推入弹幕层 */
    private fun connectWsDanmaku(url: String) {
        val context = appContext
        if (wsDanmaku == null) {
            wsDanmaku = WsDanmakuService(
                context = context,
                onDanmaku = { content, mode, color, fontSize ->
                    danmuController?.addLiveDanmaku(content, mode, color, fontSize)
                },
                isActive = { danmuController != null },
            )
        }
        wsDanmaku?.connect(url)
        danmakuOn = DanmuHelper.isOpen()
    }

    fun togglePlay() {
        pauseOnPrepared = false
        videoView.setMute(muted)
        if (videoView.isPlaying) videoView.pause() else videoView.start()    }

    fun play() {
        pauseOnPrepared = false
        videoView.setMute(muted)
        if (!videoView.isPlaying) videoView.start()
    }

    fun pause() {
        pauseOnPrepared = false
        if (videoView.isPlaying) videoView.pause()
    }

    /** 切到后台（且没开后台播放、没进小窗）时暂停，回前台接着播 */
    private var pausedByBackground = false

    fun onBackground() {
        // Background audio and picture-in-picture keep counting while actually playing.
        updateWatchTime(flush = true)
        if (backgroundPlayback || !videoView.isPlaying) return
        pausedByBackground = true
        pause()
    }

    fun onForeground() {
        if (!pausedByBackground) return
        pausedByBackground = false
        play()
    }

    fun toggleBackgroundPlayback() {
        updateBackgroundPlayback(!backgroundPlayback)
    }

    fun updateBackgroundPlayback(enabled: Boolean) {
        backgroundPlayback = enabled
        PlaybackPrefs.backgroundPlay = enabled
        if (!enabled) BackgroundPlaybackService.disable(appContext, this)
    }

    internal var segments by mutableStateOf(emptyList<Segment>())
        private set
    internal var undoPosition by mutableStateOf<Long?>(null)
        private set
    private var segmentJob: kotlinx.coroutines.Job? = null
    private var segmentDuration = 0L
    private var segmentLoaded = false
    private var segmentRetryAt = 0L
    private var manualSeekPosition = -1L
    private var segmentResumeAt = 0L
    internal var dismissedSegment by mutableStateOf<Segment?>(null)
        private set
    internal var undoSegment by mutableStateOf<Segment?>(null)
        private set
    private var undoUntil = 0L
    private val suppressed = androidx.compose.runtime.mutableStateListOf<Segment>()

    private fun resetSegments() {
        segmentJob?.cancel()
        segmentJob = null
        segmentDuration = 0
        segmentLoaded = false
        segmentRetryAt = 0
        segments = emptyList()
        suppressed.clear()
        undoPosition = null
        dismissedSegment = null
        undoSegment = null
    }

    private fun syncSegments() {
        val media = request?.segmentMedia ?: return
        if (request?.isLive == true || request?.audioOnly == true || duration <= 0) {
            return
        }
        if (!media.enabled()) {
            if (segmentJob != null) resetSegments()
            return
        }
        val now = android.os.SystemClock.elapsedRealtime()
        val stale = kotlin.math.abs(segmentDuration - duration) > 2000
        if (segmentJob?.isActive == true || (segmentLoaded && !stale) || now < segmentRetryAt) {
            if (now >= undoUntil) undoPosition = null
            dismissedSegment?.let { if (position !in it.start until it.end) dismissedSegment = null }
            return
        }
        resetSegments()
        segmentDuration = duration
        val total = duration
        segmentJob = ioScope.launch(Dispatchers.Main) {
            try {
                val loaded = SegmentRepository.fetch(media, total)
                if (request?.segmentMedia === media && media.enabled()) {
                    segments = loaded
                    segmentLoaded = true
                    val resumeAt = segmentResumeAt.takeIf { it > 0 }
                    suppressed.addAll(loaded.filter { part ->
                        resumeAt?.let { it > part.start + 2500 && it < part.end } == true ||
                            manualSeekPosition.takeIf { it >= 0 }?.let { it in part.start until part.end } == true
                    })
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                segments = emptyList()
                segmentLoaded = false
                segmentDuration = 0L
                segmentRetryAt = android.os.SystemClock.elapsedRealtime() + 15_000L
            }
        }
        if (now >= undoUntil) undoPosition = null
        dismissedSegment?.let { if (position !in it.start until it.end) dismissedSegment = null }
    }

    internal fun canCountDown(part: Segment) = part.auto && part !in suppressed &&
        (part.kind != "next" || (PlaybackPrefs.autoNext && repeat != RepeatMode.One))

    internal fun dismissSegment(part: Segment) {
        if (part !in suppressed) suppressed.add(part)
        dismissedSegment = part
    }

    internal fun handleSegment(part: Segment, next: () -> Unit, automatic: Boolean = false) {
        val now = videoView.currentPosition
        if (part !in visibleSegments || part == dismissedSegment || now !in part.start until part.end ||
            request?.segmentMedia?.enabled() != true || !videoView.isSeekable) return
        if (automatic && (!canCountDown(part) || !videoView.isPlaying || part.end - now < 500)) return
        dismissSegment(part)
        if (part.kind == "next") {
            segments = segments - part
            next()
        } else {
            seekPlayerTo(part.end)
            position = part.end
            if (automatic) {
                undoSegment = part
                undoPosition = now
                undoUntil = android.os.SystemClock.elapsedRealtime() + 5000
            }
        }
    }

    fun seekTo(ms: Long) {
        if (request?.isLive == true || !videoView.isSeekable) return
        // 时长还没拿到时不要钳位，否则会被压回 0
        val target = if (duration > 0) ms.coerceIn(0L, duration) else ms
        manualSeekPosition = target
        undoPosition = null
        dismissedSegment = null
        suppressed.addAll(segments.filter { it !in suppressed && target in it.start until it.end })
        seekPlayerTo(target)
        position = target
    }

    fun skip(ms: Long) = seekTo(videoView.currentPosition + ms)

    fun updateSpeed(value: Float) {
        speed = value
        Hawk.put(HawkConfig.PLAY_SPEED, value)
        applyPlaybackSpeed()
    }

    private fun applyPlaybackSpeed() {
        videoView.setSpeed(if (boostActive) longPressSpeed else speed)
    }

    /** 画面比例走 doikki 的 scale 类型 */
    fun updateScale(type: Int) {
        scale = type
        Hawk.put(HawkConfig.PLAY_SCALE, type)
        videoView.setScreenScaleType(type)
        syncVideoSize()
    }

    /**
     * 换播放内核：core 的 updateCfg 只能在新起播时生效，
     * 所以记下进度，换完回到原位置。
     */
    fun updateEngine(type: Int) {
        if (type == engine) return
        engine = type
        Hawk.put(HawkConfig.PLAY_TYPE, type)
        val current = request ?: return
        val position = videoView.currentPosition.coerceAtLeast(0L)
        liveRecoveryAttempted = false
        if (refreshLivePlayback()) return
        releasePlayer()
        play(current.copy(startPositionMs = if (current.isLive) 0L else position))
    }

    fun toggleMute() {
        muted = !muted
        videoView.setMute(muted)
    }

    fun tracks(kind: TrackKind): List<TrackInfoBean> {
        val player = videoView.mediaPlayer ?: return emptyList()
        val info = when {
            ijkAvailable && player is IjkMediaPlayer -> player.trackInfo
            media3Available && player is ExoPlayer -> player.trackInfo
            else -> null
        } ?: return emptyList()
        return when (kind) {
            TrackKind.Audio -> info.audio
            TrackKind.Video -> info.video
            TrackKind.Subtitle -> info.subtitle
        }
    }

    /** 切轨道：ijk 切完会跳几秒，所以记进度再补一次 seek */
    fun selectTrack(kind: TrackKind, bean: TrackInfoBean) {
        val player = videoView.mediaPlayer ?: return
        val at = videoView.currentPosition
        val wasPlaying = videoView.isPlaying
        val key = MD5.string2MD5(request?.url.orEmpty())
        updateWatchTime(playing = false)
        player.pause()
        when {
            ijkAvailable && player is IjkMediaPlayer -> player.setTrack(bean.trackId, key)
            media3Available && player is ExoPlayer -> player.setTrack(bean, key)
        }
        if (kind == TrackKind.Subtitle) {
            externalSubtitleUrl = ""
            externalSubtitleLabel = ""
            subtitleView.reset()
            subtitleOn = true
            updateSubtitleVisibility()
        }
        main.postDelayed({
            updateWatchTime(playing = false)
            if (videoView.mediaPlayer !== player) return@postDelayed
            player.seekTo(at)
            if (wasPlaying) player.start()
        }, 200)
    }

    /** 字幕开关：内挂只切显示，外挂字幕走 SimpleSubtitleView */
    fun showSubtitle(show: Boolean) {
        subtitleOn = show
        updateSubtitleVisibility()
        if (show && externalSubtitleUrl.isBlank()) {
            val internal = tracks(TrackKind.Subtitle)
            if (internal.isNotEmpty() && !beanSelected(internal)) {
                selectTrack(TrackKind.Subtitle, internal.first())
            }
        }
    }

    fun setSubtitleTextSize(size: Int) = setSubtitleTextSize(size, persist = true)

    fun setSubtitleTextSize(size: Int, persist: Boolean) {
        subtitleSize = size.coerceIn(12, 72)
        subtitleView.setTextSize(subtitleSize.toFloat())
        exoSubtitleView.setSubtitleSize(subtitleSize)
        if (persist) Hawk.put("mobile_sub_text_size", subtitleSize)
    }

    /**
     * 字幕位置，0 低 / 1 中 / 2 高。内挂字幕（Exo）和外挂字幕（SimpleSubtitleView）用同一组比例，
     * 都按画面高度算：以前外挂字幕写的是固定像素（72 / 160 / 280），竖屏小窗里「高」会跑到画面中间以上，
     * 内挂字幕的比例又填反了，两种字幕同一档位置差得很远。
     */
    fun applySubtitlePosition(level: Int) {
        subtitlePosition = level.coerceIn(0, 2)
        Hawk.put("mobile_sub_pos", subtitlePosition)
        applySubtitleOffset((subtitleLift(subtitlePosition) * 100).toInt())
    }

    /** Relative to the original cue position; legacy low/middle/high map to 0/10/20%. */
    fun applySubtitleOffset(percent: Int, persist: Boolean = true) {
        subtitleOffsetPercent = percent.coerceIn(0, 60)
        if (persist) Hawk.put("mobile_sub_offset_percent", subtitleOffsetPercent)
        layoutExternalSubtitle()
        exoSubtitleView.setSubtitleOffset(subtitleOffsetPercent)
    }

    private fun layoutExternalSubtitle() {
        val height = host.height.takeIf { it > 0 } ?: return subtitleView.setPadding(48, 0, 48, 72)
        val bottom = (height * (SubtitleBaseGap + subtitleOffsetPercent / 100f)).toInt()
        if (subtitleView.paddingBottom != bottom) subtitleView.setPadding(48, 0, 48, bottom)
    }

    /** 字幕颜色，0 白 / 1 黄 / 2 粉 */
    fun applySubtitleColor(style: Int) {
        subtitleColor = style.coerceIn(0, 2)
        Hawk.put("mobile_sub_color", subtitleColor)
        val color = when (subtitleColor) {
            1 -> android.graphics.Color.parseColor("#FFE873")
            2 -> android.graphics.Color.parseColor("#FFB6C1")
            else -> android.graphics.Color.WHITE
        }
        subtitleView.setTextColor(color)
        subtitleColorValue = color
        exoSubtitleView.setSubtitleStyle(color, subtitleStroke)
    }

    /** 字幕描边（用阴影近似） */
    fun toggleSubtitleStroke() {
        subtitleStroke = !subtitleStroke
        Hawk.put("mobile_sub_stroke", subtitleStroke)
        exoSubtitleView.setSubtitleStyle(subtitleColorValue, subtitleStroke)
        if (subtitleStroke) {
            subtitleView.setShadowLayer(3f, 0f, 0f, android.graphics.Color.BLACK)
        } else {
            subtitleView.setShadowLayer(0f, 0f, 0f, android.graphics.Color.TRANSPARENT)
        }
    }

    /** 请求头，播放地址页展示用 */
    fun requestHeaders(): List<Pair<String, String>> =
        request?.headers?.map { it.key to it.value }.orEmpty()

    /** 投屏用的当前视频（地址 + 标题 + 请求头 + 进度） */
    fun castVideo(): com.github.tvbox.osc.dlna.CastVideo? {
        val req = request ?: return null
        if (req.url.isBlank()) return null
        return com.github.tvbox.osc.dlna.CastVideo(
            req.url,
            req.title,
            HashMap(req.headers),
            videoView.currentPosition,
        )
    }

    /** 字幕时间轴偏移，正数延后 */
    fun shiftSubtitle(deltaMs: Long) = applySubtitleDelay(subtitleDelay + deltaMs)

    /** 直接设置字幕时间轴偏移（毫秒，正数延后）；在线字幕挂载/恢复记忆时用 */
    fun applySubtitleDelay(delayMs: Long) {
        subtitleDelay = delayMs.coerceIn(-10_000L, 10_000L)
        subtitleView.setSubtitleDelay(subtitleDelay.toInt())
        videoView.mediaPlayer.installedExo()?.setInternalSubtitleDelay(subtitleDelay.toInt())
    }

    fun cycleDanmakuLines() {
        val next = if (DanmuHelper.getMaxLine() >= 6) 1 else DanmuHelper.getMaxLine() + 1
        DanmuHelper.setMaxLine(next)
        danmakuLines = next
        danmuController?.applySettings(false)
    }

    fun cycleDanmakuScale() {
        val steps = listOf(0.6f, 0.8f, 1f, 1.2f, 1.5f, 1.8f)
        val next = steps.firstOrNull { it > DanmuHelper.getSizeScale() + 0.01f } ?: steps.first()
        DanmuHelper.setSizeScale(next)
        danmakuScale = next
        danmuController?.applySettings(false)
    }

    fun cycleDanmakuSpeed() {
        val steps = listOf(1f, 1.25f, 1.5f, 1.75f, 2f, 0.75f)
        val next = steps.firstOrNull { it > DanmuHelper.getSpeed() + 0.01f } ?: steps.first()
        DanmuHelper.setSpeed(next)
        danmakuSpeed = next
        danmuController?.applySettings(false)
    }

    /** 外部改完 DanmuHelper 后实时应用到引擎（不重载弹幕） */
    fun refreshDanmakuSettings() {
        danmakuLines = DanmuHelper.getMaxLine()
        danmakuScale = DanmuHelper.getSizeScale()
        danmakuSpeed = DanmuHelper.getSpeed()
        danmakuAlpha = DanmuHelper.getAlpha()
        danmakuStroke = DanmuHelper.getStroke()
        danmakuMargin = DanmuHelper.getMargin()
        danmuController?.applySettings(false)
    }

    /** 配色/色池/字体/描边样式改动后调用：屏幕上的弹幕即时重画，不重载 */
    fun refreshDanmakuStyle() {
        danmuController?.applyStyleSettings()
    }

    /**
     * 弹幕设置滑条拖动中的实时预览：参数直推引擎，不落盘、不重载。
     * margin 面板里没有滑条，保持当前值。
     */
    fun previewDanmakuSettings(lines: Int, scale: Float, speed: Float, alpha: Float, stroke: Int) {
        danmuController?.applyLiveSettings(lines, speed, alpha, scale, stroke, DanmuHelper.getMargin())
        danmakuLines = lines
        danmakuScale = scale
        danmakuSpeed = speed
        danmakuAlpha = alpha
        danmakuStroke = stroke
    }

    /** 松手提交：这才写 Hawk 持久化；引擎值已实时生效，无需再应用 */
    fun commitDanmakuSettings(lines: Int, scale: Float, speed: Float, alpha: Float, stroke: Int) {
        DanmuHelper.setMaxLine(lines)
        DanmuHelper.setSizeScale(scale)
        DanmuHelper.setSpeed(speed)
        DanmuHelper.setAlpha(alpha)
        DanmuHelper.setStroke(stroke)
        danmakuLines = lines
        danmakuScale = scale
        danmakuSpeed = speed
        danmakuAlpha = alpha
        danmakuStroke = stroke
    }

    fun cycleDanmakuStroke() {
        val steps = listOf(0, 2, 3, 5, 7)
        val next = steps.firstOrNull { it > DanmuHelper.getStroke() } ?: steps.first()
        DanmuHelper.setStroke(next)
        danmakuStroke = next
        danmuController?.applySettings(false)
    }

    fun cycleDanmakuMargin() {
        val steps = listOf(0, 8, 16, 24, 32)
        val next = steps.firstOrNull { it > DanmuHelper.getMargin() } ?: steps.first()
        DanmuHelper.setMargin(next)
        danmakuMargin = next
        danmuController?.applySettings(false)
    }

    fun cycleDanmakuAlpha() {
        val steps = listOf(0.3f, 0.5f, 0.7f, 0.9f, 1f)
        val next = steps.firstOrNull { it > DanmuHelper.getAlpha() + 0.01f } ?: steps.first()
        DanmuHelper.setAlpha(next)
        danmakuAlpha = next
        danmuController?.applySettings(false)
    }

    fun toggleDanmaku(): Boolean {
        // 还没起播时控制器是空的，只翻开关，下次起播按它加载
        val on = danmuController?.toggle() ?: !DanmuHelper.isOpen()
        danmakuOn = on
        DanmuHelper.setOpen(on)
        return on
    }

    /** 当前集名，弹幕搜索带上去匹配更准 */
    var episodeTitle by mutableStateOf("")
        private set

    fun updateEpisodeTitle(name: String) {
        episodeTitle = name
    }

    /** 当前用的弹幕接口，面板里展示 */
    fun danmakuApiLabel(): String {
        val custom = com.github.tvbox.osc.api.DanmakuApi.getDisplayApiUrl()
        return if (custom.isBlank()) "未配置" else custom
    }

    /** LogVar 接口按集号查：集名先归一成数字，「01-4K」才不会变成 14 */
    private fun episodeQuery(name: String): String {
        val text = name.trim()
        return com.github.tvbox.osc.mobile.data.EpisodeNumber.parse(text)?.toString() ?: text
    }

    /** 搜弹幕，结果和错误都交给 UI */
    fun searchDanmaku(
        name: String,
        episode: String,
        onResult: (List<DanmuSearchResult>, String) -> Unit,
    ) {
        val keyword = name.trim()
        if (keyword.isEmpty()) {
            onResult(emptyList(), "片名为空")
            return
        }
        DanmakuApi.searchList(keyword, episodeQuery(episode), object : DanmakuApi.SearchListCallback {
            override fun onSuccess(results: List<DanmuSearchResult>) = onResult(results, "")

            override fun onError(msg: String) {
                message = msg
                onResult(emptyList(), msg.ifBlank { "搜索失败" })
            }
        })
    }

    /** 选中一条搜索结果，下载并装载弹幕 */
    fun useDanmaku(result: DanmuSearchResult) {
        DanmakuApi.loadSearchResult(result, object : DanmakuApi.SearchResultCallback {
            override fun onSuccess(danmu: String) {
                request?.danmaku = danmu
                danmakuOn = true
                DanmuHelper.setOpen(true)
                loadDanmaku(
                    danmu = danmu,
                    title = title,
                    episode = "",
                    onLoaded = { count -> showLoadedToast(count) },
                )
            }

            override fun onError(msg: String) {
                message = msg
            }
        })
    }

    /**
     * 弹幕搜索面板：直接装载一整段弹幕 XML。
     * 记下原文，弹幕时延改变时在 XML 层平移时间再装载，不修改弹幕引擎。
     * 装载前先开弹幕，因为关闭弹幕时直接 check 不会解析。
     */
    fun loadDanmakuXml(xml: String) {
        if (xml.isBlank()) {
            message = "未找到有效弹幕"
            return
        }
        val danmakuWasOn = DanmuHelper.isOpen()
        request?.danmaku = xml
        danmakuOn = true
        DanmuHelper.setOpen(true)
        if (!danmakuWasOn) DanmakuToast.show(appContext, "已自动开启弹幕")
        loadDanmaku(
            danmu = xml,
            title = title,
            episode = "",
            onLoaded = { count -> showLoadedToast(count) },
        )
    }

    /**
     * node 接口推来的弹幕地址（danmuPush）。
     * 播放器还没起播时返回 false，让服务端保留挂起推送，等详情页起播后再补发。
     * 保存 t4DanmakuUrl、强制开弹幕、先提示「正在加载弹幕...」，装载完成按条数提示「已自动加载 N 条弹幕」。
     */
    fun applyPushedDanmaku(url: String): Boolean {
        if (url.isBlank()) return false
        val request = this.request ?: return false
        request.danmaku = url
        Hawk.put("t4_danmaku_url", url)
        danmakuOn = true
        DanmuHelper.setOpen(true)
        DanmakuToast.show(appContext, "正在加载弹幕...")
        loadDanmaku(
            danmu = url,
            title = title.substringBefore(" · ").trim(),
            episode = title.substringAfter(" · ", "").trim(),
            onLoaded = { count -> showLoadedToast(count, autoLoad = true) },
        )
        return true
    }

    /** 弹幕时延，毫秒；正值提前，负值延后 */
    var danmakuOffsetMs by mutableLongStateOf(Hawk.get<Long>("mobile_danmaku_offset", 0L))
        private set

    fun setDanmakuOffset(ms: Long) {
        danmakuOffsetMs = ms.coerceIn(-7_200_000L, 7_200_000L)
        Hawk.put("mobile_danmaku_offset", danmakuOffsetMs)
        request?.danmaku?.let { xml ->
            // WS 实时弹幕没有 XML 时间轴可平移，时延不适用
            if (xml.isNotBlank() && !xml.startsWith("http") && !DanmuLoadController.isWsDanmakuUrl(xml)) {
                danmuController?.check(applyDanmakuOffset(xml), title, "")
            }
        }
        message = if (danmakuOffsetMs == 0L) "弹幕时延已重置" else "弹幕时延：${formatDanmakuOffset(danmakuOffsetMs)}"
    }

    /** 正值提前 = 每条弹幕的出现时间往前挪 */
    private fun applyDanmakuOffset(xml: String): String {
        val offset = danmakuOffsetMs
        if (offset == 0L || !xml.contains("<d ")) return xml
        val shift = -offset / 1000.0
        return Regex("""<d p="([0-9.]+),""").replace(xml) { match ->
            val time = (match.groupValues[1].toDoubleOrNull() ?: 0.0).plus(shift).coerceAtLeast(0.0)
            """<d p="${"%.3f".format(time)},"""
        }
    }

    /** "提前 1分30秒" 一类的短标签，时延按钮和提示共用 */
    fun formatDanmakuOffset(ms: Long): String {
        if (ms == 0L) return "无"
        val ahead = ms > 0
        val total = (abs(ms) / 1000L)
        val minutes = total / 60
        val seconds = total % 60
        val label = buildString {
            if (minutes > 0) append("${minutes}分")
            if (seconds > 0 || minutes == 0L) append("${seconds}秒")
        }
        return if (ahead) "提前 $label" else "延后 $label"
    }

    /**
     * 接口没带弹幕时自动匹配：先走 node 源自带的 danmuSearchUrl，不受壳子自动匹配开关影响，没有再落到壳子的 LogVar 接口。
     * 全部落空提示「未找到匹配的弹幕」，同一集的相同提示去重。
     */
    private fun autoMatchDanmaku(request: PlayRequest, fromFallback: Boolean = false) {
        if (!fromFallback && request.danmaku.isNotBlank()) return
        val showName = request.title.substringBefore(" · ").trim()
        val episodeName = request.title.substringAfter(" · ", "").trim()
        if (showName.isBlank()) return
        // 集名可能都叫“正片”，用播放地址区分每一集，切集才会重新匹配
        val matchKey = request.url.ifBlank { request.title }
        if (autoMatchKey == matchKey) return
        autoMatchKey = matchKey
        android.util.Log.i("DanmakuAuto", "start title=${request.title} url=${request.url}")
        val captured = request
        val nodeSearch = com.github.tvbox.osc.mobile.node.NodeJsSpiderService.danmuSearchUrl()
        android.util.Log.i("DanmakuAuto", "node danmuSearchUrl=$nodeSearch")
        if (!nodeSearch.isNullOrBlank()) {
            ioScope.launch {
                val match = runCatching { NodeDanmakuApi.match(showName, episodeName) }.getOrNull()
                android.util.Log.i("DanmakuAuto", "node match=${match?.label ?: "null"}")
                if (match != null) {
                    main.post {
                        if (this@PlayerSession.request === captured) useAutoMatchedDanmaku(match.xml)
                    }
                    return@launch
                }
                main.post { if (this@PlayerSession.request === captured) autoMatchShellDanmaku(captured, matchKey) }
            }
            return
        }
        autoMatchShellDanmaku(captured, matchKey)
    }

    private fun autoMatchShellDanmaku(captured: PlayRequest, matchKey: String) {
        if (!DanmakuApi.canSearch()) return
        val showName = captured.title.substringBefore(" · ").trim()
        DanmakuApi.search(showName, episodeQuery(captured.title.substringAfter(" · ", "")), object : DanmakuApi.SearchCallback {
            override fun onFound(url: String) {
                // 还在播这一集才挂，防止快速切集后旧匹配回来
                if (this@PlayerSession.request !== captured) return
                useAutoMatchedDanmaku(url)
            }

            override fun onNotFound() = showAutoMatchToastOnce(matchKey, "未找到匹配的弹幕")
        })
    }

    /** 自动匹配到的弹幕（http 地址、xml 或 ws:// 均可，loadDanmaku 统一分流） */
    fun useAutoMatchedDanmaku(danmu: String) {
        if (danmu.isBlank()) return
        request?.danmaku = danmu
        // 自动匹配不硬开弹幕：用户关掉过就保持关（弹幕已备好，打开开关即可显示）
        danmakuOn = DanmuHelper.isOpen()
        loadDanmaku(
            danmu = danmu,
            title = title,
            episode = "",
            onFailed = { showAutoMatchToastOnce(autoMatchKey, "未找到有效弹幕") },
            onLoaded = { count -> showLoadedToast(count) },
        )
    }

    /** 自动匹配提示去重：同一集同一文案只弹一次 */
    private var lastAutoMatchToastKey: String? = null

    private fun showAutoMatchToastOnce(key: String?, message: String) {
        val text = message.trim()
        if (text.isEmpty()) return
        val toastKey = "$key::$text"
        if (lastAutoMatchToastKey == toastKey) return
        lastAutoMatchToastKey = toastKey
        android.util.Log.i("DanmakuToast", text)
        DanmakuToast.show(appContext, text)
    }

    /**
     * 弹幕加载成功提示：地址加载「已自动加载」，
     * 自动匹配/搜索选中「已加载」；0 条不提示。
     */
    private fun showLoadedToast(count: Int, autoLoad: Boolean = false) {
        if (count <= 0) return
        val text = if (autoLoad) "已自动加载 $count 条弹幕" else "已加载 $count 条弹幕"
        android.util.Log.i("DanmakuToast", text)
        DanmakuToast.show(appContext, text)
    }

    fun clearMessage() {
        message = ""
    }

    /**
     * 换剧时立刻停掉上一部的播放和弹幕。
     * 不停的话旧剧会一直播到新剧解析完成起播，用户会看到旧剧画面残留。
     */
    /** 判断某个 PlayRequest 是否已被本 PlayerSession 通过 L3 无缝衔播原地接管（避免重复 play）。 */
    fun isAdoptedSeamless(req: PlayRequest?): Boolean {
        val token = req?.adoptedSeamlessToken ?: return false
        return token == adoptedSeamlessToken
    }

    override fun queueSeamlessNext(
        token: String,
        request: PlayRequest,
        cacheKey: String?,
        cachedBytes: Long,
    ): Boolean {
        if (!media3Available || engine == 1) return false
        val exo = videoView.mediaPlayer.installedExo() ?: return false
        if (playState == VideoView.STATE_IDLE || playState == VideoView.STATE_ERROR || playState == VideoView.STATE_PREPARING) {
            return false
        }
        attachSeamlessListener()
        val pgs = request.subtitle.takeIf { isPgsSubtitle(it) }
        val queued = exo.queueNextMediaSource(token, request.url, request.headers, cacheKey, pgs)
        if (queued) {
            queuedSeamlessToken = token
            queuedSeamlessRequest = request
        }
        return queued
    }

    override fun clearSeamlessNext() {
        queuedSeamlessToken = null
        queuedSeamlessRequest = null
        videoView.mediaPlayer.installedExo()?.clearQueuedNextMediaSource()
    }

    private fun attachSeamlessListener() {
        val exo = videoView.mediaPlayer.installedExo() ?: return
        exo.setSeamlessTransitionListener(object : xyz.doikki.videoplayer.exo.ExoMediaPlayer.SeamlessTransitionListener {
            override fun onSeamlessTransition(token: String, reason: Int) {
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    adoptSeamlessTransition(token, reason)
                } else {
                    main.post { adoptSeamlessTransition(token, reason) }
                }
            }

            override fun onSeamlessError(
                token: String,
                error: androidx.media3.common.PlaybackException,
                needsImmediateRecovery: Boolean,
            ): Boolean {
                val failedReq = queuedSeamlessRequest?.takeIf { queuedSeamlessToken == token }
                    ?: request?.takeIf { it.adoptedSeamlessToken == token }
                queuedSeamlessToken = null
                queuedSeamlessRequest = null
                if (failedReq == null) return false
                if (!needsImmediateRecovery) {
                    main.post { onAbortQueuedPreload?.invoke(failedReq) }
                    return true
                }
                if (preloadRecoveryAttempted) return false
                preloadRecoveryAttempted = true
                main.post {
                    if (onRecoverPreload?.invoke(failedReq) != true) {
                        message = PLAYBACK_ERROR_HINT
                    }
                }
                return true
            }
        })
    }

    /** 手动点「下一集」或点选紧邻下一集时，若 L3 队列已就绪直接同实例瞬切（零封面零转圈）。 */
    fun trySeamlessNext(expectedEpisodeIndex: Int = -1): Boolean {
        val req = queuedSeamlessRequest ?: return false
        if (expectedEpisodeIndex >= 0 && req.preloadEpisodeIndex != expectedEpisodeIndex) return false
        return trySeekToSeamlessNext(skipIntro * 1000L)
    }

    private fun trySeekToSeamlessNext(startPositionMs: Long): Boolean {
        val token = queuedSeamlessToken ?: return false
        val exo = videoView.mediaPlayer.installedExo() ?: return false
        return exo.seekToQueuedNext(token, startPositionMs)
    }

    /**
     * L3 无缝衔播落地：Media3 已在同一个 ExoPlayer 实例内将画面从第 N 集尾帧切到第 N+1 集首帧，
     * 这里原地完成所有业务状态（标题、历史键、弹幕、字幕、片头片尾、全局 VodInfo）的无缝交接。
     */
    private fun adoptSeamlessTransition(token: String, reason: Int) {
        val nextReq = queuedSeamlessRequest?.takeIf { queuedSeamlessToken == token } ?: return
        val previous = this.request
        updateWatchTime(playing = false, flush = true)
        if (previous != null && !previous.isLive) {
            progress.saveProgress(progressKey(previous), duration.coerceAtLeast(position))
        }
        queuedSeamlessToken = null
        queuedSeamlessRequest = null
        val adopted = nextReq.copy(adoptedSeamlessToken = token)
        adoptedSeamlessToken = token
        resetSegments()
        manualSeekPosition = -1L
        segmentResumeAt = if (!adopted.isLive && PlaybackPrefs.resumeProgress) {
            adopted.startPositionMs.coerceAtLeast(0L)
        } else 0L
        this.request = adopted
        parseFrom = adopted.parseFrom.trim()
        canReparse = adopted.origin != null
        title = adopted.title
        mediaPoster = adopted.poster.trim()
        singer = adopted.singer.trim()
        lyricLines = parseLrc(adopted.lrc)
        currentLyric = ""
        nextLyric = lyricLines.firstOrNull()?.text.orEmpty()
        lastPreloadHitSummary = adopted.preloadHitSummary
        liveRecoveryAttempted = false
        preloadRecoveryAttempted = false
        preloadPreparedOnce = true
        episodeWatchedMs = 0L
        lastWatchTickElapsedMs = 0L
        // 若是由片尾/片头触发的 seekTo(1, skipIntroMs)，已直接落到片头之后，不再二次 seek
        introApplied = skipIntro > 0 && reason == androidx.media3.common.Player.MEDIA_ITEM_TRANSITION_REASON_SEEK
        outroStopped = false
        mediaRequest = adopted
        history = PlaybackHistory.Session(adopted)
        videoView.setProgressKey(progressKey(adopted))
        runCatching {
            val info = com.github.tvbox.osc.bean.VodInfo()
            info.name = adopted.title.substringBefore(" · ").trim()
            val epName = adopted.title.substringAfter(" · ", "").trim()
            val series = com.github.tvbox.osc.bean.VodInfo.VodSeries()
            series.name = epName
            series.url = adopted.url
            series.selected = true
            info.pic = ""
            info.playFlag = "mobile"
            info.playIndex = 0
            info.seriesMap = LinkedHashMap()
            info.seriesMap["mobile"] = listOf(series)
            com.github.tvbox.osc.base.App.getInstance().setVodInfo(info)
        }
        clearSubtitleOutput()
        bindSubtitle()
        val showTitle = adopted.title.substringBefore(" · ").trim()
        val epTitle = adopted.title.substringAfter(" · ", "").trim()
        loadDanmaku(
            danmu = adopted.danmaku,
            title = showTitle,
            episode = epTitle,
            onFailed = {
                if (this@PlayerSession.request === adopted) autoMatchDanmaku(adopted, fromFallback = true)
            },
            onLoaded = { count ->
                if (adopted.danmaku.isNotBlank() && this@PlayerSession.request === adopted) {
                    showLoadedToast(count, autoLoad = true)
                }
            },
        )
        autoMatchDanmaku(adopted)
        com.github.tvbox.osc.mobile.node.NodeJsSpiderService.dispatchPendingDanmuPushIfAny()
        duration = videoView.duration.coerceAtLeast(0L)
        position = videoView.currentPosition.coerceAtLeast(0L)
        history?.start()
        onSeamlessAdopted?.invoke(token)
        onEpisodePlaybackReady?.invoke()
    }

    fun stopForSwitch() {
        main.removeCallbacks(errorWatchdog)
        liveRecoveryAttempted = false
        pendingLiveRefresh = null
        preloadRecoveryAttempted = false
        preloadPreparedOnce = false
        episodeWatchedMs = 0L
        lastWatchTickElapsedMs = 0L
        queuedSeamlessToken = null
        queuedSeamlessRequest = null
        adoptedSeamlessToken = null
        clearSubtitleOutput()
        discChapters = emptyList()
        discEditions = emptyList()
        releasePlayer()
        wsDanmaku?.close()
        danmuController?.reset()
        hasDanmaku = false
        position = 0L
        duration = 0L
        buffered = 0
        tcpSpeed = 0L
    }

    fun release() {
        onRefreshLive = null
        onPreloadTick = null
        onSeamlessAdopted = null
        onRecoverPreload = null
        onAbortQueuedPreload = null
        onEpisodePlaybackReady = null
        preloadStatusProvider = null
        queuedSeamlessToken = null
        queuedSeamlessRequest = null
        adoptedSeamlessToken = null
        clearSubtitleOutput()
        backgroundPlayback = false
        BackgroundPlaybackService.disable(appContext, this)
        runCatching { appContext.unregisterReceiver(noisyReceiver) }
        resetSegments()
        ioScope.cancel()
        wsDanmaku?.close()
        wsDanmaku = null
        EventBus.getDefault().unregister(this)
        main.removeCallbacksAndMessages(null)
        danmuController?.destroy()
        danmuController = null
        runCatching { subtitleView.destroy() }
        releasePlayer()
    }

    private fun beanSelected(list: List<TrackInfoBean>) = list.any { it.selected }

    private fun bindSubtitle() {
        val player = videoView.mediaPlayer ?: return
        val firstBind = boundSubtitlePlayer !== player
        boundSubtitlePlayer = player
        subtitleView.bindToMediaPlayer(player)
        if (firstBind) {
            // 站源自带外挂字幕优先；没有时保留已恢复的记忆字幕（在线搜索/本地导入选过的）
            val requestSubtitle = request?.subtitle.orEmpty()
            if (requestSubtitle.isNotBlank()) {
                externalSubtitleUrl = requestSubtitle
                externalSubtitleLabel = ""
            }
            if (!audioModeOverridden && media3Available && player is ExoPlayer) {
                val info = player.trackInfo
                audioOnly = request?.audioOnly == true || isAudioUrl(request?.url.orEmpty()) ||
                    (info.audio.isNotEmpty() && info.video.isEmpty())
                applyAudioOnlyView()
            }
        }
        val external = externalSubtitleUrl
        val externalPgs = media3Available && player is ExoPlayer && isPgsSubtitle(external)
        if (external.isNotBlank() && !externalPgs && firstBind) {
            selectExternalSubtitle(external, externalSubtitleLabel)
        }
        if (ijkAvailable && player is IjkMediaPlayer) {
            player.setOnTimedTextListener { _, text ->
                val body = text?.text ?: return@setOnTimedTextListener
                subtitleView.post {
                    val item = com.github.tvbox.osc.subtitle.model.Subtitle()
                    item.content = body
                    subtitleView.onSubtitleChanged(item)
                }
            }
        }
        if (media3Available && player is ExoPlayer) {
            val generation = subtitleGeneration
            player.setOnCuesListener { cues ->
                exoSubtitleView.post {
                    if (generation == subtitleGeneration) exoSubtitleView.setCues(cues.orEmpty())
                }
            }
            player.setInternalSubtitleDelay(subtitleDelay.toInt())
            if (externalPgs) player.setExternalPgsSubtitle(external)
        }
        val internal = tracks(TrackKind.Subtitle).isNotEmpty()
        if (firstBind) subtitleOn = internal || external.isNotBlank()
        updateSubtitleVisibility()
    }

    internal fun selectExternalSubtitle(url: String, label: String = "") {
        externalSubtitleUrl = url
        externalSubtitleLabel = label
        subtitleView.text = ""
        subtitleView.setSubtitlePath(url)
        subtitleOn = true
        updateSubtitleVisibility()
    }

    private fun isPgsSubtitle(uri: String): Boolean =
        android.net.Uri.parse(uri).path?.endsWith(".sup", ignoreCase = true) == true

    private fun updateSubtitleVisibility() {
        val useExo = media3Available && videoView.mediaPlayer is ExoPlayer &&
            (externalSubtitleUrl.isBlank() || isPgsSubtitle(externalSubtitleUrl))
        exoSubtitleView.visibility = if (subtitleOn && useExo) View.VISIBLE else View.GONE
        subtitleView.visibility = if (subtitleOn && !useExo) View.VISIBLE else View.GONE
    }

    private fun clearSubtitleOutput() {
        subtitleGeneration++
        boundSubtitlePlayer = null
        externalSubtitleUrl = ""
        externalSubtitleLabel = ""
        subtitleOn = false
        subtitleView.reset()
        exoSubtitleView.clear()
        exoSubtitleView.visibility = View.GONE
        subtitleView.text = ""
        subtitleView.visibility = View.GONE
    }

    fun updateVideoDecode(mode: Int) {
        PlaybackPrefs.videoDecode = mode
        videoDecode = PlaybackPrefs.videoDecode
        videoView.mediaPlayer.installedExo()?.setDecodeModes(audioDecode, videoDecode)
    }

    fun updateAudioDecode(mode: Int) {
        PlaybackPrefs.audioDecode = mode
        audioDecode = PlaybackPrefs.audioDecode
        videoView.mediaPlayer.installedExo()?.setDecodeModes(audioDecode, videoDecode)
    }

    fun updateDolbyVisionOutput(mode: Int) {
        PlaybackPrefs.dolbyVisionOutput = mode
        dolbyVisionOutput = PlaybackPrefs.dolbyVisionOutput
        val current = request ?: return
        play(current.copy(startPositionMs = videoView.currentPosition, autoplay = videoView.isPlaying))
        // A decoder-policy restart must retain progress even when history resume is off.
        resumePosition = request?.startPositionMs?.coerceAtLeast(0L) ?: 0L
    }

    fun selectDiscChapter(chapter: MediaChapter) {
        val player = videoView.mediaPlayer.installedExo() ?: return
        updateWatchTime(playing = false)
        player.selectDiscChapter(chapter)
    }

    fun selectDiscEdition(edition: MediaEdition) {
        val player = videoView.mediaPlayer.installedExo() ?: return
        updateWatchTime(playing = false)
        exoSubtitleView.clear()
        player.selectDiscEdition(edition)
    }

    private fun syncVideoSize() {
        if (audioOnly) {
            exoSubtitleView.setVideoGeometry(0, 0, scale)
            return
        }
        val size = videoView.videoSize
        if (size != null && size.size >= 2 && size[1] > 0) {
            val aspect = size[0].toFloat() / size[1]
            if (aspect > 0f) {
                videoAspect = aspect
                videoSizeText = "${size[0]}×${size[1]}"
                exoSubtitleView.setVideoGeometry(size[0], size[1], scale)
            }
        }
    }

    /** 截当前画面存相册 */
    fun screenshot() {
        val surface = videoView.surfaceView
        if (surface == null) {
            val bitmap = runCatching { videoView.doScreenShot() }.getOrNull()
            if (bitmap == null) {
                message = "当前渲染方式不支持截图"
                return
            }
            saveScreenshot(bitmap)
            return
        }
        if (surface.width <= 0 || surface.height <= 0) {
            message = "画面还没准备好"
            return
        }
        val bitmap = android.graphics.Bitmap.createBitmap(
            surface.width, surface.height, android.graphics.Bitmap.Config.ARGB_8888,
        )
        PixelCopy.request(surface, bitmap, { result ->
            if (result == PixelCopy.SUCCESS) {
                saveScreenshot(bitmap)
            } else {
                bitmap.recycle()
                message = "截图失败"
            }
        }, main)
    }

    private fun saveScreenshot(bitmap: android.graphics.Bitmap) {
        main.post {
            val ok = runCatching { saveToGallery(bitmap) }.getOrDefault(false)
            bitmap.recycle()
            message = if (ok) "截图已保存到相册" else "截图保存失败"
        }
    }

    private fun saveToGallery(bitmap: android.graphics.Bitmap): Boolean {
        val name = "koreplay_${System.currentTimeMillis()}.jpg"
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name)
            put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                put(
                    android.provider.MediaStore.Images.Media.RELATIVE_PATH,
                    android.os.Environment.DIRECTORY_PICTURES + "/Koreplay",
                )
            }
        }
        val uri = appContext.contentResolver.insert(
            android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            values,
        ) ?: return false
        appContext.contentResolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, out)
        } ?: return false
        return true
    }

    /** 左右镜像 */
    fun toggleMirror() {
        mirrored = !mirrored
        applyFlip()
    }

    /** 上下镜像：转 180° 再左右镜像就是上下翻 */
    fun toggleFlipY() {
        flipY = !flipY
        applyFlip()
    }

    /** 左右翻转靠 scaleX(-1)，SurfaceView 渲染时不生效 */
    val canMirror: Boolean get() = activeRender == 0

    private fun applyFlip() {
        videoView.setRotation(if (flipY) 180f else 0f)
        videoView.setMirrorRotation(mirrored != flipY)
    }

    /** 纯音频模式 */
    fun toggleAudioOnly() {
        audioModeOverridden = true
        audioOnly = !audioOnly
        applyAudioOnlyView()
    }

    /** 纯音频时连画面层一起收起：SurfaceView 不受 alpha 影响 */
    private fun applyAudioOnlyView() {
        host.setBackgroundColor(if (audioOnly) android.graphics.Color.TRANSPARENT else android.graphics.Color.BLACK)
        danmakuView.alpha = if (audioOnly) 0f else 1f
        videoView.alpha = if (audioOnly) 0f else 1f
        videoView.setRenderViewVisible(!audioOnly)
        syncVideoSize()
    }

    private fun isAudioUrl(raw: String): Boolean {
        val path = raw.substringBefore('?').substringBefore('#').lowercase()
        return listOf(".mp3", ".flac", ".m4a", ".aac", ".wav", ".ogg", ".opus")
            .any(path::endsWith) || path.startsWith("mp3://")
    }

    private fun parseLrc(raw: String): List<LyricLine> {
        if (raw.isBlank() || raw.trimStart().startsWith("http://") || raw.trimStart().startsWith("https://")) {
            return emptyList()
        }
        val pattern = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?\\]")
        return raw.lineSequence().flatMap { line ->
            val matches = pattern.findAll(line).toList()
            if (matches.isEmpty()) return@flatMap emptySequence()
            val text = line.substring(matches.last().range.last + 1).trim()
            if (text.isBlank()) return@flatMap emptySequence()
            matches.asSequence().mapNotNull { match ->
                val minutes = match.groupValues[1].toLongOrNull() ?: return@mapNotNull null
                val seconds = match.groupValues[2].toLongOrNull() ?: return@mapNotNull null
                val fraction = match.groupValues[3].toLongOrNull() ?: 0L
                val millis = if (match.groupValues[3].length <= 2) fraction * 10 else fraction
                LyricLine((minutes * 60 + seconds) * 1000 + millis, text)
            }
        }.sortedBy { it.at }.toList()
    }

    private fun updateCurrentLyric(at: Long) {
        if (lyricLines.isEmpty()) {
            if (currentLyric.isNotEmpty()) currentLyric = ""
            if (nextLyric.isNotEmpty()) nextLyric = ""
            return
        }
        val currentIndex = lyricLines.indexOfLast { it.at <= at }
        val line = lyricLines.getOrNull(currentIndex)?.text.orEmpty()
        val upcoming = lyricLines.getOrNull(currentIndex + 1)?.text.orEmpty()
        if (line != currentLyric) currentLyric = line
        if (upcoming != nextLyric) nextLyric = upcoming
    }

    /** 重载当前视频，进度归零 */
    fun reload() {
        val current = request ?: return
        liveRecoveryAttempted = false
        if (refreshLivePlayback()) return
        releasePlayer()
        if (!current.isLive) progress.saveProgress(progressKey(current), 0L)
        play(current.copy(startPositionMs = 0L))
    }

    private fun refreshLivePlayback(): Boolean {
        val current = request?.takeIf { it.isLive } ?: return false
        val refresh = onRefreshLive ?: return false
        pendingLiveRefresh = current
        if (!refresh(current)) {
            pendingLiveRefresh = null
            return false
        }
        // The owner may resolve, fail or switch playback synchronously.
        // Do not release a newly started player or overwrite its final state.
        if (pendingLiveRefresh !== current || request !== current) return true
        main.removeCallbacks(errorWatchdog)
        releasePlayer()
        resumePosition = 0L
        message = "正在重新获取直播地址…"
        return true
    }

    /** A failed source request produces no new PlayRequest; finish the waiting state too. */
    fun onLiveResolutionState(resolving: Boolean, resolved: PlayRequest?) {
        val pending = pendingLiveRefresh ?: return
        if (!resolving && resolved?.requestId == pending.requestId && resolved.url == pending.url) {
            pendingLiveRefresh = null
            message = PLAYBACK_ERROR_HINT
        }
    }

    /** 系统 toast：解析相关的提示不盖在播放器画面里 */
    private fun toast(text: String) {
        if (text.isBlank()) return
        main.post { Toast.makeText(appContext, text, Toast.LENGTH_SHORT).show() }
    }

    /** 换解析：用原始页面地址重跑指定解析器，成功后接着播当前位置 */
    internal fun reparse(target: MobilePlayResolver.ParseTarget) {
        val current = request ?: return
        val origin = current.origin
        if (origin == null) {
            toast("当前地址不支持换解析")
            return
        }
        if (reparseBusy) return
        reparseBusy = true
        toast("正在解析…")
        val position = videoView.currentPosition
        ioScope.launch {
            val outcome = runCatching {
                MobilePlayResolver.reparse(
                    pageUrl = origin.pageUrl,
                    sourceKey = origin.sourceKey,
                    flag = origin.flag,
                    headers = current.headers,
                    click = origin.click,
                    target = target,
                )
            }
            main.post {
                reparseBusy = false
                if (request !== current) return@post
                outcome.fold(
                    onSuccess = { resolved ->
                        play(current.copy(
                            url = resolved.url,
                            headers = resolved.headers,
                            parseFrom = resolved.from,
                            startPositionMs = position,
                        ))
                        if (resolved.from.isBlank()) toast("已切到直连")
                    },
                    onFailure = { error ->
                        toast(error.message?.takeIf(String::isNotBlank) ?: "换解析失败")
                    },
                )
            }
        }
    }

    /** 定时关闭，分钟；0 表示取消 */
    fun setSleepTimer(minutes: Int) {
        sleepMinutes = minutes
        main.removeCallbacks(sleepTask)
        if (minutes > 0) {
            sleepTask = Runnable {
                videoView.pause()
                message = "定时关闭：已暂停"
                sleepMinutes = 0
            }
            main.postDelayed(sleepTask, minutes * 60_000L)
        }
    }

    /** 片头片尾按剧名存，同一部剧的各集共用 */
    private fun skipKey(name: String): String =
        name.substringBefore(" · ").trim().ifBlank { request?.url.orEmpty() }

    /** 跳过片头片尾，秒 */
    fun setSkip(introSeconds: Int, outroSeconds: Int) {
        skipIntro = introSeconds.coerceIn(0, 600)
        skipOutro = outroSeconds.coerceIn(0, 600)
        val key = skipKey(title)
        if (key.isNotBlank()) {
            Hawk.put("mobile_skip_intro_$key", skipIntro)
            Hawk.put("mobile_skip_outro_$key", skipOutro)
        }
        // 改完重判一次：片头还没过就跳过去，片尾已经在区间里算触发过
        introApplied = false
        outroStopped = skipOutro > 0 && duration > 0 && position >= duration - skipOutro * 1000L
        message = "已设置片头 ${skipIntro}s / 片尾 ${skipOutro}s"
    }

    fun updateRepeat(mode: RepeatMode) {
        repeat = mode
        Hawk.put("mobile_play_repeat", mode.name)
        if (mode == RepeatMode.One) clearSeamlessNext()
    }

    fun updateLongPressSpeed(value: Float) {
        longPressSpeed = value
        PlaybackPrefs.longPressSpeed = value
    }

    /** 长按临时倍速，松手恢复 */
    fun applyBoost(active: Boolean) {
        if (active == boostActive) return
        boostActive = active
        applyPlaybackSpeed()
        message = if (active) "${longPressSpeed}x 快进中" else ""
    }

    fun setOsd(time: Boolean? = null, speed: Boolean? = null, progress: Boolean? = null, title: Boolean? = null) {
        time?.let { osdTime = it; Hawk.put("mobile_osd_time", it) }
        speed?.let { osdSpeed = it; Hawk.put("mobile_osd_speed", it) }
        progress?.let { osdProgress = it; Hawk.put("mobile_osd_progress", it) }
        title?.let { osdTitle = it; Hawk.put("mobile_osd_title", it) }
    }

    fun updateOsdFontSize(size: Int) {
        osdFontSize = size.coerceIn(8, 24)
        Hawk.put("mobile_osd_font", osdFontSize)
    }

    fun updateBottomProgress(mode: Int) {
        bottomProgress = mode.coerceIn(0, 2)
        Hawk.put("mobile_btm_progress", bottomProgress)
    }

    /** 播放信息，设置面板用 */
    fun playerInfo(): List<Pair<String, String>> {
        val player = videoView.mediaPlayer
        val size = videoView.videoSize
        val videoLabel = tracks(TrackKind.Video).firstOrNull { it.selected }?.label().orEmpty()
        return listOf(
            "内核" to if (engine == 1) "IJK" else "EXO",
            "分辨率" to if (size != null && size.size >= 2) "${size[0]}x${size[1]}" else "未知",
            "视轨" to videoLabel.ifBlank { "默认" },
            "音轨" to (tracks(TrackKind.Audio).size.toString() + " 条"),
            "字幕" to (tracks(TrackKind.Subtitle).size.toString() + " 条"),
            "倍速" to formatSpeedLabel(speed),
            "缓冲" to "$buffered%",
            "本集起播" to lastPreloadHitSummary.ifBlank { "常规起播" },
            "下集预载" to (preloadStatusProvider?.invoke()?.ifBlank { "未触发" } ?: "未触发"),
            "地址" to (request?.url.orEmpty()),
        ) + player.installedExo()?.playbackDiagnostics.orEmpty().map { it.key to it.value }
    }

    /** 完整诊断报告：设备 + 设置 + 轨道 + 诊断快照 + 事件流水，用户复制/分享给开发者 */
    fun diagnosticReport(): String {
        val player = videoView.mediaPlayer
        val builder = StringBuilder()
        builder.append("【设备】")
            .append(android.os.Build.MANUFACTURER).append(' ').append(android.os.Build.MODEL)
            .append("，Android ").append(android.os.Build.VERSION.RELEASE)
            .append("（API ").append(android.os.Build.VERSION.SDK_INT).append("）")
            .append("，芯片 ").append(android.os.Build.HARDWARE).append('\n')
        builder.append("【应用版本】")
            .append(try {
                val pm = com.github.tvbox.osc.base.App.getInstance().packageManager
                val pkg = com.github.tvbox.osc.base.App.getInstance().packageName
                pm.getPackageInfo(pkg, 0).let { "${it.versionName} (${it.longVersionCode})" }
            } catch (e: Exception) { "未知" })
            .append('\n')
        builder.append("【播放内核】").append(if (engine == 1) "IJK" else "EXO")
        when {
            media3Available && player is ExoPlayer -> builder
                .append("，音频解码 ").append(player.describeAudioDecodeMode())
                .append("，视频解码 ")
                .append(Hawk.get(ExoPlayer.VIDEO_DECODE_KEY, 0).let {
                    if (it == xyz.doikki.videoplayer.exo.MobileDecodeTrackSelector.SOFTWARE) "软解" else "自动"
                })
            ijkAvailable && player is IjkMediaPlayer -> builder.append("（IJK）")
        }
        builder.append('\n')
        builder.append("【影片】").append(title).append('\n')
        builder.append("【画面】")
        val size = videoView.videoSize
        if (size != null && size.size >= 2) builder.append(size[0]).append('x').append(size[1]) else builder.append("未知")
        builder.append("，倍速 ").append(formatSpeedLabel(speed))
        if (lastPreloadHitSummary.isNotBlank()) {
            builder.append("，预载 ").append(lastPreloadHitSummary)
        }
        builder.append('\n')
        for (kind in listOf(TrackKind.Audio, TrackKind.Video, TrackKind.Subtitle)) {
            val list = tracks(kind)
            builder.append("【").append(when (kind) {
                TrackKind.Audio -> "音轨"; TrackKind.Video -> "视轨"; TrackKind.Subtitle -> "字幕"
            }).append("】")
            if (list.isEmpty()) builder.append("无")
            list.forEachIndexed { index, bean ->
                if (index > 0) builder.append("；")
                builder.append(bean.label())
                if (bean.selected) builder.append("（当前选中）")
            }
            builder.append('\n')
        }
        val diag = when {
            media3Available && player is ExoPlayer -> player.playbackDiagnostics
            ijkAvailable && player is IjkMediaPlayer -> mapOf("音轨信息" to player.describeAudioTracks(), "播放内核" to player.describePlayerMeta())            else -> emptyMap()
        }
        for ((key, value) in diag) builder.append('【').append(key).append('】').append(value).append('\n')
        val events = PlaybackEventLog.dump("")
        if (events.isNotBlank()) builder.append("【事件流水】\n").append(events)
        return builder.toString()
    }

    private fun shouldCountWatchTime(state: Int = videoView.currentPlayState): Boolean =
        request != null && !pauseOnPrepared &&
            (state == VideoView.STATE_PLAYING || state == VideoView.STATE_BUFFERED) &&
            videoView.isPlaying && videoView.duration > 0

    private fun updateWatchTime(playing: Boolean = shouldCountWatchTime(), flush: Boolean = false) {
        val deltaMs = watchTimer.update(SystemClock.elapsedRealtime(), playing)
        val historyApi = request?.historyApi ?: return
        if (deltaMs > 0) WatchTimeStore.addWatchedTime(historyApi, deltaMs)
        val stopped = watchTimeActive && !playing
        watchTimeActive = playing
        if (flush || stopped) WatchTimeStore.flush(historyApi)
    }

    private fun seekPlayerTo(positionMs: Long) {
        if (request?.isLive == true || !videoView.isSeekable) return
        // A seek changes media position, never the amount of time actually watched.
        updateWatchTime(playing = false)
        videoView.seekTo(positionMs)
    }

    private fun releasePlayer() {
        updateWatchTime(playing = false, flush = true)
        if (playing) position = videoView.currentPosition
        videoView.release()
    }

    private fun syncProgress() {
        val exo = videoView.mediaPlayer.installedExo()
        discChapters = exo?.discChapters.orEmpty()
        discEditions = exo?.discEditions.orEmpty()
        syncVideoSize()
        tcpSpeed = videoView.tcpSpeed.coerceAtLeast(0L)
        duration = videoView.duration.coerceAtLeast(0L)
        position = videoView.currentPosition.coerceAtLeast(0L)
        if (playing) history?.checkpoint(position, duration)
        updateCurrentLyric(position)
        syncSegments()
        // 片头：起播后跳过去；已经播过片头位置就不再回跳（中途才设置片头时不拉回）
        if (request?.isLive != true && !introApplied && skipIntro > 0 && duration > 0) {
            if (position >= skipIntro * 1000L + 500) {
                introApplied = true
            } else if (position > 300) {
                introApplied = true
                seekPlayerTo(skipIntro * 1000L)
            }
        }
        // 片尾：进区间停住，有下一集交给页面续播（跳过片尾）；若 L3 无缝队列已就绪则直接同实例瞬切
        if (request?.isLive != true && skipOutro > 0 && !outroStopped && duration > 0 &&
            position >= duration - skipOutro * 1000L
        ) {
            outroStopped = true
            if (PlaybackPrefs.autoNext && repeat != RepeatMode.One &&
                trySeekToSeamlessNext(skipIntro * 1000L)
            ) {
                message = "已跳过片尾"
                return
            }
            videoView.pause()
            message = "已到片尾"
            if (PlaybackPrefs.autoNext) onCompleted?.invoke()
            return
        }
        // 设了跳过片头但未设跳过片尾时，临近尾帧前 250ms 通过同实例 seekTo(1, skipIntro) 直接落到下一集片头后，避免闪出片头帧
        if (request?.isLive != true && skipOutro == 0 && skipIntro > 0 && !outroStopped &&
            duration > 2_000L && position >= duration - 250L &&
            PlaybackPrefs.autoNext && repeat != RepeatMode.One && queuedSeamlessToken != null
        ) {
            if (trySeekToSeamlessNext(skipIntro * 1000L)) {
                outroStopped = true
                return
            }
        }
        buffered = videoView.bufferedPercentage
        playing = videoView.isPlaying
        val nowElapsed = SystemClock.elapsedRealtime()
        if (playing && !pauseOnPrepared && duration > 0) {
            if (lastWatchTickElapsedMs > 0L) {
                val delta = (nowElapsed - lastWatchTickElapsedMs).coerceIn(0L, 2_000L)
                episodeWatchedMs += delta
            }
            lastWatchTickElapsedMs = nowElapsed
        } else {
            lastWatchTickElapsedMs = 0L
        }
        val activeReq = request
        if (activeReq != null && duration > 0) {
            val bufferedAheadMs = if (exo != null) {
                (exo.bufferedPositionMs - position).coerceAtLeast(0L)
            } else {
                ((buffered / 100.0 * duration).toLong() - position).coerceAtLeast(0L)
            }
            onPreloadTick?.invoke(
                PreloadProgressSnapshot(
                    positionMs = position,
                    durationMs = duration,
                    watchedElapsedMs = episodeWatchedMs,
                    bufferedAheadMs = bufferedAheadMs,
                    skipIntroSec = skipIntro,
                    skipOutroSec = skipOutro,
                    repeatMode = repeat,
                    engine = engine,
                    isLive = activeReq.isLive,
                    isPlaying = playing,
                    autoplay = activeReq.autoplay,
                    audioOnly = audioOnly,
                    playbackSpeed = if (boostActive) longPressSpeed else speed,
                ),
            )
        }
    }
}
