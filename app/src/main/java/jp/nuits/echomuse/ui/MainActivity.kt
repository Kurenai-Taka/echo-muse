package jp.nuits.echomuse.ui

import android.Manifest
import jp.nuits.echomuse.R
import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.app.KeyguardManager
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewOutlineProvider
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import jp.nuits.echomuse.board.AnniversaryPolicy
import jp.nuits.echomuse.board.BoardAlertLevel
import jp.nuits.echomuse.board.BoardDay
import jp.nuits.echomuse.board.bucketizeCalendarEvents
import jp.nuits.echomuse.board.CalendarCardDisplay
import jp.nuits.echomuse.board.calendarCardDisplay
import jp.nuits.echomuse.board.calendarTabDisplay
import jp.nuits.echomuse.board.CalendarTabDisplay
import jp.nuits.echomuse.board.calendarTimeLabel
import jp.nuits.echomuse.board.IcsFeedPolicy
import jp.nuits.echomuse.board.IcsUrlReject
import jp.nuits.echomuse.board.IcsUrlsValidation
import jp.nuits.echomuse.board.validateCalendarUrlsText
import jp.nuits.echomuse.board.NameplatePolicy
import jp.nuits.echomuse.board.SlideTransition
import jp.nuits.echomuse.board.SlideshowPolicy
import jp.nuits.echomuse.board.weatherKind
import jp.nuits.echomuse.board.weatherText
import jp.nuits.muse.protocol.AvatarAssets
import jp.nuits.muse.protocol.GadgetStateStore
import jp.nuits.echomuse.service.CallPhase
import jp.nuits.echomuse.service.EchoMuseRuntime
import jp.nuits.echomuse.service.EchoMuseService
import jp.nuits.echomuse.service.EchoMuseUiState
import jp.nuits.echomuse.service.ErrorSeverity
import jp.nuits.echomuse.service.ScreenStage
import jp.nuits.muse.wakeword.WakeSensitivity
import jp.nuits.echomuse.web.QrCode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

class PerimeterFrameView(context: android.content.Context) : View(context) {
    enum class SignalMode {
        OFF,
        CONNECTING,
        LISTENING,
        THINKING,
        SPEAKING,
        WARNING,
        ERROR,
    }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val sweepPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val rect = RectF()
    private val strokeWidthPx = dp(9f)
    private var mode: SignalMode = SignalMode.OFF
    private var dimFactor: Float = 1f
    private var countdownEnd = 0L
    private val border = Path()
    private val remainingBorder = Path()
    private val measure = PathMeasure()
    private var phaseStartMs = System.currentTimeMillis()

    fun setCountdown(seconds: Int) {
        if (seconds == 0 && countdownEnd == 0L) return
        if (seconds > 0 && countdownEnd != 0L) return
        countdownEnd = if (seconds == 0) 0L else android.os.SystemClock.uptimeMillis() + seconds * 1000L
        invalidate()
    }

    fun setSignal(newMode: SignalMode, nightDim: Boolean) {
        val changed = mode != newMode || dimFactor != (if (nightDim) 0.55f else 1f)
        mode = newMode
        dimFactor = if (nightDim) 0.55f else 1f
        if (changed) {
            phaseStartMs = System.currentTimeMillis()
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (mode == SignalMode.OFF) return

        val now = System.currentTimeMillis()
        val t = (now - phaseStartMs) / 1000.0
        val half = strokeWidthPx / 2f
        rect.set(half, half, width - half, height - half)

        val baseColor = when (mode) {
            SignalMode.OFF -> return
            SignalMode.CONNECTING -> 0xFF38BDF8.toInt() // Sky Blue
            SignalMode.LISTENING -> 0xFF00D4FF.toInt() // Bright Cyan
            SignalMode.THINKING -> 0xFFA78BFA.toInt() // Violet
            SignalMode.SPEAKING -> 0xFF34D399.toInt() // Emerald
            SignalMode.WARNING -> 0xFFF59E0B.toInt() // Amber
            SignalMode.ERROR -> 0xFFEF4444.toInt() // Coral Red
        }

        val pulse = when (mode) {
            SignalMode.CONNECTING -> (0.45 + 0.55 * (0.5 + 0.5 * sin(t * 2 * PI / 1.4))).toFloat()
            SignalMode.SPEAKING -> (0.65 + 0.35 * (0.5 + 0.5 * sin(t * 2 * PI / 0.9))).toFloat()
            SignalMode.THINKING -> 0.55f
            else -> 0.95f
        }
        val alpha = (255 * pulse * dimFactor).toInt().coerceIn(40, 255)
        strokePaint.strokeWidth = strokeWidthPx
        strokePaint.color = (baseColor and 0x00FFFFFF) or (alpha shl 24)
        if (countdownEnd != 0L && mode == SignalMode.LISTENING) {
            val fraction = ((countdownEnd - android.os.SystemClock.uptimeMillis()) / 5000f).coerceIn(0f, 1f)
            border.rewind()
            border.addRoundRect(rect, dp(10f), dp(10f), Path.Direction.CW)
            measure.setPath(border, true)
            remainingBorder.rewind()
            measure.getSegment(0f, measure.length * fraction, remainingBorder, true)
            strokePaint.color = 0x40FFD38A
            canvas.drawPath(border, strokePaint)
            strokePaint.color = 0xFFFFD38A.toInt()
            canvas.drawPath(remainingBorder, strokePaint)
            if (fraction > 0f) postInvalidateDelayed(33L)
            return
        }
        canvas.drawRoundRect(rect, dp(10f), dp(10f), strokePaint)

        if (mode == SignalMode.THINKING) {
            val cycle = ((t % 1.2) / 1.2).toFloat()
            val pos = if (cycle < 0.5f) cycle * 2f else (1f - cycle) * 2f
            val bandW = width * 0.28f
            val left = pos * (width - bandW)
            sweepPaint.color = (0xFFC4B5FD.toInt() and 0x00FFFFFF) or ((240 * dimFactor).toInt() shl 24)
            canvas.drawRoundRect(left, 0f, left + bandW, strokeWidthPx * 1.15f, dp(4f), dp(4f), sweepPaint)
        }

        if (mode == SignalMode.CONNECTING || mode == SignalMode.THINKING || mode == SignalMode.SPEAKING) {
            postInvalidateDelayed(33L)
        }
    }

    private fun dp(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)
}

class StageVisualizerView(context: android.content.Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private var phase: CallPhase = CallPhase.LISTENING
    private var smoothedLevel = 0.15f

    fun updateState(callPhase: CallPhase, micRms: Int) {
        phase = callPhase
        val norm = (micRms / 1800f).coerceIn(0.08f, 1.0f)
        smoothedLevel = smoothedLevel * 0.55f + norm * 0.45f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val t = System.currentTimeMillis() / 1000.0

        when (phase) {
            CallPhase.LISTENING -> {
                paint.color = Color.WHITE
                val barW = dp(9f)
                val gap = dp(9f)
                val maxH = dp(112f).coerceAtMost(height * 0.78f)
                val minH = dp(22f)
                val weights = floatArrayOf(0.55f, 0.85f, 1.0f, 0.82f, 0.52f)
                val totalW = weights.size * barW + (weights.size - 1) * gap
                var x = cx - totalW / 2f
                for (i in weights.indices) {
                    val wave = (0.85 + 0.15 * sin(t * 7.0 + i * 0.9)).toFloat()
                    val h = (minH + (maxH - minH) * smoothedLevel * weights[i] * wave).coerceIn(minH, maxH)
                    canvas.drawRoundRect(x, cy - h / 2f, x + barW, cy + h / 2f, barW / 2f, barW / 2f, paint)
                    x += barW + gap
                }
                postInvalidateDelayed(40L)
            }
            CallPhase.THINKING -> {
                val r = dp(12f)
                val gap = dp(34f)
                for (i in -1..1) {
                    val pulse = (0.35 + 0.65 * (0.5 + 0.5 * sin(t * 5.0 - i * 0.85))).toFloat()
                    val alpha = (255 * pulse).toInt().coerceIn(60, 255)
                    paint.color = (0xFFA78BFA.toInt() and 0x00FFFFFF) or (alpha shl 24)
                    val radius = r * (0.8f + 0.3f * pulse)
                    canvas.drawCircle(cx + i * gap, cy, radius, paint)
                }
                postInvalidateDelayed(40L)
            }
            else -> {
                val r = dp(24f)
                val pulse = (0.45 + 0.55 * (0.5 + 0.5 * sin(t * 4.0))).toFloat()
                paint.color = (0xFF38BDF8.toInt() and 0x00FFFFFF) or ((220 * pulse).toInt() shl 24)
                canvas.drawCircle(cx, cy, r * (0.85f + 0.2f * pulse), paint)
                postInvalidateDelayed(40L)
            }
        }
    }

    private fun dp(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)
}

class MainActivity : Activity() {
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var clockJob: Job? = null

    private lateinit var rootFrame: FrameLayout
    private lateinit var perimeterView: PerimeterFrameView
    private lateinit var dimScrimView: View

    // Mode containers
    private lateinit var standbyContainer: FrameLayout
    private lateinit var callContainer: FrameLayout
    private lateinit var setupContainer: FrameLayout
    private lateinit var settingsOverlay: FrameLayout

    // Web setup page screen (PIN / QR / URL), shown only while a
    // web setup session runs; see EchoMuseRuntime.startWebSetup.
    private lateinit var webSetupOverlay: FrameLayout
    private lateinit var webSetupPinText: TextView
    private lateinit var webSetupUrlText: TextView
    private lateinit var webSetupUrlCaption: TextView
    private lateinit var webSetupQrView: ImageView
    private lateinit var webSetupQrToggle: TextView
    private lateinit var webSetupRemainText: TextView
    private lateinit var webSetupScreenStatus: TextView
    private var webSetupQrForText: String? = null
    private var webSetupQrPx: Int = 264
    /** Which QR the web setup screen shows: the access URL
     *  (false) or the detection-log download URL (true). The
     *  log viewer's QR button sets it before opening this
     *  screen; the settings rows that open the screen for
     *  setup reset it. */
    private var webSetupQrShowLog: Boolean = false

    // Detection log viewer (settings bottom row): a read-only
    // scrollable view of the ring log, newest first.
    private lateinit var detectionLogOverlay: FrameLayout
    private lateinit var detectionLogTextView: TextView

    // Standby views
    private lateinit var micState: TextView
    private lateinit var talk: TextView
    private lateinit var walk: StandbyMotion
    private lateinit var clockTextView: TextView
    private lateinit var dateTextView: TextView
    private lateinit var pinnedNoticeView: TextView
    private lateinit var standbyNightBtn: View
    // Portrait only: the ImageView inside the night button, swapped
    // between moon/sun by the shared render code (the button itself
    // is a FrameLayout there, not a TextView).
    private var portraitNightIcon: ImageView? = null
    private lateinit var standbyPrimaryCard: FrameLayout
    private lateinit var standbyAvatarImage: ImageView
    private lateinit var standbyAvatarVideo: TextureView
    private lateinit var standbyPrimaryTitle: TextView

    // v7 board views (weather / warnings / railway info)
    private lateinit var standbyPortrait: FrameLayout
    private lateinit var standbyAvatarRim: View
    private lateinit var standbyAvatarHalo: View
    private lateinit var clockGroup: FrameLayout
    private lateinit var precipPanel: FrameLayout
    private lateinit var precipTextView: TextView
    private lateinit var weeklyPanel: FrameLayout
    private lateinit var weeklyColumns: List<WeeklyColumn>
    private lateinit var infoBand: InfoBandView
    private var bandJob: Job? = null
    private var bandSignature: String? = null
    private var lastWeeklyKey: String? = null
    private var lastPrecipText: String? = null

    // v9.2 landscape (Echo) calendar card: a fixed-height card in
    // the portrait group between the avatar and the weekly panel.
    // The portrait group is what the burn-in walk moves, so the
    // card swaps sides together with the avatar. While the card is
    // shown the avatar element shrinks to about 2/3; while the card
    // is hidden the layout is exactly the traditional one. Only
    // built in the landscape layout; the phone uses the portrait
    // stack's own calendar card instead.
    private lateinit var landscapeCalCard: FrameLayout
    private lateinit var landscapeCalViewport: FrameLayout
    private lateinit var landscapeCalRows: LinearLayout
    private lateinit var landscapeCalFade: View
    private lateinit var landscapeCalThumb: View
    private lateinit var landscapeCalTabToday: TextView
    private lateinit var landscapeCalTabTomorrow: TextView
    private var landscapeCalShown = false
    private var landscapeCalBand = false
    private var lastLandscapeCalKey: String? = null
    private var landscapeCalJob: Job? = null

    private class WeeklyColumn(
        val root: FrameLayout,
        val date: TextView,
        val weekday: TextView,
        val icon: WeatherIconView,
        val temps: TextView,
    )

    /**
     * One slideshow surface: two stacked photo views plus a
     * black fade view, driven by [show] with the selected
     * transition pattern. Animations are ViewPropertyAnimator
     * only (a few hundred ms, one view at a time) so the Echo's
     * GPU stays ahead of them; the slow zoom is a single
     * full-interval scale animation.
     */
    private inner class SlideSurface(
        private val back: ImageView,
        private val front: ImageView,
        private val fade: View,
    ) {
        private var showingFront = false
        private var hasImage = false

        fun show(bitmap: Bitmap, transition: SlideTransition, intervalMs: Long) {
            val incoming = if (showingFront) back else front
            val outgoing = if (showingFront) front else back
            incoming.animate().cancel()
            outgoing.animate().cancel()
            fade.animate().cancel()
            incoming.setImageBitmap(bitmap)
            incoming.visibility = View.VISIBLE
            val first = !hasImage
            when {
                first || transition == SlideTransition.NONE -> {
                    incoming.alpha = 1f
                    incoming.translationX = 0f
                    incoming.scaleX = 1f
                    incoming.scaleY = 1f
                    outgoing.visibility = View.GONE
                    if (!first && transition == SlideTransition.SLOW_ZOOM) {
                        startZoom(incoming, intervalMs)
                    }
                }
                transition == SlideTransition.CROSSFADE -> {
                    incoming.alpha = 0f
                    incoming.translationX = 0f
                    incoming.scaleX = 1f
                    incoming.scaleY = 1f
                    outgoing.visibility = View.VISIBLE
                    incoming.animate().alpha(1f)
                        .setDuration(SlideshowPolicy.CROSSFADE_MS)
                        .withEndAction {
                            outgoing.visibility = View.GONE
                            outgoing.alpha = 1f
                        }
                        .start()
                }
                transition == SlideTransition.SLIDE -> {
                    incoming.alpha = 1f
                    incoming.scaleX = 1f
                    incoming.scaleY = 1f
                    val w = if (incoming.width > 0) {
                        incoming.width.toFloat()
                    } else {
                        resources.displayMetrics.widthPixels.toFloat()
                    }
                    incoming.translationX = w
                    outgoing.visibility = View.VISIBLE
                    incoming.animate().translationX(0f)
                        .setDuration(600L)
                        .withEndAction { outgoing.visibility = View.GONE }
                        .start()
                }
                transition == SlideTransition.BLACK_FADE -> {
                    fade.visibility = View.VISIBLE
                    fade.animate().alpha(1f).setDuration(300L)
                        .withEndAction {
                            incoming.alpha = 1f
                            incoming.translationX = 0f
                            incoming.scaleX = 1f
                            incoming.scaleY = 1f
                            outgoing.visibility = View.GONE
                            fade.animate().alpha(0f).setDuration(300L)
                                .withEndAction { fade.visibility = View.GONE }
                                .start()
                        }
                        .start()
                }
                transition == SlideTransition.SLOW_ZOOM -> {
                    incoming.alpha = 1f
                    incoming.translationX = 0f
                    outgoing.visibility = View.GONE
                    startZoom(incoming, intervalMs)
                }
                else -> {
                    // RANDOM reaches here already resolved.
                    incoming.alpha = 1f
                    outgoing.visibility = View.GONE
                }
            }
            showingFront = !showingFront
            hasImage = true
        }

        private fun startZoom(view: ImageView, intervalMs: Long) {
            view.scaleX = 1f
            view.scaleY = 1f
            view.animate().scaleX(1.08f).scaleY(1.08f)
                .setDuration(intervalMs)
                .setInterpolator(android.view.animation.LinearInterpolator())
                .start()
        }

        fun hide() {
            back.animate().cancel()
            front.animate().cancel()
            fade.animate().cancel()
            back.visibility = View.GONE
            front.visibility = View.GONE
            fade.visibility = View.GONE
            back.alpha = 1f
            front.alpha = 1f
            fade.alpha = 0f
            hasImage = false
        }
    }

    private lateinit var callHeaderText: TextView
    private lateinit var callLiveVideoView: TextureView
    private lateinit var callAvatarImage: ImageView
    private lateinit var stageVisualizer: StageVisualizerView
    private lateinit var captionScrollView: ScrollView
    private lateinit var captionTextView: TextView
    private lateinit var jumpLatestBtn: TextView
    private lateinit var bargeInBtn: TextView
    private lateinit var callName: TextView

    // Avatar & live H.264 media state
    private var loadedStillKey: String? = null
    private var loadedStillBitmap: Bitmap? = null
    private lateinit var callAvatarVideo: TextureView
    private var clipPlayer: MediaPlayer? = null
    private var clipTarget: TextureView? = null
    private var playingClip: File? = null
    private var playingAssets: AvatarAssets? = null
    private var resumed = false
    private var callLiveSurface: Surface? = null
    private var lastLiveVideoW: Int = 0
    private var lastLiveVideoH: Int = 0

    // Setup views
    private lateinit var setupStepHeader: TextView
    private lateinit var setupCloseBtn: TextView
    private lateinit var setupTitle: TextView
    private lateinit var setupStatus: TextView
    private lateinit var setupPrimaryBtn: TextView
    private lateinit var setupSecondaryBtn: TextView
    private lateinit var setupHelpTitle: TextView
    private lateinit var setupHelp: TextView

    // Settings views
    private lateinit var tokenStatus: TextView
    private lateinit var pairStatus: TextView
    private lateinit var destStatus: TextView
    private lateinit var slideshowStatus: TextView
    private lateinit var transitionButton: TextView

    /** Standby destination label (both layouts share the field;
     *  only one layout is built per device). Shown as a small
     *  nameplate straddling the bottom edge of the avatar disc. */
    private lateinit var destLabelView: TextView

    // Nameplate geometry, in the plate parent's coordinates (the
    // portrait group on the Echo, the avatar frame on the phone):
    // the disc's center X and bottom-edge Y the plate straddles,
    // plus the plate's metrics. The layout builders set these;
    // the landscape calendar-shrink layout moves them with the
    // disc (see applyLandscapeCalendarLayout).
    private var destPlateCenterX: Int = 170
    private var destPlateBottomY: Int = 329
    private var destPlateHeight: Int = 30
    private var destPlatePadH: Int = 14
    private var destPlateMinW: Int = 110
    private var destPlateMaxW: Int = 330

    private fun makeDestPlate(sizePx: Int, radius: Float): TextView =
        label("", sizePx).apply {
            gravity = Gravity.CENTER
            // On the phone, the system font's glyph ink reaches
            // past the ascent/descent box that includeFontPadding
            // =false lays out with, and the plate's text was
            // clipped at its lower edge. Keeping the font padding
            // in the layout there makes the layout box cover the
            // font's full extents. The Echo's font renders the
            // plate correctly as it is, so landscape is untouched.
            includeFontPadding = portraitMode
            isSingleLine = true
            // One line, always: the plate's width is fixed (see
            // layoutDestPlate), and a label too long for it
            // marquee-scrolls inside the plate instead of
            // wrapping to a second line or being clipped.
            // Marquee only runs while the view is selected, so
            // the plate stays selected.
            ellipsize = android.text.TextUtils.TruncateAt.MARQUEE
            marqueeRepeatLimit = -1
            setHorizontallyScrolling(true)
            isSelected = true
            setTextColor(0xFFE8ECF7.toInt())
            background = roundedBg(0xE61A2138.toInt(), radius, 0xFF4A5878.toInt(), 1)
        }

    /** Sizes the nameplate to its FIXED width (see
     *  [NameplatePolicy]: the reference text plus a couple of
     *  characters of headroom, whatever label is showing) and
     *  positions it straddling the avatar disc's bottom edge.
     *  Called when the text changes and whenever the avatar
     *  geometry moves. */
    private fun layoutDestPlate() {
        if (!::destLabelView.isInitialized) return
        val lp = destLabelView.layoutParams as? FrameLayout.LayoutParams ?: return
        val paint = destLabelView.paint
        val w = NameplatePolicy.fixedWidth(
            referenceTextWidth = paint.measureText(NameplatePolicy.REFERENCE_TEXT),
            extraCharWidth = paint.measureText(NameplatePolicy.EXTRA_CHAR_SAMPLE),
            padH = destPlatePadH,
            minW = destPlateMinW,
            maxW = destPlateMaxW,
        )
        val x = destPlateCenterX - w / 2
        val y = destPlateBottomY - destPlateHeight / 2
        if (lp.width == w && lp.height == destPlateHeight &&
            lp.leftMargin == x && lp.topMargin == y
        ) return
        lp.width = w
        lp.height = destPlateHeight
        lp.leftMargin = x
        lp.topMargin = y
        destLabelView.layoutParams = lp
    }

    // "What day is today" block (both layouts share the fields;
    // only one layout is built per device): a small stack of
    // single-line TextViews, one anniversary per line. Lines
    // never wrap; a line too long for the block marquee-scrolls
    // (the nameplate's technique), and items beyond one page
    // rotate in page by page (see tickAnniversaries).
    private lateinit var annivBlock: FrameLayout
    private lateinit var annivLines: List<TextView>
    private var annivRenderKey: String = ""
    private var annivPageStartedMs: Long = 0L

    private fun makeAnnivLine(sizePx: Int): TextView =
        label("", sizePx).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.MARQUEE
            marqueeRepeatLimit = -1
            setHorizontallyScrolling(true)
            isSelected = true
            setTextColor(0xFFE8ECF7.toInt())
        }

    /** The block's heading, in the muted section-label colour
     *  the cards use (e.g. the calendar card's heading). Short
     *  enough never to need the marquee treatment. */
    private fun makeAnnivLabel(sizePx: Int): TextView =
        label("今日は何の日", sizePx).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            isSingleLine = true
            setTextColor(0xFFB4C1DF.toInt())
        }

    /** Renders the anniversary block from the state: today's
     *  items only (a snapshot dated any other day renders as
     *  nothing, so yesterday's list can never linger past
     *  midnight), paged by [AnniversaryPolicy]. */
    private fun renderAnniversaries(st: EchoMuseUiState) {
        if (!::annivBlock.isInitialized) return
        val snap = st.anniversaries
        val items = if (snap.dateIso == LocalDate.now().toString()) snap.items else emptyList()
        if (items.isEmpty()) {
            if (annivRenderKey.isNotEmpty()) {
                annivRenderKey = ""
                annivBlock.visibility = View.GONE
            }
            return
        }
        val pages = AnniversaryPolicy.pageCount(items.size)
        val elapsed = if (annivPageStartedMs == 0L) 0L
            else SystemClock.uptimeMillis() - annivPageStartedMs
        val page = AnniversaryPolicy.pageIndex(elapsed, pages)
        val key = snap.dateIso + "|" + page + "|" + items.hashCode()
        if (key == annivRenderKey) return
        annivRenderKey = key
        val pageItems = AnniversaryPolicy.pageItems(items, page)
        annivLines.forEachIndexed { i, line ->
            val text = pageItems.getOrElse(i) { "" }
            if (line.text.toString() != text) line.text = text
        }
        annivBlock.visibility = View.VISIBLE
    }

    /** Page rotation for the anniversary block, driven by the
     *  1 s clock tick: the anchor is (re)started whenever the
     *  rendered day changes, and renderAnniversaries derives
     *  the current page from the elapsed time. */
    private fun tickAnniversaries() {
        if (!::annivBlock.isInitialized) return
        val st = EchoMuseRuntime.state.value
        val snap = st.anniversaries
        val hasToday = snap.dateIso == LocalDate.now().toString() && snap.items.isNotEmpty()
        if (!hasToday) {
            annivPageStartedMs = 0L
            return
        }
        if (annivPageStartedMs == 0L) annivPageStartedMs = SystemClock.uptimeMillis()
        renderAnniversaries(st)
    }

    // Settings idle auto-return (see SettingsTimeout): the last
    // touch while the settings were up, and whether they were up
    // on the previous tick (opening them starts the clock).
    private var settingsLastTouchMs: Long = 0L
    private var settingsWasOpen: Boolean = false
    private var settingsDialogOpen: Boolean = false

    // Background slideshow surfaces/state (see tickSlideshow).
    private var slideSurfaces: List<SlideSurface> = emptyList()
    private var slideScrims: List<View> = emptyList()
    private var slideLakeViews: List<View> = emptyList()
    private var slidesActive: Boolean = false
    private var slideIndex: Int = 0
    private var slideLastSwitchMs: Long = 0L
    private var slideLoadedVersion: Int = -1
    private val slideRandom = java.util.Random()
    private lateinit var wakeSwitch: android.widget.Switch
    private lateinit var modeButtons: List<TextView>
    private lateinit var sensitivityCaption: TextView
    private lateinit var sensitivityButtons: Map<WakeSensitivity, TextView>
    private var sensitivityDimmed = false
    private lateinit var sessionLimitButtons: Map<Int, TextView>
    private lateinit var kioskSwitch: android.widget.Switch
    private lateinit var detectionLogStatus: TextView
    private lateinit var boardSwitch: android.widget.Switch
    private lateinit var weeklyHeading: TextView
    private lateinit var regionPrefButton: TextView
    private lateinit var regionAreaButton: TextView
    private lateinit var regionCityButton: TextView
    private lateinit var callRemainingText: TextView
    private lateinit var calendarStatus: TextView

    // v9 portrait (phone) standby: widget-style card stack. Only built
    // when the display is taller than wide; the Echo keeps the fixed
    // 960x480 layout and none of these views exist there.
    private var portraitMode = false
    private lateinit var heroCityText: TextView
    private lateinit var weatherCard: FrameLayout
    private lateinit var todayHeading: TextView
    private lateinit var todayIcon: WeatherIconView
    private lateinit var todayCondText: TextView
    private lateinit var todayTempMaxText: TextView
    private lateinit var todayTempMinText: TextView
    private lateinit var calendarCard: FrameLayout
    private lateinit var calendarRows: LinearLayout
    private lateinit var portraitCalTabToday: TextView
    private lateinit var portraitCalTabTomorrow: TextView
    private var lastCalendarKey: String? = null

    // Calendar card day tab (both layouts): 0 = today, 1 =
    // tomorrow. The selection is anchored to the date it was made
    // on; when the date rolls over the card falls back to today.
    private var calTabOffset = 0
    private var calTabAnchor: LocalDate? = null

    /** The day the calendar card's tabs currently select; resets
     *  the selection to today when the date has rolled over. */
    private fun calTabSelectedDate(today: LocalDate): LocalDate {
        if (calTabAnchor != today) {
            calTabAnchor = today
            calTabOffset = 0
        }
        return today.plusDays(calTabOffset.toLong())
    }

    private fun selectCalTab(offset: Int) {
        calTabOffset = offset
        calTabAnchor = LocalDate.now()
        lastCalendarKey = null
        lastLandscapeCalKey = null
        if (portraitMode) updateCalendarCard() else updateLandscapeCalendarCard()
    }

    /** Tab look: the selected day reads mint and bold on a faint
     *  mint pill; the other day stays dim. */
    private fun styleCalTab(tab: TextView, selected: Boolean, radiusPx: Float) {
        if (selected) {
            tab.setTextColor(mint)
            tab.setTypeface(tab.typeface, android.graphics.Typeface.BOLD)
            tab.background = roundedBg(0x2E3DD598, radiusPx, 0, 0)
        } else {
            tab.setTextColor(0xFF8A94AC.toInt())
            tab.setTypeface(tab.typeface, android.graphics.Typeface.NORMAL)
            tab.background = null
        }
    }

    // Charge-priority brightness cap (portrait only): while plugged
    // in, if the battery level is nevertheless falling, the window
    // brightness is capped so charging wins (the P803 MonitorKeeper
    // idea). The hub-side 40%/80% plug loop stays in charge of the
    // charge cycle itself; this only trades brightness for charge.
    private var lastBatterySampleMs = 0L
    private val batterySamples = ArrayDeque<Triple<Long, Int, Boolean>>()
    private var chargeCapActive = false
    private var lastChargeCapApplied: Boolean? = null

    private var userScrolledUp = false
    private var lastAutoScrollResetJob: Job? = null
    private var lastRenderedTranscript = ""

    companion object {
        private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm")
        private val DATE_FMT = DateTimeFormatter.ofPattern("M月d日　EEEE", Locale.JAPANESE)
        private const val REQ_PERMISSIONS = 2001
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ensureScreenUnlockedAndAwake()

        EchoMuseRuntime.initialize(this)
        EchoMuseService.start(this)

        val dm = resources.displayMetrics
        portraitMode = dm.heightPixels > dm.widthPixels
        if (portraitMode) EchoMuseRuntime.setPhoneMode(true)

        buildLayout()
        applyImmersiveFullscreen()
        window.decorView.post { applyImmersiveFullscreen() }
        requestRuntimePermissionsIfNeeded()

        uiScope.launch {
            EchoMuseRuntime.state.collect { st ->
                renderState(st)
            }
        }
        clockJob = uiScope.launch {
            while (isActive) {
                updateClockText()
                updateCallRemainingText()
                checkSettingsAutoReturn()
                tickSlideshow()
                tickAnniversaries()
                if (portraitMode) {
                    // No burn-in walk on the phone: the card stack
                    // reflows instead, and the panel is the user's
                    // own phone screen.
                    updateCalendarCard()
                    tickBatteryMonitor()
                } else {
                    walk.tick(standbyContainer.isShown && hasWindowFocus() && settingsOverlay.visibility != View.VISIBLE &&
                        webSetupOverlay.visibility != View.VISIBLE,
                        EchoMuseRuntime.state.value.nightDimEnabled)
                    // Timed events drop off the card as they end;
                    // the updater is key-guarded, so this is cheap.
                    updateLandscapeCalendarCard()
                }
                delay(1000L)
            }
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        ensureScreenUnlockedAndAwake()
        applyImmersiveFullscreen()
    }

    private fun ensureScreenUnlockedAndAwake() {
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        getSystemService(KeyguardManager::class.java)?.requestDismissKeyguard(this, null)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        if (portraitMode) EchoMuseRuntime.setAppForeground(true)
        renderState(EchoMuseRuntime.state.value)
        applyImmersiveFullscreen()
        EchoMuseRuntime.refreshPermissions()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        applyImmersiveFullscreen()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveFullscreen()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (::detectionLogOverlay.isInitialized && detectionLogOverlay.visibility == View.VISIBLE) {
            detectionLogOverlay.visibility = View.GONE
            return
        }
        if (::webSetupOverlay.isInitialized && webSetupOverlay.visibility == View.VISIBLE) {
            EchoMuseRuntime.stopWebSetup()
            webSetupOverlay.visibility = View.GONE
            return
        }
        if (::settingsOverlay.isInitialized && settingsOverlay.visibility == View.VISIBLE) {
            settingsOverlay.visibility = View.GONE
            return
        }
        val st = EchoMuseRuntime.state.value
        when (st.effectiveStage) {
            ScreenStage.CALL -> {
                EchoMuseRuntime.hangupCall("back_button")
                return
            }
            ScreenStage.SETUP -> {
                if (st.setupOverrideStep != null && st.hasSdkToken && st.isPaired) {
                    EchoMuseRuntime.openSetupStep(null)
                    return
                }
            }
            ScreenStage.STANDBY -> {
                // Resident smart-display screen: ignore stray Back gestures so the UI stays visible.
                return
            }
        }
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    override fun onPause() {
        resumed = false
        // Phone mode: wake-word detection pauses while the activity
        // is not in the foreground. On the Echo (landscape) the
        // resident activity does not pause in normal operation.
        if (portraitMode) EchoMuseRuntime.setAppForeground(false)
        super.onPause()
        walk.stop()
        releaseClip()
    }

    override fun onDestroy() {
        releaseClip()
        EchoMuseRuntime.attachVideoSurface(null)
        callLiveSurface?.release()
        callLiveSurface = null
        clockJob?.cancel()
        uiScope.cancel()
        super.onDestroy()
    }

    private fun applyImmersiveFullscreen() {
        window.insetsController?.let { ctrl ->
            ctrl.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
            ctrl.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun requestRuntimePermissionsIfNeeded() {
        val required = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_ADVERTISE)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
        }
        val needed = required.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }

        if (needed.isNotEmpty()) {
            requestPermissions(needed.toTypedArray(), REQ_PERMISSIONS)
        } else {
            EchoMuseRuntime.refreshPermissions()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        EchoMuseRuntime.refreshPermissions()
    }

    private fun buildLayout() {
        rootFrame = FrameLayout(this).apply {
            setBackgroundColor(0xFF11172E.toInt())
        }

        standbyContainer = if (portraitMode) buildPortraitStandbyLayout() else buildStandbyLayout()
        callContainer = buildCallLayout()
        setupContainer = buildSetupLayout()
        settingsOverlay = buildSettingsOverlay()
        webSetupOverlay = buildWebSetupOverlay()
        detectionLogOverlay = buildDetectionLogOverlay()

        perimeterView = PerimeterFrameView(this)
        dimScrimView = View(this).apply {
            setBackgroundColor(0x66000000)
            visibility = View.GONE
            isClickable = false
        }

        rootFrame.addView(standbyContainer, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        rootFrame.addView(callContainer, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        rootFrame.addView(setupContainer, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        rootFrame.addView(settingsOverlay, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        rootFrame.addView(webSetupOverlay, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        rootFrame.addView(detectionLogOverlay, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        rootFrame.addView(perimeterView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        rootFrame.addView(dimScrimView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        setContentView(rootFrame)
        updateClockText()
    }

    private val mint = 0xFF9AF4E3.toInt()
    private val ink = 0xFF072E36.toInt()

    private fun label(value: String, size: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_PX, size.toFloat())
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        includeFontPadding = false
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun TextView.icon(id: Int, size: Int, color: Int = Color.WHITE) {
        val image = getDrawable(id)!!.mutate()
        image.setTint(color)
        image.setBounds(0, 0, size, size)
        compoundDrawablePadding = 10
        setCompoundDrawables(image, null, null, null)
    }

    // Pixel coordinates match the fixed 960 x 480 Echo Show panel.
    private fun FrameLayout.place(view: View, x: Int, y: Int, w: Int, h: Int) {
        addView(view, FrameLayout.LayoutParams(w, h).apply { leftMargin = x; topMargin = y })
    }

    private fun roundButton(id: Int, description: String, action: () -> Unit) = label("", 1).apply {
        background = roundedBg(0x12FFFFFF, 27f, 0x2BFFFFFF, 1)
        icon(id, 26)
        setPadding(14, 0, 14, 0)
        contentDescription = description
        setOnClickListener { action() }
    }

    // Round icon button whose glyph is truly centered: an ImageView
    // centered inside a FrameLayout. A compound drawable on an
    // otherwise empty TextView is drawn at the left edge instead of
    // the center (measured on the phone: the glyph sat ~25-35px left
    // of the circle center), so the portrait header buttons and the
    // portrait settings close button use this instead of roundButton.
    private fun centeredIconButton(
        id: Int,
        desc: String,
        iconPx: Int,
        radiusPx: Float,
        action: () -> Unit,
    ): FrameLayout {
        val btn = FrameLayout(this).apply {
            background = roundedBg(0x12FFFFFF, radiusPx, 0x2BFFFFFF, 1)
            contentDescription = desc
            isClickable = true
            setOnClickListener { action() }
        }
        val iv = ImageView(this).apply { setImageResource(id) }
        btn.addView(iv, FrameLayout.LayoutParams(iconPx, iconPx).apply { gravity = Gravity.CENTER })
        return btn
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            walk.touch(true)
            // Any touch while the settings are up restarts the
            // idle auto-return clock.
            if (::settingsOverlay.isInitialized && settingsOverlay.visibility == View.VISIBLE) {
                settingsLastTouchMs = System.currentTimeMillis()
            }
        }
        val handled = super.dispatchTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            walk.touch(false)
        }
        return handled
    }

    private fun buildStandbyLayout() = FrameLayout(this).apply {
        // Background slideshow layer: photo pair + black fade
        // view + readability scrim, all under everything else
        // and hidden while no photo is stored (the lake shows
        // exactly as before). The scrim sits above the photos
        // and below the panel, so the clock and cards stay
        // readable over any photo.
        val slideBack = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
        }
        place(slideBack, 0, 0, 960, 480)
        val slideFront = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
        }
        place(slideFront, 0, 0, 960, 480)
        val slideFade = View(context).apply {
            setBackgroundColor(Color.BLACK)
            alpha = 0f
            visibility = View.GONE
        }
        place(slideFade, 0, 0, 960, 480)
        val slideScrim = View(context).apply {
            setBackgroundColor(SlideshowPolicy.SCRIM_COLOR)
            visibility = View.GONE
        }
        place(slideScrim, 0, 0, 960, 480)
        slideSurfaces = listOf(SlideSurface(slideBack, slideFront, slideFade))
        slideScrims = listOf(slideScrim)
        val lake = ImageView(context).apply {
            setImageResource(R.drawable.lake)
            scaleType = ImageView.ScaleType.FIT_XY
            translationX = 55f
        }
        place(lake, -67, -34, 1094, 548)
        slideLakeViews = listOf(lake)
        val shade = View(context).apply {
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0x000A1536, 0x9E0A1536.toInt(), 0xBB0B1639.toInt()))
            alpha = 0f
        }
        place(shade, 240, 0, 720, 480)
        val panel = FrameLayout(context).apply { clipChildren = false }
        addView(panel, MATCH_PARENT, MATCH_PARENT)
        val brand = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(label("Echo Muse", 24, true).apply { icon(R.drawable.ic_wave, 34, mint) })
            micState = label("", 17, true).apply {
                setPadding(12, 0, 0, 0)
                setOnClickListener { EchoMuseRuntime.toggleSoftwareMicMuted() }
            }
            addView(micState)
        }
        panel.place(brand, 40, 28, 310, 54)
        standbyNightBtn = roundButton(R.drawable.ic_moon, "夜間モード") { EchoMuseRuntime.toggleNightDim() }
        panel.place(standbyNightBtn, 356, 28, 54, 54)
        val gear = roundButton(R.drawable.ic_gear, "設定") {
            walk.stop()
            renderSettings(EchoMuseRuntime.state.value)
            settingsOverlay.visibility = View.VISIBLE
        }
        panel.place(gear, 424, 28, 54, 54)
        val clock = FrameLayout(context).apply {
            clipChildren = false
            clockTextView = label("", 118).apply {
                typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                letterSpacing = -0.04f
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
            }
            place(clockTextView, 0, 0, 420, 140)
            dateTextView = label("", 26).apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL }
            place(dateTextView, 9, 130, 410, 40)
            pinnedNoticeView = label("", 17).apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL }
            place(pinnedNoticeView, 9, 172, 426, 36)
            // v7: "next 2 hours" precipitation panel, between the clock
            // block and the talk button. A child of the clock group so it
            // follows the burn-in walk swap.
            precipPanel = FrameLayout(context).apply {
                background = roundedBg(0x730A1536, 16f)
                visibility = View.GONE
                addView(label("これから2時間", 15, true).apply {
                    setTextColor(0xFF7DE8D4.toInt())
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                }, FrameLayout.LayoutParams(398, 20).apply { leftMargin = 16; topMargin = 7 })
                precipTextView = label("", 22).apply {
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                }
                addView(precipTextView, FrameLayout.LayoutParams(398, 32).apply { leftMargin = 16; topMargin = 27 })
            }
            place(precipPanel, 5, 214, 430, 64)
            // "What day is today": a heading plus three item
            // lines in the open space to the right of the date
            // line. The block starts at x=276: measured on the
            // real screen, the clock digits' ink ends at x=257
            // (tabular figures, so every HH:MM is the same width)
            // and the old x=240 start tucked the heading into
            // the digits' bottom-right corner. x=276 leaves a
            // clear gap from the digits and from the date text
            // (ends around x=220); the block runs to x=460,
            // clear of the calendar card at panel x=500;
            // vertically it ends at y=210, just above the
            // precipitation panel at y=214. A child of the clock
            // group, so the burn-in walk carries it with the
            // clock. Hidden until anniversary data arrives.
            annivBlock = FrameLayout(context).apply {
                clipChildren = false
                visibility = View.GONE
            }
            annivBlock.place(makeAnnivLabel(14), 0, 0, 184, 20)
            annivLines = (0 until AnniversaryPolicy.LINES_PER_PAGE).map { i ->
                val line = makeAnnivLine(19)
                annivBlock.place(line, 0, 20 + i * 28, 184, 26)
                line
            }
            place(annivBlock, 276, 106, 184, 104)
        }
        clockGroup = clock
        panel.place(clock, 35, 88, 440, 208)
        clock.pivotY = 82f
        clock.pivotX = 172f
        val portrait = FrameLayout(context).apply {
            clipChildren = false
        }
        standbyPortrait = portrait
        panel.place(portrait, 586, 24, 340, 340)
        // The faint disc behind the avatar. It used to be the
        // portrait group's own background, which could not follow
        // when the calendar card shrinks the avatar (v9.2.1 bug:
        // the disc stayed full-size and centered while the avatar
        // moved up-left). As a child view it is resized and moved
        // together with the rim/card in applyLandscapeCalendarLayout.
        val halo = View(context).apply { background = roundedBg(0x17FFFFFF, 170f) }
        standbyAvatarHalo = halo
        portrait.place(halo, 0, 0, 340, 340)
        val rim = View(context).apply { background = roundedBg(0x75FFFFFF, 162f) }
        standbyAvatarRim = rim
        portrait.place(rim, 8, 8, 324, 324)
        standbyPrimaryCard = object : FrameLayout(context) {
            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked == MotionEvent.ACTION_DOWN &&
                    kotlin.math.hypot(event.x - width / 2f, event.y - height / 2f) > width / 2f) return false
                return super.dispatchTouchEvent(event)
            }
        }.apply {
            background = roundedBg(Color.WHITE, 159f)
            outlineProvider = roundedOutline(159f)
            clipToOutline = true
            contentDescription = "Muse と話す"
        }
        portrait.place(standbyPrimaryCard, 11, 11, 318, 318)
        standbyAvatarImage = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        standbyPrimaryCard.place(standbyAvatarImage, 14, 29, 290, 290)
        standbyAvatarVideo = avatarVideo()
        standbyPrimaryCard.place(standbyAvatarVideo, 14, 29, 290, 290)
        // Weekly forecast panel under the (smaller) avatar. A child
        // of the portrait group so it follows the burn-in walk swap.
        // The heading names the selected region's area and temperature
        // point; it is set from the state in renderBoard.
        weeklyPanel = FrameLayout(context).apply {
            background = roundedBg(0x730A1536, 16f)
            visibility = View.GONE
            weeklyHeading = label("", 13).apply {
                setTextColor(0xFFB4C1DF.toInt())
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
            }
            addView(weeklyHeading, FrameLayout.LayoutParams(400, 18).apply { leftMargin = 12; topMargin = 2 })
        }
        weeklyColumns = (0 until 7).map { i ->
            val col = FrameLayout(context)
            val dateTv = label("", 15, true)
            col.place(dateTv, 0, 0, 60, 18)
            val weekdayTv = label("", 13)
            col.place(weekdayTv, 0, 17, 60, 16)
            val iconView = WeatherIconView(context)
            col.place(iconView, 17, 34, 26, 26)
            val tempsTv = label("", 14)
            col.place(tempsTv, 0, 62, 60, 18)
            weeklyPanel.place(col, 2 + i * 60, 22, 60, 84)
            WeeklyColumn(col, dateTv, weekdayTv, iconView, tempsTv)
        }
        portrait.place(weeklyPanel, -66, 352, 424, 108)
        // v9.2: calendar card between the avatar and the weekly
        // panel. A child of the portrait group, so the burn-in walk
        // carries it together with the avatar. Hidden (and the
        // avatar at full size) until a feed state worth showing
        // arrives; updateLandscapeCalendarCard owns its geometry:
        // shown, the avatar element shrinks to 208px and this card
        // takes the freed space at (-86, 198, 452, 152).
        landscapeCalCard = FrameLayout(context).apply {
            background = roundedBg(0xF21A2138.toInt(), 18f, 0xFF343E5C.toInt(), 2)
            clipChildren = true
            visibility = View.GONE
            val calTitle = label("予定", 15).apply {
                setTextColor(0xFFB4C1DF.toInt())
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
            }
            place(calTitle, 16, 6, 120, 22)
            // Day tabs at the right of the title: the card shows
            // one day at a time (today by default).
            landscapeCalTabToday = label("今日", 15).apply {
                gravity = Gravity.CENTER
                setOnClickListener { selectCalTab(0) }
            }
            place(landscapeCalTabToday, 292, 6, 68, 22)
            landscapeCalTabTomorrow = label("明日", 15).apply {
                gravity = Gravity.CENTER
                setOnClickListener { selectCalTab(1) }
            }
            place(landscapeCalTabTomorrow, 364, 6, 68, 22)
            landscapeCalViewport = FrameLayout(context).apply { clipChildren = true }
            addView(
                landscapeCalViewport,
                FrameLayout.LayoutParams(420, 112).apply { leftMargin = 16; topMargin = 34 },
            )
            landscapeCalRows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            landscapeCalViewport.addView(
                landscapeCalRows,
                FrameLayout.LayoutParams(420, WRAP_CONTENT),
            )
            // Overflow hints: a bottom fade inside the viewport and
            // a thin scrollbar on the card's right edge. Both stay
            // hidden unless the rows overflow (see the scroll job).
            landscapeCalFade = View(context).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(0x001A2138, 0xF21A2138.toInt()),
                )
                visibility = View.GONE
            }
            addView(
                landscapeCalFade,
                FrameLayout.LayoutParams(420, 22).apply { leftMargin = 16; topMargin = 124 },
            )
            landscapeCalThumb = View(context).apply {
                background = roundedBg(0x96FFFFFF.toInt(), 2f)
                visibility = View.GONE
            }
            addView(
                landscapeCalThumb,
                FrameLayout.LayoutParams(5, 40).apply { leftMargin = 442; topMargin = 40 },
            )
        }
        portrait.place(landscapeCalCard, -86, 198, 452, 152)
        // Destination chat nameplate: a small pill straddling the
        // avatar disc's bottom edge, so which chat voice calls
        // land in reads at a glance. A child of the portrait
        // group (added last, so it draws on top), it follows the
        // burn-in walk with the avatar; the calendar-shrink
        // layout re-straddles it on the smaller disc.
        destPlateCenterX = 170
        destPlateBottomY = 329
        destPlateHeight = 30
        destPlatePadH = 14
        destPlateMinW = 110
        destPlateMaxW = 330
        destLabelView = makeDestPlate(15, 15f)
        portrait.addView(destLabelView, FrameLayout.LayoutParams(110, 30))
        layoutDestPlate()
        standbyPrimaryTitle = label("", 23, true).apply {
            setTextColor(ink)
            setPadding(44, 0, 44, 0)
        }
        standbyPrimaryCard.addView(standbyPrimaryTitle, MATCH_PARENT, MATCH_PARENT)
        talk = label("", 25, true).apply {
            setTextColor(ink)
            setOnClickListener { standbyPrimaryCard.performClick() }
        }
        panel.place(talk, 40, 372, 438, 74)
        walk = StandbyMotion(panel, lake, shade, portrait, clock, talk, listOf(gear, standbyNightBtn, brand))
        // Bottom info band (weather advisories/warnings marquee),
        // fixed outside the moving panel. Hidden unless there is info.
        infoBand = InfoBandView(context)
        place(infoBand, 0, 444, 960, 36)
    }

    // ---- v9 portrait (phone) standby layout ----
    // Widget-style vertical stack of cards, built only when the
    // display is taller than wide. Cards insert/remove themselves
    // and everything below shifts (LinearLayout), so no band-offset
    // juggling like the fixed landscape layout needs. The shared
    // render code drives the same fields (clock, avatar, talk,
    // precip panel, weekly columns, warning band) in both layouts.
    // Sizes follow the approved mock at a 1080px-wide reference and
    // scale with the actual width.
    private fun buildPortraitStandbyLayout(): FrameLayout {
        val dm = resources.displayMetrics
        val u = dm.widthPixels / 1080f
        fun px(v: Int): Int = (v * u).toInt()
        val cardBg = 0xE61B2342.toInt()
        val root = FrameLayout(this)
        // Background slideshow layer behind the card stack
        // (plus a second surface inside the hero card, added
        // below): hidden while no photo is stored, so the phone
        // standby looks exactly as before.
        val slideBack = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
        }
        val slideFront = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
        }
        val slideFade = View(this).apply {
            setBackgroundColor(Color.BLACK)
            alpha = 0f
            visibility = View.GONE
        }
        val slideScrim = View(this).apply {
            setBackgroundColor(SlideshowPolicy.SCRIM_COLOR)
            visibility = View.GONE
        }
        root.addView(slideBack, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(slideFront, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(slideFade, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(slideScrim, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        val stack = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(stack, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        stack.setPadding(px(40), px(30), px(40), px(40))
        fun addToStack(view: View, heightPx: Int, bottomPx: Int) {
            view.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, heightPx)
                .apply { bottomMargin = bottomPx }
            stack.addView(view)
        }

        // Header: brand + mic state on the left, night / settings
        // round buttons on the right.
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val brand = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        brand.addView(label("Echo Muse", px(40), true).apply {
            icon(R.drawable.ic_wave, px(52), mint)
            gravity = Gravity.CENTER_VERTICAL
        })
        micState = label("", px(30), true).apply {
            setPadding(px(16), 0, 0, 0)
            setOnClickListener { EchoMuseRuntime.toggleSoftwareMicMuted() }
        }
        brand.addView(micState)
        header.addView(brand, LinearLayout.LayoutParams(WRAP_CONTENT, MATCH_PARENT))
        header.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        // The moon glyph occupies a smaller fraction of its vector
        // viewport than the gear glyph (~85% vs ~91% measured), so
        // the moon gets a slightly larger box to match the gear's
        // visual size.
        val nightBtn = centeredIconButton(R.drawable.ic_moon, "夜間モード", px(46), px(44).toFloat()) {
            EchoMuseRuntime.toggleNightDim()
        }
        portraitNightIcon = nightBtn.getChildAt(0) as ImageView
        standbyNightBtn = nightBtn
        header.addView(standbyNightBtn, LinearLayout.LayoutParams(px(96), px(96)).apply { marginEnd = px(20) })
        val gearBtn = centeredIconButton(R.drawable.ic_gear, "設定", px(44), px(44).toFloat()) {
            renderSettings(EchoMuseRuntime.state.value)
            settingsOverlay.visibility = View.VISIBLE
        }
        header.addView(gearBtn, LinearLayout.LayoutParams(px(96), px(96)))
        addToStack(header, px(110), px(24))

        // Hero card: lake background, big clock, avatar circle.
        val hero = FrameLayout(this).apply {
            background = roundedBg(0xFF0A1536.toInt(), px(42).toFloat())
            outlineProvider = roundedOutline(px(42).toFloat())
            clipToOutline = true
        }
        val lake = ImageView(this).apply {
            setImageResource(R.drawable.lake)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        hero.addView(lake, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        // The hero card is the portrait standby's dominant
        // surface, so it carries its own slideshow surface over
        // the lake (the lake returns when the last photo goes).
        // The hero's shade gradient below stays on top for
        // readability.
        val heroSlideBack = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
        }
        val heroSlideFront = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
        }
        val heroSlideFade = View(this).apply {
            setBackgroundColor(Color.BLACK)
            alpha = 0f
            visibility = View.GONE
        }
        hero.addView(heroSlideBack, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        hero.addView(heroSlideFront, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        hero.addView(heroSlideFade, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        val shadeView = View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xB30A1536.toInt(), 0x000A1536),
            )
        }
        hero.addView(shadeView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        clockTextView = label("", px(190)).apply {
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            letterSpacing = -0.04f
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
        }
        hero.place(clockTextView, px(48), px(36), px(600), px(210))
        dateTextView = label("", px(46)).apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL }
        hero.place(dateTextView, px(52), px(258), px(560), px(60))
        heroCityText = label("", px(42)).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setTextColor(0xFFD4DAEF.toInt())
        }
        hero.place(heroCityText, px(52), px(330), px(560), px(56))
        pinnedNoticeView = label("", px(30)).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setTextColor(0xFFFF949A.toInt())
        }
        hero.place(pinnedNoticeView, px(52), px(398), px(580), px(48))
        val avatarFrame = FrameLayout(this).apply { clipChildren = false }
        standbyPortrait = avatarFrame
        hero.place(avatarFrame, px(648), px(80), px(330), px(330))
        val rim = View(this).apply { background = roundedBg(0x75FFFFFF, px(165).toFloat()) }
        avatarFrame.place(rim, 0, 0, px(330), px(330))
        standbyPrimaryCard = object : FrameLayout(this) {
            override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                // Same circular touch guard as the landscape card:
                // touches outside the disc fall through to the
                // burn-in walk (unused on the phone) instead of
                // starting a call.
                if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                    val dx = ev.x - width / 2f
                    val dy = ev.y - height / 2f
                    if (kotlin.math.hypot(dx, dy) > width / 2f) return false
                }
                return super.dispatchTouchEvent(ev)
            }
        }.apply {
            background = roundedBg(Color.WHITE, px(159).toFloat())
            outlineProvider = roundedOutline(px(159).toFloat())
            clipToOutline = true
            contentDescription = "Muse と話す"
        }
        avatarFrame.place(standbyPrimaryCard, px(10), px(10), px(310), px(310))
        standbyAvatarImage = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        standbyPrimaryCard.place(standbyAvatarImage, px(12), px(24), px(286), px(286))
        standbyAvatarVideo = avatarVideo()
        standbyPrimaryCard.place(standbyAvatarVideo, px(12), px(24), px(286), px(286))
        standbyPrimaryTitle = label("", px(40), true).apply {
            setTextColor(ink)
            setPadding(px(30), 0, px(30), 0)
        }
        standbyPrimaryCard.addView(standbyPrimaryTitle, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        // Destination chat nameplate: a small pill straddling
        // the avatar disc's bottom edge (disc at (10,10,310) in
        // this frame), so which chat voice calls land in reads
        // at a glance. A child of the avatar frame, added after
        // the card so it draws on top.
        destPlateCenterX = px(165)
        // The plate sits fully ON the disc, its bottom edge
        // (frame y=313) just above the disc's bottom edge
        // (frame y=320). It used to straddle the rim, and the
        // part of the pill below the rim was hidden behind the
        // hero's lower layers — the pill's bottom border never
        // showed. On the disc the whole frame, border included,
        // stays visible; the text also clears the pill's lower
        // edge (the phone's font ink reaches past the layout
        // box, see makeDestPlate).
        destPlateBottomY = px(290)
        destPlateHeight = px(46)
        destPlatePadH = px(22)
        destPlateMinW = px(170)
        destPlateMaxW = px(600)
        destLabelView = makeDestPlate(px(30), px(23).toFloat())
        avatarFrame.addView(destLabelView, FrameLayout.LayoutParams(px(170), px(46)))
        layoutDestPlate()
        addToStack(hero, px(500), px(30))
        clockGroup = hero

        // "What day is today": a heading plus three anniversary
        // lines directly above the talk button. A plain stack
        // item (no card background), so with no data it
        // collapses out of the stack entirely and the layout is
        // exactly as before.
        annivBlock = FrameLayout(this).apply { visibility = View.GONE }
        annivBlock.place(makeAnnivLabel(px(30)), px(8), 0, px(984), px(44))
        annivLines = (0 until AnniversaryPolicy.LINES_PER_PAGE).map { i ->
            val line = makeAnnivLine(px(38))
            annivBlock.place(line, px(8), px(48) + i * px(56), px(984), px(52))
            line
        }
        addToStack(annivBlock, px(216), px(24))

        // Talk button (full-width pill; renderStandby styles it).
        talk = label("", px(54), true).apply {
            setTextColor(ink)
            setOnClickListener { standbyPrimaryCard.performClick() }
        }
        addToStack(talk, px(124), px(30))

        slideSurfaces = listOf(
            SlideSurface(slideBack, slideFront, slideFade),
            SlideSurface(heroSlideBack, heroSlideFront, heroSlideFade),
        )
        slideScrims = listOf(slideScrim)
        slideLakeViews = listOf(lake)

        // Warning card: the shared InfoBandView, shown as a static
        // rounded card by restartBand's portrait branch.
        infoBand = InfoBandView(this)
        infoBand.label.isSingleLine = false
        infoBand.label.gravity = Gravity.CENTER
        infoBand.label.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(40).toFloat())
        infoBand.visibility = View.GONE
        addToStack(infoBand, px(132), px(30))

        // Today's weather card (precipitation panel lives inside).
        weatherCard = FrameLayout(this).apply {
            background = roundedBg(cardBg, px(42).toFloat(), 0x2BFFFFFF, 1)
            visibility = View.GONE
        }
        todayHeading = label("今日の天気", px(36)).apply {
            setTextColor(0xFFB4C1DF.toInt())
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
        }
        weatherCard.place(todayHeading, px(40), px(26), px(920), px(48))
        todayIcon = WeatherIconView(this)
        weatherCard.place(todayIcon, px(40), px(92), px(120), px(120))
        // The condition and temperature texts are single-line,
        // always: at the old sizes the longest condition
        // (晴れ時々くもり) and "最高 15°" wrapped inside their
        // fixed-height boxes on the phone's font, and the
        // wrapped second line was clipped at the box's lower
        // edge. Slightly smaller sizes keep every text on one
        // line, and the font padding stays in the layout (the
        // nameplate's lesson) so glyph bottoms keep clear of
        // the box edge.
        todayCondText = label("", px(56), true).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            isSingleLine = true
            includeFontPadding = true
        }
        weatherCard.place(todayCondText, px(180), px(92), px(430), px(120))
        todayTempMaxText = label("", px(48), true).apply {
            setTextColor(0xFFFFAB91.toInt())
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            isSingleLine = true
            includeFontPadding = true
        }
        weatherCard.place(todayTempMaxText, px(595), px(92), px(200), px(120))
        todayTempMinText = label("", px(48), true).apply {
            setTextColor(0xFF8ECBFF.toInt())
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            isSingleLine = true
            includeFontPadding = true
        }
        weatherCard.place(todayTempMinText, px(800), px(92), px(165), px(120))
        val divider = View(this).apply { setBackgroundColor(0x21FFFFFF) }
        weatherCard.place(divider, px(40), px(236), px(920), px(2))
        precipPanel = FrameLayout(this).apply { visibility = View.GONE }
        val precipTitle = label("これから2時間", px(34), true).apply {
            setTextColor(0xFF7DE8D4.toInt())
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
        }
        precipPanel.place(precipTitle, 0, 0, px(600), px(44))
        precipTextView = label("", px(44)).apply {
            gravity = Gravity.START or Gravity.TOP
            isSingleLine = false
        }
        precipPanel.place(precipTextView, 0, px(50), px(920), px(96))
        weatherCard.place(precipPanel, px(40), px(256), px(920), px(150))
        addToStack(weatherCard, px(430), px(30))

        // Weekly forecast card (shared panel/columns).
        weeklyPanel = FrameLayout(this).apply {
            background = roundedBg(cardBg, px(42).toFloat(), 0x2BFFFFFF, 1)
            visibility = View.GONE
        }
        weeklyHeading = label("週間予報", px(34)).apply {
            setTextColor(0xFFB4C1DF.toInt())
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
        }
        weeklyPanel.place(weeklyHeading, px(40), px(24), px(920), px(44))
        val colW = px(131)
        weeklyColumns = (0 until 7).map { i ->
            val col = FrameLayout(this)
            val weekdayTv = label("", px(40), true)
            col.place(weekdayTv, 0, 0, colW, px(52))
            val dateTv = label("", px(26)).apply { setTextColor(0xFFB4C1DF.toInt()) }
            col.place(dateTv, 0, px(54), colW, px(36))
            val iconView = WeatherIconView(this)
            col.place(iconView, (colW - px(72)) / 2, px(96), px(72), px(72))
            val tempsTv = label("", px(32))
            col.place(tempsTv, 0, px(176), colW, px(44))
            weeklyPanel.place(col, px(40) + i * colW, px(80), colW, px(224))
            WeeklyColumn(col, dateTv, weekdayTv, iconView, tempsTv)
        }
        addToStack(weeklyPanel, px(330), px(30))

        // Calendar card (ICS). Hidden — frame and all — while no
        // feed is configured; updateCalendarCard rebuilds the rows
        // (events / 今日の予定無し / 取得失敗) and resizes the card.
        calendarCard = FrameLayout(this).apply {
            background = roundedBg(cardBg, px(42).toFloat(), 0x2BFFFFFF, 1)
            visibility = View.GONE
        }
        val calTitle = label("予定", px(36)).apply {
            setTextColor(0xFFB4C1DF.toInt())
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
        }
        calendarCard.place(calTitle, px(40), px(26), px(300), px(48))
        // Day tabs at the right of the title: the card shows one
        // day at a time (today by default), same as the Echo's
        // landscape card.
        portraitCalTabToday = label("今日", px(34)).apply {
            gravity = Gravity.CENTER
            setOnClickListener { selectCalTab(0) }
        }
        calendarCard.place(portraitCalTabToday, px(620), px(26), px(170), px(48))
        portraitCalTabTomorrow = label("明日", px(34)).apply {
            gravity = Gravity.CENTER
            setOnClickListener { selectCalTab(1) }
        }
        calendarCard.place(portraitCalTabTomorrow, px(800), px(26), px(170), px(48))
        calendarRows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        calendarCard.addView(
            calendarRows,
            FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                leftMargin = px(40)
                topMargin = px(86)
                rightMargin = px(40)
            },
        )
        addToStack(calendarCard, px(120), px(30))

        walk = StandbyMotion(stack, lake, shadeView, avatarFrame, hero, talk, listOf(standbyNightBtn, gearBtn, brand))
        return root
    }

    /** Portrait-only board extras: the hero city/temperature line
     *  and today's weather card, driven from renderBoard. */
    private fun renderPortraitBoardExtras(st: EchoMuseUiState) {
        val board = st.board
        val region = st.boardRegion
        val enabled = st.boardEnabled && region != null
        val heroText = when {
            !enabled || region == null -> ""
            board.currentTempC != null -> region.cityName + "　" + board.currentTempC + "°"
            else -> region.cityName
        }
        if (heroCityText.text.toString() != heroText) heroCityText.text = heroText
        val today = if (enabled) board.weekly.firstOrNull() else null
        val showWeather = enabled && (today != null || board.precipText != null)
        weatherCard.visibility = if (showWeather) View.VISIBLE else View.GONE
        if (showWeather && today != null) {
            todayIcon.kind = weatherKind(today.weatherCode)
            val cond = weatherText(today.weatherCode)
            if (todayCondText.text.toString() != cond) todayCondText.text = cond
            val maxT = if (today.tempMax != null) "最高 ${today.tempMax}°" else ""
            val minT = if (today.tempMin != null) "最低 ${today.tempMin}°" else ""
            if (todayTempMaxText.text.toString() != maxT) todayTempMaxText.text = maxT
            if (todayTempMinText.text.toString() != minT) todayTempMinText.text = minT
            // AMeDAS actuals (after 17:00) in light orange, like
            // the landscape weekly column.
            val actualColor = 0xFFFFB37A.toInt()
            todayTempMaxText.setTextColor(if (today.tempsActual) actualColor else 0xFFFFAB91.toInt())
            todayTempMinText.setTextColor(if (today.tempsActual) actualColor else 0xFF8ECBFF.toInt())
        }
        updateCalendarCard()
    }

    /** Rebuilds the calendar card's rows from the current state.
     *  The display follows the fetch status (see calendarCardDisplay):
     *  hidden only while no ICS address is set (or the first fetch
     *  has not resolved yet); a failed fetch shows 取得失敗 in the
     *  frame; otherwise the selected day tab's rows (see
     *  calendarTabDisplay) — one day at a time, today by default. */
    private fun updateCalendarCard() {
        if (!portraitMode || !::calendarCard.isInitialized) return
        val st = EchoMuseRuntime.state.value
        val zone = java.time.ZoneId.systemDefault()
        val nowLdt = LocalDateTime.now()
        val today = nowLdt.toLocalDate()
        val selected = calTabSelectedDate(today)
        val groups = if (st.calendarIcsSet) {
            bucketizeCalendarEvents(st.calendarEvents, nowLdt, zone)
        } else {
            emptyList()
        }
        val display = calendarCardDisplay(st.calendarFetchStatus, groups, today)
        val key = today.toString() + "|" + st.calendarFetchStatus.name + "|tab=" + selected + "|" +
            groups.joinToString("|") { g ->
                g.dayLabel + g.events.joinToString(",") { e -> e.startMs.toString() + ":" + e.summary }
            }
        if (key == lastCalendarKey) return
        lastCalendarKey = key
        calendarRows.removeAllViews()
        if (display is CalendarCardDisplay.Hidden) {
            calendarCard.visibility = View.GONE
            return
        }
        val u = resources.displayMetrics.widthPixels / 1080f
        fun px(v: Int): Int = (v * u).toInt()
        styleCalTab(portraitCalTabToday, calTabOffset == 0, px(24).toFloat())
        styleCalTab(portraitCalTabTomorrow, calTabOffset == 1, px(24).toFloat())
        var rows = 0
        fun noteRow(text: String, color: Int) {
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(
                label(text, px(38)).apply {
                    setTextColor(color)
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                },
                LinearLayout.LayoutParams(0, px(64), 1f),
            )
            calendarRows.addView(row)
            rows++
        }
        when (display) {
            is CalendarCardDisplay.Hidden -> Unit
            is CalendarCardDisplay.FetchFailed ->
                noteRow("取得失敗", 0xFFFF949A.toInt())
            is CalendarCardDisplay.Events -> {
                when (val tab = calendarTabDisplay(display.groups, selected, today)) {
                    is CalendarTabDisplay.Events -> {
                        val dayStartMs = tab.group.date.atStartOfDay(zone).toInstant().toEpochMilli()
                        for (e in tab.group.events) {
                            if (rows >= 6) break
                            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
                            // All-day events get a faint mint wash
                            // across the row, like the landscape
                            // card, so they read as day-spanning at
                            // a glance; the 終日 label stays.
                            if (e.allDay) {
                                row.setPadding(px(12), 0, px(12), 0)
                                row.background = roundedBg(0x2A3DD598, px(14).toFloat(), 0, 0)
                            }
                            row.addView(
                                label(calendarTimeLabel(e, dayStartMs, zone), px(36)).apply {
                                    setTextColor(0xFFB4C1DF.toInt())
                                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                                    isSingleLine = true
                                    ellipsize = android.text.TextUtils.TruncateAt.END
                                },
                                LinearLayout.LayoutParams(px(270), px(64)),
                            )
                            row.addView(
                                label(e.summary, px(38)).apply {
                                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                                    ellipsize = android.text.TextUtils.TruncateAt.END
                                },
                                LinearLayout.LayoutParams(0, px(64), 1f),
                            )
                            calendarRows.addView(row)
                            rows++
                        }
                    }
                    is CalendarTabDisplay.Empty -> noteRow(tab.label, Color.WHITE)
                }
            }
        }
        val lp = calendarCard.layoutParams as LinearLayout.LayoutParams
        val newH = px(86) + rows * px(64) + px(26)
        if (lp.height != newH) {
            lp.height = newH
            calendarCard.layoutParams = lp
        }
        calendarCard.visibility = View.VISIBLE
    }

    /** Charge-priority monitor (portrait only, ~15s cadence from
     *  the clock job). While the phone is plugged in but the battery
     *  level is still falling versus a sample at least 4 minutes
     *  old, the charge is losing to the display: cap the window
     *  brightness (applied in renderState) until it recovers. The
     *  plug-side 40%/80% charge loop is untouched. */
    private fun tickBatteryMonitor() {
        val now = System.currentTimeMillis()
        if (now - lastBatterySampleMs < 15_000L) return
        lastBatterySampleMs = now
        try {
            val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            if (level < 0 || scale <= 0) return
            val pct = level * 100 / scale
            batterySamples.addLast(Triple(now, pct, plugged))
            while (batterySamples.size > 24) batterySamples.removeFirst()
            val ref = batterySamples.firstOrNull { now - it.first >= 240_000L }
            val draining = plugged && ref != null && ref.third && pct < ref.second
            if (draining != chargeCapActive) {
                chargeCapActive = draining
                EchoMuseRuntime.diagLog("Diag: ChargePriority cap -> " + draining + " (level=" + pct + "%)")
                lastChargeCapApplied = null
                renderState(EchoMuseRuntime.state.value)
            }
        } catch (_: Exception) {
            // Battery sampling is best-effort only.
        }
    }

    private fun buildCallLayout() = FrameLayout(this).apply {
        visibility = View.GONE
        setBackgroundColor(0xFF11172E.toInt())
        callName = label("", 24, true).apply {
            gravity = Gravity.CENTER_VERTICAL
            icon(R.drawable.ic_wave, 34, mint)
        }
        place(callName, 484, 28, 276, 54)
        callRemainingText = label("", 28, true).apply {
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            setPadding(16, 0, 16, 0)
            background = roundedBg(0xB3000000.toInt(), 20f)
            visibility = View.INVISIBLE
        }
        place(callRemainingText, 24, 8, 248, 40)
        val orb = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = 396f
            setGradientCenter(.65f, .28f)
            colors = intArrayOf(0xFFD3FFF7.toInt(), 0xFF47C9D6.toInt(), 0xFF6158C7.toInt(), 0xFFFFABAF.toInt())
        }
        val callBodyFrame = FrameLayout(context).apply {
            outlineProvider = roundedOutline(210f)
            clipToOutline = true
        }
        place(callBodyFrame, 30, 30, 420, 420)
        callLiveVideoView = TextureView(context).apply {
            visibility = View.GONE
            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                    callLiveSurface?.release()
                    val surf = Surface(st)
                    callLiveSurface = surf
                    EchoMuseRuntime.attachVideoSurface(surf)
                    if (lastLiveVideoW > 0 && lastLiveVideoH > 0) {
                        applyAspectFitMatrix(callLiveVideoView, lastLiveVideoW, lastLiveVideoH)
                    }
                }

                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                    if (lastLiveVideoW > 0 && lastLiveVideoH > 0) {
                        applyAspectFitMatrix(callLiveVideoView, lastLiveVideoW, lastLiveVideoH)
                    }
                }

                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                    EchoMuseRuntime.attachVideoSurface(null)
                    callLiveSurface?.release()
                    callLiveSurface = null
                    return true
                }

                override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
            }
        }
        val videoBackdrop = View(context).apply { setBackgroundColor(Color.WHITE) }
        callBodyFrame.addView(videoBackdrop, MATCH_PARENT, MATCH_PARENT)
        callBodyFrame.place(callLiveVideoView, 35, 35, 350, 350)
        callAvatarImage = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.WHITE)
        }
        callBodyFrame.place(callAvatarImage, 19, 38, 382, 382)
        callAvatarVideo = avatarVideo()
        callBodyFrame.place(callAvatarVideo, 19, 38, 382, 382)
        stageVisualizer = StageVisualizerView(context).apply { background = orb }
        callBodyFrame.addView(stageVisualizer, MATCH_PARENT, MATCH_PARENT)
        callHeaderText = label("", 23, true).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setTextColor(mint)
        }
        place(callHeaderText, 484, 88, 436, 58)
        captionScrollView = ScrollView(context).apply {
            setPadding(0, 6, 0, 6)
            isVerticalScrollBarEnabled = true
            setOnTouchListener { _, ev ->
                if (ev.action == MotionEvent.ACTION_MOVE || ev.action == MotionEvent.ACTION_DOWN) {
                    userScrolledUp = true
                    jumpLatestBtn.visibility = View.VISIBLE
                    scheduleAutoScrollResume()
                }
                false
            }
            captionTextView = TextView(context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
                setLineSpacing(dp(6).toFloat(), 1.15f)
                setTextColor(0xFFFFFFFF.toInt())
            }
            addView(captionTextView, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        place(captionScrollView, 484, 146, 436, 220)
        jumpLatestBtn = TextView(context).apply {
            text = "↓ 最新へ"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF0B0E14.toInt())
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = roundedBg(0xFF38BDF8.toInt(), dp(20).toFloat())
            visibility = View.GONE
            setOnClickListener {
                userScrolledUp = false
                visibility = View.GONE
                captionScrollView.post { captionScrollView.fullScroll(View.FOCUS_DOWN) }
            }
        }
        place(jumpLatestBtn, 755, 308, 160, 54)
        bargeInBtn = label("割り込む", 22, true).apply {
            setTextColor(ink)
            background = roundedBg(mint, 32f)
            setOnClickListener {
                if (EchoMuseRuntime.state.value.callPhase == CallPhase.SPEAKING) EchoMuseRuntime.bargeInCall()
            }
        }
        place(bargeInBtn, 484, 382, 190, 64)
        val hangup = label("終了", 23, true).apply {
            background = roundedBg(0xFFFA686D.toInt(), 32f)
            setTextColor(0xFF240D14.toInt())
            icon(R.drawable.ic_phone, 26, 0xFF240D14.toInt())
            setPadding(33, 0, 33, 0)
            setOnClickListener { EchoMuseRuntime.hangupCall() }
        }
        place(hangup, 766, 382, 154, 64)
        callRemainingText.bringToFront()
    }

    private fun buildSetupLayout() = FrameLayout(this).apply {
        visibility = View.GONE
        setupStepHeader = label("", 30, true).apply { gravity = Gravity.CENTER_VERTICAL }
        place(setupStepHeader, 40, 28, 750, 54)
        setupCloseBtn = roundButton(R.drawable.ic_close, "待機へ戻る") { EchoMuseRuntime.openSetupStep(null) }
        place(setupCloseBtn, 866, 28, 54, 54)
        setupTitle = label("", 26, true)
        place(setupTitle, 40, 94, 880, 44)
        setupStatus = label("", 20).apply { setTextColor(mint) }
        place(setupStatus, 40, 140, 880, 74)
        setupHelpTitle = label("", 20, true)
        place(setupHelpTitle, 40, 218, 880, 36)
        setupHelp = label("", 19).apply {
            setTextColor(0xFFD4DAEF.toInt())
            setLineSpacing(6f, 1f)
        }
        place(setupHelp, 40, 256, 880, 108)
        val actions = LinearLayout(context).apply { gravity = Gravity.CENTER }
        setupSecondaryBtn = label("", 20, true).apply {
            background = roundedBg(0x12FFFFFF, 30f, 0x2BFFFFFF, 1)
            setPadding(26, 0, 26, 0)
        }
        actions.addView(setupSecondaryBtn, LinearLayout.LayoutParams(WRAP_CONTENT, 60).apply { marginEnd = 16 })
        setupPrimaryBtn = label("", 20, true).apply {
            setTextColor(ink)
            setPadding(30, 0, 30, 0)
        }
        actions.addView(setupPrimaryBtn, WRAP_CONTENT, 60)
        place(actions, 40, 380, 880, 60)
    }

    private fun buildSettingsOverlay() = FrameLayout(this).apply {
        val overlay = this
        setBackgroundColor(0xFF11172E.toInt())
        visibility = View.GONE
        isClickable = true
        // Layout metrics. The landscape Echo canvas is a fixed
        // 960x480 and keeps the exact sizes below; on a portrait
        // phone the overlay fills the whole screen and every size
        // scales with the display width (same 1080px reference as
        // the portrait standby) so rows, text and touch targets
        // feel phone-sized instead of a small landscape window
        // floating at the top-left.
        val dm = resources.displayMetrics
        val pu = if (portraitMode) dm.widthPixels / 1080f else 1f
        fun spx(v: Int): Int = if (portraitMode) (v * pu).toInt() else v
        val canvasW = if (portraitMode) dm.widthPixels else 960
        val canvasH = if (portraitMode) dm.heightPixels else 480
        val marginX = if (portraitMode) spx(56) else 40
        val contentW = canvasW - marginX * 2
        val titleSize = if (portraitMode) spx(52) else 30
        val headerY = if (portraitMode) spx(48) else 28
        val headerH = if (portraitMode) spx(84) else 54
        val closeSize = if (portraitMode) spx(96) else 54
        val rowTitleSize = if (portraitMode) spx(40) else 22
        val rowH = if (portraitMode) spx(100) else 38
        val rowPitch = if (portraitMode) spx(130) else 46
        val firstRowY = if (portraitMode) spx(176) else 96
        val optTextSize = if (portraitMode) spx(36) else 19
        val optH = if (portraitMode) spx(76) else 36
        val optPadX = if (portraitMode) spx(36) else 24
        val optPadCompact = if (portraitMode) spx(24) else 16
        val optMargin = if (portraitMode) spx(20) else 14
        val optRadius = if (portraitMode) spx(38).toFloat() else 24f
        val statusSize = if (portraitMode) spx(32) else 17
        val switchW = if (portraitMode) spx(150) else 80
        val switchH = if (portraitMode) spx(72) else 36
        val switchMinW = if (portraitMode) spx(130) else 70
        // Portrait line count: the 13 setting rows plus the
        // portrait-only continuation lines (mode note, sensitivity,
        // pair status, session-limit second line, destination
        // buttons, slideshow buttons) = 18 lines, last index 17.
        val contentH = if (portraitMode) firstRowY + rowPitch * 17 + rowH + spx(70) else 726
        // Rows live in a scrollable content frame so the list can
        // grow past the 480px-tall landscape canvas (v9 adds the
        // calendar row at the bottom); the header stays pinned
        // above it and the first rows keep their exact positions.
        val content = FrameLayout(context)
        val scroll = ScrollView(context)
        scroll.addView(content, FrameLayout.LayoutParams(canvasW, contentH))
        place(scroll, 0, 0, canvasW, canvasH)
        // Opaque strip behind the pinned header so scrolled rows
        // do not slide under the title and close button (the title
        // band ends above firstRowY, so the first row never touches
        // it either).
        place(View(context).apply { setBackgroundColor(0xFF11172E.toInt()) }, 0, 0, canvasW, firstRowY)
        place(label("設定", titleSize, true), marginX, headerY, if (portraitMode) spx(240) else 62, headerH)
        if (portraitMode) {
            place(
                centeredIconButton(R.drawable.ic_close, "閉じる", spx(44), spx(48).toFloat()) {
                    overlay.visibility = View.GONE
                },
                canvasW - marginX - closeSize, headerY + (headerH - closeSize) / 2, closeSize, closeSize,
            )
        } else {
            place(roundButton(R.drawable.ic_close, "閉じる") { overlay.visibility = View.GONE }, 866, 28, 54, 54)
        }
        var rowIndex = 0
        // divider=false makes the row a continuation line of the
        // group above it (portrait two-line groups): no separator
        // is drawn above it, so the group reads as one block.
        fun row(title: String, divider: Boolean = true): LinearLayout {
            val y = firstRowY + rowIndex * rowPitch
            rowIndex++
            val line = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
            line.addView(label(title, rowTitleSize).apply { gravity = Gravity.CENTER_VERTICAL }, LinearLayout.LayoutParams(0, rowH, 1f))
            content.place(line, marginX, y, contentW, rowH)
            if (divider && y > firstRowY) content.place(View(context).apply { setBackgroundColor(0x21FFFFFF) }, marginX, y, contentW, 1)
            return line
        }
        fun LinearLayout.option(name: String, padX: Int = optPadX, action: () -> Unit): TextView {
            val button = label(name, optTextSize, true).apply {
                setPadding(padX, 0, padX, 0)
                background = roundedBg(0x12FFFFFF, optRadius, 0x2BFFFFFF, 1)
                setOnClickListener { action() }
            }
            addView(button, LinearLayout.LayoutParams(WRAP_CONTENT, optH).apply { marginStart = optMargin })
            return button
        }
        // Call path setting. The 音声/映像 choice is the path
        // for calls to the main chat; a call to a destination
        // side chat always takes the video path (the only one
        // that can carry the destination in SDK v0.1.0), which
        // the note line under / beside the label says.
        val modes = row("メイン宛ての経路")
        val modeNote = label("サイドチャット宛ては常に映像経路", statusSize).apply { setTextColor(0xFFB4C1DF.toInt()) }
        if (portraitMode) {
            row("", divider = false).addView(modeNote)
        } else {
            modes.addView(modeNote)
        }
        modeButtons = listOf("音声", "映像").mapIndexed { index, name ->
            modes.option(name) {
                if (EchoMuseRuntime.state.value.videoCallEnabled != (index == 1)) EchoMuseRuntime.toggleVideoCallMode()
            }
        }
        wakeSwitch = android.widget.Switch(context).apply {
            contentDescription = "Hey Muse の音声待受"
            thumbTintList = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(mint, Color.LTGRAY))
            switchMinWidth = switchMinW
            setOnClickListener { EchoMuseRuntime.setWakeWordEnabled(isChecked) }
        }
        // Wake word and its sensitivity form one group. Landscape
        // keeps them on a single row: label, then the control
        // group (the on/off toggle first, then the sensitivity
        // caption and its chips) right-aligned like every other
        // row -- the title label keeps its weight and pushes the
        // group to the right end, the label text itself staying
        // left-aligned. Portrait is too narrow for all of it on
        // one line, so the group takes two lines with no divider
        // between them: label + toggle on the first, caption +
        // chips (right-aligned) on the second. While the toggle
        // is off the chips are dimmed and disabled (see
        // renderSettings).
        val wake = row("Hey Muse で呼び出す")
        wake.addView(wakeSwitch, switchW, switchH)
        val sensitivityLine = if (portraitMode) row("", divider = false) else wake
        sensitivityCaption = label("感度", statusSize).apply { setTextColor(0xFFB4C1DF.toInt()) }
        sensitivityLine.addView(sensitivityCaption, LinearLayout.LayoutParams(WRAP_CONTENT, rowH).apply { marginStart = optMargin })
        sensitivityButtons = mapOf(WakeSensitivity.LOW to "低", WakeSensitivity.DEFAULT to "標準",
            WakeSensitivity.HIGH to "高").mapValues { (level, name) ->
            sensitivityLine.option(name, optPadCompact) { EchoMuseRuntime.setWakeSensitivity(level) }
        }
        // Pairing: landscape is one row (label, status, button).
        // Portrait splits it the same way as the wake group --
        // label + re-pair button on the first line, the status
        // text on its own divider-less second line -- so neither
        // the label nor the status is squeezed off the row.
        val pairing = row("Bluetooth ペアリング")
        pairStatus = label("", statusSize).apply { setTextColor(0xFFB4C1DF.toInt()) }
        if (portraitMode) {
            pairing.option("再ペアリング") {
                overlay.visibility = View.GONE
                EchoMuseRuntime.openSetupStep(2)
            }
            row("", divider = false).addView(pairStatus)
        } else {
            pairing.addView(pairStatus)
            pairing.option("再ペアリング") {
                overlay.visibility = View.GONE
                EchoMuseRuntime.openSetupStep(2)
            }
        }
        val token = row("SDKトークン")
        tokenStatus = label("", statusSize).apply { setTextColor(0xFFB4C1DF.toInt()) }
        token.addView(tokenStatus)
        token.option("変更") {
            overlay.visibility = View.GONE
            showTokenInputDialog()
        }
        // Session limit: five chips do not fit beside the label
        // in portrait, so there the first two chips stay on the
        // label line and the remaining three move to a
        // divider-less second line (right-aligned, like the wake
        // group). Landscape keeps all five on the one row.
        val sessionLimit = row("セッション上限")
        val sessionEntries = listOf(300 to "5分", 600 to "10分", 900 to "15分",
            1800 to "30分", 3600 to "60分")
        sessionLimitButtons = if (portraitMode) {
            val firstLine = sessionEntries.take(2).associate { (sec, name) ->
                sec to sessionLimit.option(name) { EchoMuseRuntime.setSessionLimitSec(sec) }
            }
            val sessionSub = row("", divider = false)
            val secondLine = sessionEntries.drop(2).associate { (sec, name) ->
                sec to sessionSub.option(name) { EchoMuseRuntime.setSessionLimitSec(sec) }
            }
            firstLine + secondLine
        } else {
            sessionEntries.associate { (sec, name) ->
                sec to sessionLimit.option(name) { EchoMuseRuntime.setSessionLimitSec(sec) }
            }
        }
        kioskSwitch = android.widget.Switch(context).apply {
            contentDescription = "常時全面"
            thumbTintList = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(mint, Color.LTGRAY))
            switchMinWidth = switchMinW
            setOnClickListener { EchoMuseRuntime.setKioskEnabled(isChecked) }
        }
        row("常時全面").addView(kioskSwitch, switchW, switchH)
        boardSwitch = android.widget.Switch(context).apply {
            contentDescription = "天気・警報"
            thumbTintList = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(mint, Color.LTGRAY))
            switchMinWidth = switchMinW
            setOnClickListener { EchoMuseRuntime.setBoardEnabled(isChecked) }
        }
        row("天気・警報").addView(boardSwitch, switchW, switchH)
        // Board region: three cycle buttons (prefecture / forecast
        // area / municipality). Each tap advances that stage; the
        // weather board stays empty until a region is selected.
        // Portrait keeps the prefecture and area buttons on the
        // label line and moves the municipality button to a
        // divider-less second line: with the longest stage names
        // all three in one row squeeze the label, the same crush
        // the destination / slideshow rows had. Landscape has the
        // width and keeps one line (verified on the real screen).
        val region = row("天気の地域")
        regionPrefButton = region.option("") { EchoMuseRuntime.cycleBoardRegionPref() }.apply {
            contentDescription = "地域・都道府県"
        }
        regionAreaButton = region.option("") { EchoMuseRuntime.cycleBoardRegionArea() }.apply {
            contentDescription = "地域・予報エリア"
        }
        if (portraitMode) {
            val regionSub = row("", divider = false)
            regionCityButton = regionSub.option("") { EchoMuseRuntime.cycleBoardRegionCity() }.apply {
                contentDescription = "地域・市町村"
            }
        } else {
            regionCityButton = region.option("") { EchoMuseRuntime.cycleBoardRegionCity() }.apply {
                contentDescription = "地域・市町村"
            }
        }
        // Calendar card feeds (ICS addresses). The addresses are
        // secrets and live only in the on-device preferences; the
        // row shows just whether any are set. With none set (or no
        // events today/tomorrow) the standby calendar card is
        // completely hidden. The same row also opens the web setup
        // page: the device serves a small LAN page for a few
        // minutes so the ICS addresses can be pasted from a phone
        // or PC browser, and the PIN/QR/URL screen replaces the
        // settings overlay while the session runs.
        val calendar = row("カレンダー")
        calendarStatus = label("", statusSize).apply { setTextColor(0xFFB4C1DF.toInt()) }
        calendar.addView(calendarStatus)
        calendar.option("設定") {
            overlay.visibility = View.GONE
            showCalendarInputDialog()
        }
        calendar.option("Webから設定") {
            overlay.visibility = View.GONE
            webSetupQrShowLog = false
            EchoMuseRuntime.startWebSetup()
            webSetupOverlay.visibility = View.VISIBLE
        }
        // Destination side chat. The row shows only the label
        // and the saved-entry count — the chat IDs themselves
        // stay in the preferences and appear only inside the
        // editors (these dialogs / the authenticated web page).
        // 切替 cycles main → each saved entry → main; 新規作成
        // creates a destination on the spot — fresh ID, fixed
        // label, no input (the chat is named later in the Muse
        // app); 編集 opens the ID + label editor.
        val dest = row("宛先チャット")
        destStatus = label("", statusSize).apply { setTextColor(0xFFB4C1DF.toInt()) }
        if (portraitMode) {
            // Portrait: status + three buttons do not fit beside
            // the label (the label was squeezed until it wrapped
            // mid-word), so the buttons take a divider-less
            // second line, like the wake / pairing groups.
            dest.addView(destStatus)
            val destSub = row("", divider = false)
            destSub.option("切替") { EchoMuseRuntime.cycleDestination() }
            destSub.option("新規作成") { EchoMuseRuntime.generateDestinationWithFixedLabel() }
            destSub.option("編集") {
                overlay.visibility = View.GONE
                showDestinationInputDialog()
            }
        } else {
            dest.addView(destStatus)
            dest.option("切替") { EchoMuseRuntime.cycleDestination() }
            dest.option("新規作成") { EchoMuseRuntime.generateDestinationWithFixedLabel() }
            dest.option("編集") {
                overlay.visibility = View.GONE
                showDestinationInputDialog()
            }
        }
        // Background slideshow. Photos are added from the web
        // setup page; from here they can be pinned to one photo
        // or deleted, and the transition pattern chosen.
        val slideshow = row("背景写真")
        slideshowStatus = label("", statusSize).apply { setTextColor(0xFFB4C1DF.toInt()) }
        if (portraitMode) {
            // Portrait: four buttons beside the label squeezed
            // the label to zero width (only the status stayed
            // visible) and pushed the last button off the row's
            // right edge. The buttons take a divider-less second
            // line with compact padding, like the other portrait
            // two-line groups.
            slideshow.addView(slideshowStatus)
            val slideSub = row("", divider = false)
            slideSub.option("固定", optPadCompact) { showSlideshowPinDialog() }
            slideSub.option("削除", optPadCompact) { showSlideshowDeleteDialog() }
            transitionButton = slideSub.option("", optPadCompact) {
                EchoMuseRuntime.cycleSlideshowTransition()
            }.apply {
                contentDescription = "切り替えパターン"
            }
            slideSub.option("Webから追加", optPadCompact) {
                overlay.visibility = View.GONE
                webSetupQrShowLog = false
                EchoMuseRuntime.startWebSetup()
                webSetupOverlay.visibility = View.VISIBLE
            }
        } else {
            slideshow.addView(slideshowStatus)
            slideshow.option("固定") { showSlideshowPinDialog() }
            slideshow.option("削除") { showSlideshowDeleteDialog() }
            transitionButton = slideshow.option("") { EchoMuseRuntime.cycleSlideshowTransition() }.apply {
                contentDescription = "切り替えパターン"
            }
            slideshow.option("Webから追加") {
                overlay.visibility = View.GONE
                webSetupQrShowLog = false
                EchoMuseRuntime.startWebSetup()
                webSetupOverlay.visibility = View.VISIBLE
            }
        }
        // Detection log: the settings list's last row. The
        // recording itself is always on (there is no toggle);
        // the row shows the current size against the cap and
        // opens the viewer. Downloads live on the web setup
        // screen (the viewer's QR button leads there).
        val detLog = row("検知ログ")
        detectionLogStatus = label("", statusSize).apply { setTextColor(0xFFB4C1DF.toInt()) }
        detLog.addView(detectionLogStatus)
        detLog.option("見る") { showDetectionLog() }
    }

    /** The settings row's size readout for the detection
     *  log: current size against the 512 KB cap. */
    private fun detectionLogSizeText(bytes: Long): String {
        val kb = (bytes + 1023) / 1024
        return "${kb} KB / 512 KB"
    }

    /** Opens the detection log viewer with the current log
     *  content, newest first (the file itself stays oldest
     *  first; DetectionLogPolicy.displayText does the flip). */
    private fun showDetectionLog() {
        val text = EchoMuseRuntime.detectionLogText()
        detectionLogTextView.text =
            if (text.isBlank()) "（まだ記録がありません）"
            else jp.nuits.echomuse.board.DetectionLogPolicy.displayText(text)
        detectionLogOverlay.visibility = View.VISIBLE
    }

    /** The detection log viewer: title + close, a scrollable
     *  monospace text area, and a footer with the QR-download
     *  button (which starts a web setup session and shows
     *  that screen with the log-download QR up). */
    private fun buildDetectionLogOverlay() = FrameLayout(this).apply {
        val overlay = this
        setBackgroundColor(0xFF11172E.toInt())
        visibility = View.GONE
        isClickable = true
        val dm = resources.displayMetrics
        val pu = if (portraitMode) dm.widthPixels / 1080f else 1f
        fun spx(v: Int): Int = if (portraitMode) (v * pu).toInt() else v
        val canvasW = if (portraitMode) dm.widthPixels else 960
        val marginX = if (portraitMode) spx(56) else 40
        val titleSize = if (portraitMode) spx(52) else 30
        place(label("検知ログ", titleSize, true).apply { gravity = Gravity.CENTER_VERTICAL },
            marginX, if (portraitMode) spx(48) else 28, if (portraitMode) spx(500) else 300,
            if (portraitMode) spx(84) else 54)
        if (portraitMode) {
            place(
                centeredIconButton(R.drawable.ic_close, "閉じる", spx(44), spx(48).toFloat()) {
                    overlay.visibility = View.GONE
                },
                canvasW - marginX - spx(96), spx(42), spx(96), spx(96),
            )
        } else {
            place(roundButton(R.drawable.ic_close, "閉じる") { overlay.visibility = View.GONE }, 866, 28, 54, 54)
        }
        detectionLogTextView = TextView(context).apply {
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_PX, if (portraitMode) spx(30).toFloat() else 15f)
            setTextColor(Color.WHITE)
            gravity = Gravity.START
            setPadding(if (portraitMode) spx(24) else 12, 8, 12, 8)
        }
        val scroll = ScrollView(context)
        scroll.addView(
            detectionLogTextView,
            FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT),
        )
        if (portraitMode) {
            place(scroll, marginX, spx(176), canvasW - marginX * 2, spx(1460))
            place(label("新しい順に表示しています（記録は常時ON・上限512KB）", spx(34)).apply {
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setTextColor(0xFFB4C1DF.toInt())
            }, marginX, spx(1660), canvasW - marginX * 2, spx(56))
            place(label("QRでダウンロード", spx(40), true).apply {
                setTextColor(ink)
                background = roundedBg(mint, spx(38).toFloat())
                setOnClickListener { openLogDownloadQr() }
            }, marginX, spx(1750), canvasW - marginX * 2, spx(84))
        } else {
            place(scroll, marginX, 96, canvasW - marginX * 2, 292)
            place(label("新しい順に表示しています（記録は常時ON・上限512KB）", 16).apply {
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setTextColor(0xFFB4C1DF.toInt())
            }, marginX, 400, 560, 40)
            place(label("QRでダウンロード", 17, true).apply {
                setTextColor(ink)
                background = roundedBg(mint, 24f)
                setOnClickListener { openLogDownloadQr() }
            }, 640, 398, 280, 48)
        }
    }

    /** From the log viewer to the web setup screen, with the
     *  QR switched to the detection-log download: one scan of
     *  that QR downloads the log (the URL carries the
     *  session's download-only token; no PIN step). */
    private fun openLogDownloadQr() {
        detectionLogOverlay.visibility = View.GONE
        settingsOverlay.visibility = View.GONE
        webSetupQrShowLog = true
        EchoMuseRuntime.startWebSetup()
        webSetupOverlay.visibility = View.VISIBLE
    }

    /** The web setup screen: while a web setup session runs, this
     *  replaces everything else and shows the session's PIN, the
     *  access URL as text (for typing into a PC browser) and a QR
     *  code of the URL only (for a phone). The PIN never appears
     *  on the standby screen. Closing the screen stops the server. */
    private fun buildWebSetupOverlay() = FrameLayout(this).apply {
        val overlay = this
        setBackgroundColor(0xFF11172E.toInt())
        visibility = View.GONE
        isClickable = true
        val dm = resources.displayMetrics
        val pu = if (portraitMode) dm.widthPixels / 1080f else 1f
        fun spx(v: Int): Int = if (portraitMode) (v * pu).toInt() else v
        val canvasW = if (portraitMode) dm.widthPixels else 960
        val marginX = if (portraitMode) spx(56) else 40
        val titleSize = if (portraitMode) spx(52) else 30
        place(label("Web設定ページ", titleSize, true).apply { gravity = Gravity.CENTER_VERTICAL },
            marginX, if (portraitMode) spx(48) else 28, if (portraitMode) spx(500) else 300,
            if (portraitMode) spx(84) else 54)
        if (portraitMode) {
            place(
                centeredIconButton(R.drawable.ic_close, "閉じる", spx(44), spx(48).toFloat()) {
                    EchoMuseRuntime.stopWebSetup()
                    overlay.visibility = View.GONE
                },
                canvasW - marginX - spx(96), spx(42), spx(96), spx(96),
            )
        } else {
            place(roundButton(R.drawable.ic_close, "閉じる") {
                EchoMuseRuntime.stopWebSetup()
                overlay.visibility = View.GONE
            }, 866, 28, 54, 54)
        }
        val noteText = "同じWi-FiにつながったスマホやPCのブラウザでURLを開き、PINを入力してください。PINはこの画面だけに表示されます。"
        if (portraitMode) {
            val qrSize = spx(600)
            webSetupQrPx = qrSize
            webSetupQrView = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_XY }
            place(webSetupQrView, (canvasW - qrSize) / 2, spx(220), qrSize, qrSize)
            place(label("PIN", spx(40)).apply { setTextColor(0xFFB4C1DF.toInt()) },
                0, spx(880), canvasW, spx(56))
            webSetupPinText = label("", spx(120), true)
            place(webSetupPinText, 0, spx(946), canvasW, spx(150))
            webSetupUrlCaption = label("アクセス用URL", spx(40)).apply { setTextColor(0xFFB4C1DF.toInt()) }
            place(webSetupUrlCaption, 0, spx(1130), canvasW, spx(56))
            webSetupUrlText = label("", spx(44)).apply { typeface = Typeface.MONOSPACE }
            place(webSetupUrlText, 0, spx(1196), canvasW, spx(64))
            webSetupRemainText = label("", spx(44))
            place(webSetupRemainText, 0, spx(1300), canvasW, spx(64))
            webSetupScreenStatus = label("", spx(40)).apply { setTextColor(mint) }
            place(webSetupScreenStatus, 0, spx(1390), canvasW, spx(60))
            webSetupQrToggle = label("", spx(36), true).apply {
                background = roundedBg(0x12FFFFFF, spx(38).toFloat(), 0x2BFFFFFF, 1)
                setOnClickListener { toggleWebSetupQr() }
            }
            place(webSetupQrToggle, marginX, spx(1470), canvasW - marginX * 2, spx(76))
            place(label(noteText, spx(34)).apply { setTextColor(0xFF94A3B8.toInt()) },
                marginX, spx(1590), canvasW - marginX * 2, spx(130))
        } else {
            webSetupQrPx = 264
            webSetupQrView = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_XY }
            place(webSetupQrView, 56, 120, 264, 264)
            place(label("PIN", 20).apply {
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setTextColor(0xFFB4C1DF.toInt())
            }, 380, 108, 200, 30)
            webSetupPinText = label("", 68, true).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.START }
            place(webSetupPinText, 380, 138, 520, 88)
            webSetupUrlCaption = label("アクセス用URL", 20).apply {
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setTextColor(0xFFB4C1DF.toInt())
            }
            place(webSetupUrlCaption, 380, 238, 300, 30)
            webSetupUrlText = label("", 23).apply {
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                typeface = Typeface.MONOSPACE
            }
            place(webSetupUrlText, 380, 270, 540, 40)
            webSetupRemainText = label("", 24).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.START }
            place(webSetupRemainText, 380, 326, 300, 36)
            webSetupScreenStatus = label("", 22).apply {
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setTextColor(mint)
            }
            place(webSetupScreenStatus, 380, 366, 400, 34)
            webSetupQrToggle = label("", 15, true).apply {
                background = roundedBg(0x12FFFFFF, 22f, 0x2BFFFFFF, 1)
                setOnClickListener { toggleWebSetupQr() }
            }
            place(webSetupQrToggle, 692, 320, 228, 44)
            place(label(noteText, 16).apply {
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setTextColor(0xFF94A3B8.toInt())
            }, 56, 404, 850, 56)
        }
    }

    /** Renders a QR code of [text] (with its quiet zone) into a
     *  bitmap of about [targetPx] pixels square. */
    private fun qrBitmap(text: String, targetPx: Int): Bitmap {
        val modules = QrCode.encodeText(text)
        val n = modules.size
        val quiet = 4
        val scale = maxOf(1, targetPx / (n + quiet * 2))
        val size = (n + quiet * 2) * scale
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        val canvas = Canvas(bmp)
        val paint = Paint().apply { color = Color.BLACK }
        for (y in 0 until n) {
            for (x in 0 until n) {
                if (modules[y][x]) {
                    canvas.drawRect(
                        ((x + quiet) * scale).toFloat(), ((y + quiet) * scale).toFloat(),
                        ((x + quiet + 1) * scale).toFloat(), ((y + quiet + 1) * scale).toFloat(),
                        paint,
                    )
                }
            }
        }
        return bmp
    }

    /** Flips the web setup screen's QR between the access
     *  URL and the detection-log download URL. */
    private fun toggleWebSetupQr() {
        webSetupQrShowLog = !webSetupQrShowLog
        renderWebSetup(EchoMuseRuntime.state.value)
    }

    private fun renderWebSetup(st: EchoMuseUiState) {
        if (!::webSetupOverlay.isInitialized) return
        webSetupScreenStatus.text = st.webSetupStatusText
        if (st.webSetupActive) {
            webSetupPinText.text = st.webSetupPin
            // Two QR modes: the access URL (the PIN flow), and
            // the detection-log download URL, which carries
            // the session's download-only token — the token
            // itself is never printed as text, only encoded in
            // the QR.
            val logMode = webSetupQrShowLog && st.webSetupLogUrl.isNotEmpty()
            val qrText = if (logMode) st.webSetupLogUrl else st.webSetupUrl
            webSetupUrlCaption.text = if (logMode) "検知ログのダウンロード" else "アクセス用URL"
            webSetupUrlText.text =
                if (logMode) "QRを読み取るとダウンロードできます" else st.webSetupUrl
            webSetupQrToggle.text = if (logMode) "アクセス用QRを表示" else "検知ログのQRを表示"
            val sec = st.webSetupRemainingSec
            webSetupRemainText.text = "残り %d:%02d".format(sec / 60, sec % 60)
            if (qrText.isNotEmpty() && webSetupQrForText != qrText) {
                webSetupQrForText = qrText
                try {
                    webSetupQrView.setImageBitmap(qrBitmap(qrText, webSetupQrPx))
                } catch (e: Exception) {
                    EchoMuseRuntime.diagLog("Diag: WebSetup QR failed: " + e.message)
                }
            }
        } else {
            // The session is over: the PIN and URL are dead, so the
            // screen keeps only the outcome line.
            webSetupRemainText.text = ""
            webSetupPinText.text = "------"
            webSetupQrShowLog = false
        }
    }

    private fun showTokenInputDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(6))
        }
        val counterText = TextView(this).apply {
            text = "0 / 48 文字（先頭 mgst_）"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(0xFF94A3B8.toInt())
        }
        val input = EditText(this).apply {
            hint = "mgst_..."
            setText("mgst_")
            setSelection(text.length)
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_ACTION_DONE
            setSingleLine(true)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    val str = s?.toString()?.trim() ?: ""
                    val ok = GadgetStateStore.isValidSdkToken(str)
                    counterText.text = if (ok) "${str.length} / 48 文字 ✓ 有効な形式" else "${str.length} / 48 文字"
                    counterText.setTextColor(if (ok) 0xFF34D399.toInt() else 0xFF94A3B8.toInt())
                }
            })
        }
        container.addView(counterText)
        container.addView(input)

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Muse Gadget SDKトークンを入力")
            .setView(container)
            .setPositiveButton("保存") { _, _ ->
                val res = EchoMuseRuntime.setSdkToken(input.text.toString())
                if (res.isFailure) {
                    AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("トークン形式エラー")
                        .setMessage(res.exceptionOrNull()?.message ?: "無効なトークンです")
                        .setPositiveButton("再入力") { _, _ -> showTokenInputDialog() }
                        .setNegativeButton("キャンセル", null)
                        .show()
                }
            }
            .setNegativeButton("キャンセル", null)
            .show()
    }

    /** ICS address editor for the standby calendar card. The
     *  addresses are secrets (anyone holding one can read that
     *  calendar): they are stored only in the on-device preferences
     *  and are never written to code, logs, or the repository. */
    private fun showCalendarInputDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(6))
        }
        val note = TextView(this).apply {
            text = "表示したいカレンダーのICSアドレスを、1行に1つ貼ってください（httpsのみ、最大${IcsFeedPolicy.MAX_URL_LINES}件、1件${IcsFeedPolicy.MAX_URL_LINE_CHARS}文字・合計${IcsFeedPolicy.MAX_URL_TOTAL_CHARS}文字まで）。今日と明日の予定を表示します。"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(0xFF94A3B8.toInt())
        }
        val input = EditText(this).apply {
            hint = "https://example.com/calendar/basic.ics"
            setText(EchoMuseRuntime.calendarIcsUrlsText())
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
            minLines = 3
            maxLines = 6
        }
        val counter = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(0xFF94A3B8.toInt())
            setPadding(0, dp(6), 0, 0)
        }
        fun rejectMessage(reason: IcsUrlReject): String = when (reason) {
            IcsUrlReject.NOT_HTTPS -> "https のアドレスだけ使えます"
            IcsUrlReject.HAS_USER_INFO -> "認証情報を含むアドレスは使えません"
            IcsUrlReject.MALFORMED -> "アドレスの形式が正しくありません"
            IcsUrlReject.NON_PUBLIC_HOST -> "プライベートなアドレスは使えません"
            IcsUrlReject.TOO_MANY_LINES -> "最大 ${IcsFeedPolicy.MAX_URL_LINES} 件までです"
            IcsUrlReject.LINE_TOO_LONG -> "1件は ${IcsFeedPolicy.MAX_URL_LINE_CHARS} 文字までです"
            IcsUrlReject.TOTAL_TOO_LONG -> "合計 ${IcsFeedPolicy.MAX_URL_TOTAL_CHARS} 文字までです"
        }
        fun refreshCounter() {
            val text = input.text.toString()
            val lines = text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
            val total = lines.sumOf { it.length }
            when (val v = validateCalendarUrlsText(text)) {
                is IcsUrlsValidation.Ok -> {
                    counter.text = "残り ${IcsFeedPolicy.MAX_URL_TOTAL_CHARS - total} 文字（${lines.size} / ${IcsFeedPolicy.MAX_URL_LINES} 件）"
                    counter.setTextColor(0xFF94A3B8.toInt())
                }
                is IcsUrlsValidation.Ng -> {
                    counter.text = rejectMessage(v.reason)
                    counter.setTextColor(0xFFFF949A.toInt())
                }
            }
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                refreshCounter()
            }

            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        container.addView(note)
        container.addView(input)
        container.addView(counter)
        refreshCounter()
        val dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("予定カレンダー (ICS)")
            .setView(container)
            .setPositiveButton("保存", null)
            .setNegativeButton("キャンセル", null)
            .create()
        dialog.show()
        // Save only while the input validates; an invalid input
        // keeps the dialog open with the reason shown under the
        // field. The runtime setter re-validates as a backstop, so
        // no path can store an address the policy rejects.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (EchoMuseRuntime.setCalendarIcsUrls(input.text.toString())) {
                dialog.dismiss()
            } else {
                refreshCounter()
            }
        }
    }

    /** Destination chat editor. The chat ID is a secret of the
     *  same class as the ICS addresses: stored only in the
     *  on-device preferences, never written to code, logs, or
     *  the repository. Saving with both fields empty clears the
     *  destination (back to the main chat). */
    private fun showDestinationInputDialog() {
        settingsDialogOpen = true
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(6))
        }
        val note = TextView(this).apply {
            text = "通話の宛先にするチャットの名前とIDを保存します。IDは端末の中だけに保存されます。両方空欄で保存すると、宛先をメインに戻します。"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(0xFF94A3B8.toInt())
        }
        val labelInput = EditText(this).apply {
            hint = "名前（例：受付用）"
            setText(EchoMuseRuntime.destinationLabelText())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_ACTION_DONE
            setSingleLine(true)
        }
        val idInput = EditText(this).apply {
            hint = "チャットID"
            setText(EchoMuseRuntime.destinationIdText())
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_ACTION_DONE
            setSingleLine(true)
        }
        val counter = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(0xFFFF949A.toInt())
            setPadding(0, dp(6), 0, 0)
        }
        container.addView(note)
        container.addView(labelInput)
        container.addView(idInput)
        container.addView(counter)
        val dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("宛先チャット")
            .setView(container)
            .setPositiveButton("保存", null)
            .setNegativeButton("キャンセル", null)
            .create()
        dialog.setOnDismissListener {
            settingsDialogOpen = false
            settingsLastTouchMs = System.currentTimeMillis()
        }
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val id = idInput.text.toString()
            val label = labelInput.text.toString()
            when {
                id.isBlank() && label.isBlank() -> {
                    EchoMuseRuntime.clearDestination()
                    dialog.dismiss()
                }
                EchoMuseRuntime.setDestination(id, label) -> dialog.dismiss()
                else -> counter.text = "IDと名前を確認してください（IDは空白なし・128文字まで、名前は40文字まで）"
            }
        }
    }

    /** Slideshow pin picker: one of the stored photos, or none
     *  (the show rotates). Photos are labeled by number + stored
     *  size only. */
    private fun showSlideshowPinDialog() {
        val st = EchoMuseRuntime.state.value
        if (st.slideshowCount == 0) {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("背景写真")
                .setMessage("写真が登録されていません。Web設定ページから追加してください。")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        settingsDialogOpen = true
        val sizes = EchoMuseRuntime.slideshowEntrySizes()
        val items = arrayOf("固定しない（スライドショー）") + sizes.mapIndexed { i, bytes ->
            "写真 ${i + 1}（${(bytes + 1023) / 1024} KB）"
        }
        val dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("固定する写真")
            .setSingleChoiceItems(items, st.slideshowPinnedIndex + 1) { d, which ->
                EchoMuseRuntime.setSlideshowPinned(if (which == 0) null else which - 1)
                d.dismiss()
            }
            .setNegativeButton("キャンセル", null)
            .create()
        dialog.setOnDismissListener {
            settingsDialogOpen = false
            settingsLastTouchMs = System.currentTimeMillis()
        }
        dialog.show()
    }

    /** Slideshow delete picker: multi-select bulk delete, plus
     *  a delete-all button. Deleting the pinned photo clears
     *  the pin and the show resumes with what is left. */
    private fun showSlideshowDeleteDialog() {
        val st = EchoMuseRuntime.state.value
        if (st.slideshowCount == 0) {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("背景写真")
                .setMessage("写真が登録されていません。Web設定ページから追加してください。")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        settingsDialogOpen = true
        val sizes = EchoMuseRuntime.slideshowEntrySizes()
        val labels = sizes.mapIndexed { i, bytes ->
            "写真 ${i + 1}（${(bytes + 1023) / 1024} KB）" +
                if (i == st.slideshowPinnedIndex) "・固定中" else ""
        }.toTypedArray()
        val checked = BooleanArray(sizes.size)
        val dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("背景写真を削除")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton("選択を削除") { _, _ ->
                EchoMuseRuntime.deleteSlideshowPhotos(checked.indices.filter { checked[it] })
            }
            .setNeutralButton("すべて削除") { _, _ ->
                EchoMuseRuntime.deleteSlideshowPhotos(sizes.indices.toList())
            }
            .setNegativeButton("キャンセル", null)
            .create()
        dialog.setOnDismissListener {
            settingsDialogOpen = false
            settingsLastTouchMs = System.currentTimeMillis()
        }
        dialog.show()
    }

    /** Display name of a slideshow transition pattern. */
    private fun transitionLabel(transition: SlideTransition): String = when (transition) {
        SlideTransition.CROSSFADE -> "クロスフェード"
        SlideTransition.SLIDE -> "スライド"
        SlideTransition.BLACK_FADE -> "黒フェード"
        SlideTransition.SLOW_ZOOM -> "ゆっくりズーム"
        SlideTransition.NONE -> "パターンなし"
        SlideTransition.RANDOM -> "ランダム"
    }

    private fun updateCallRemainingText() {
        if (!::callRemainingText.isInitialized) return
        val st = EchoMuseRuntime.state.value
        val endsAt = st.callEndsAtElapsedMs
        val text = if (st.callPhase != CallPhase.IDLE && endsAt > 0L) {
            val remainMs = (endsAt - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            val totalSec = (remainMs + 999L) / 1000L
            "残り %d:%02d".format(totalSec / 60, totalSec % 60)
        } else {
            ""
        }
        if (callRemainingText.text.toString() != text) {
            callRemainingText.text = text
        }
        callRemainingText.visibility = if (text.isEmpty()) View.INVISIBLE else View.VISIBLE
    }

    /**
     * Settings idle auto-return: closes the settings overlay
     * (or an optionally-opened setup step) after
     * SettingsTimeout.TIMEOUT_MS without a touch, returning to
     * the standby screen. Never fires while the web setup
     * overlay is up (that session has its own countdown), while
     * the BLE pairing window is open, or while a settings
     * dialog is showing.
     */
    private fun checkSettingsAutoReturn() {
        if (!::settingsOverlay.isInitialized) return
        val st = EchoMuseRuntime.state.value
        val settingsVisible = settingsOverlay.visibility == View.VISIBLE
        val setupOverride = st.effectiveStage == ScreenStage.SETUP && st.setupOverrideStep != null
        if (settingsVisible || setupOverride) {
            if (!settingsWasOpen) {
                settingsWasOpen = true
                settingsLastTouchMs = System.currentTimeMillis()
            }
        } else {
            settingsWasOpen = false
        }
        val webVisible = ::webSetupOverlay.isInitialized &&
            webSetupOverlay.visibility == View.VISIBLE
        val enabled = (settingsVisible || setupOverride) && !webVisible &&
            !st.pairingWindowOpen && !settingsDialogOpen
        if (SettingsTimeout.isDue(System.currentTimeMillis(), settingsLastTouchMs, enabled)) {
            if (settingsVisible) settingsOverlay.visibility = View.GONE
            if (::detectionLogOverlay.isInitialized) detectionLogOverlay.visibility = View.GONE
            if (setupOverride) EchoMuseRuntime.openSetupStep(null)
            settingsWasOpen = false
        }
    }

    /**
     * Background slideshow driver (1 s tick): no photos means
     * the plain background, exactly as before the feature. A
     * pinned photo holds the show on it; otherwise the photo
     * advances every SlideshowPolicy.SLIDE_INTERVAL_MS with the
     * selected transition pattern (RANDOM resolves per switch).
     * A manifest change (add / delete / pin) restarts the show
     * from the pinned photo or the first one.
     */
    private fun tickSlideshow() {
        if (slideSurfaces.isEmpty()) return
        val st = EchoMuseRuntime.state.value
        val count = st.slideshowCount
        if (count == 0) {
            if (slidesActive) hideSlides()
            slideLoadedVersion = st.slideshowVersion
            return
        }
        val now = System.currentTimeMillis()
        val pinned = st.slideshowPinnedIndex.takeIf { it in 0 until count }
        when {
            st.slideshowVersion != slideLoadedVersion -> {
                slideLoadedVersion = st.slideshowVersion
                slideIndex = pinned ?: 0
                slideLastSwitchMs = now
                showSlide(slideIndex, animate = false)
            }
            pinned != null -> {
                if (slideIndex != pinned) {
                    slideIndex = pinned
                    showSlide(slideIndex, animate = true)
                }
            }
            count > 1 && now - slideLastSwitchMs >= SlideshowPolicy.SLIDE_INTERVAL_MS -> {
                slideIndex = (slideIndex + 1) % count
                slideLastSwitchMs = now
                showSlide(slideIndex, animate = true)
            }
        }
    }

    private fun showSlide(index: Int, animate: Boolean) {
        val file = EchoMuseRuntime.slideshowPhotoFile(index) ?: return
        val bitmap = try {
            BitmapFactory.decodeFile(file.absolutePath)
        } catch (_: Exception) {
            null
        } ?: return
        val transition = if (animate) {
            EchoMuseRuntime.state.value.slideshowTransition.resolve(slideRandom.nextInt())
        } else {
            SlideTransition.NONE
        }
        if (!slidesActive) {
            slidesActive = true
            slideLakeViews.forEach { it.visibility = View.GONE }
            slideScrims.forEach { it.visibility = View.VISIBLE }
        }
        slideSurfaces.forEach { it.show(bitmap, transition, SlideshowPolicy.SLIDE_INTERVAL_MS) }
    }

    private fun hideSlides() {
        slidesActive = false
        slideSurfaces.forEach { it.hide() }
        slideScrims.forEach { it.visibility = View.GONE }
        slideLakeViews.forEach { it.visibility = View.VISIBLE }
    }

    private fun updateClockText() {
        if (!::clockTextView.isInitialized) return
        val now = LocalDateTime.now()
        val timeText = TIME_FMT.format(now)
        val dateText = DATE_FMT.format(now)
        if (clockTextView.text.toString() != timeText) {
            clockTextView.text = timeText
        }
        if (dateTextView.text.toString() != dateText) {
            dateTextView.text = dateText
        }
    }

    private fun scheduleAutoScrollResume() {
        lastAutoScrollResetJob?.cancel()
        lastAutoScrollResetJob = uiScope.launch {
            delay(4000L)
            userScrolledUp = false
            jumpLatestBtn.visibility = View.GONE
            captionScrollView.post { captionScrollView.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private var lastAppliedDimBrightness: Boolean? = null
    private var lastRenderedStage: ScreenStage? = null

    private fun renderState(st: EchoMuseUiState) {
        val stage = st.effectiveStage
        if (stage != lastRenderedStage) {
            lastRenderedStage = stage
            applyImmersiveFullscreen()
            if (stage == ScreenStage.CALL) {
                // Always dismiss settings overlay when a call starts so the Hang-up button is never covered.
                settingsOverlay.visibility = View.GONE
                userScrolledUp = false
                jumpLatestBtn.visibility = View.GONE
                lastLiveVideoW = 0
                lastLiveVideoH = 0
            }
        }
        val applyLowBrightness = st.nightDimEnabled && stage != ScreenStage.CALL
        dimScrimView.visibility = if (applyLowBrightness) View.VISIBLE else View.GONE
        if (lastAppliedDimBrightness != applyLowBrightness) {
            lastAppliedDimBrightness = applyLowBrightness
            val lp = window.attributes
            lp.screenBrightness = if (applyLowBrightness) 0.02f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            window.attributes = lp
        }
        if (portraitMode) {
            // Charge-priority cap (see tickBatteryMonitor): night dim
            // always wins; during a call the cap never applies.
            val cap = chargeCapActive && !applyLowBrightness && stage != ScreenStage.CALL
            if (lastChargeCapApplied != cap) {
                lastChargeCapApplied = cap
                if (cap) {
                    val lp = window.attributes
                    lp.screenBrightness = 0.30f
                    window.attributes = lp
                } else if (!applyLowBrightness) {
                    val lp = window.attributes
                    lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    window.attributes = lp
                }
            }
        }

        // Perimeter frame signal
        val sig = when {
            st.callPhase == CallPhase.CONNECTING || st.callPhase == CallPhase.WAKING_VM ->
                PerimeterFrameView.SignalMode.CONNECTING
            st.callPhase == CallPhase.LISTENING -> PerimeterFrameView.SignalMode.LISTENING
            st.callPhase == CallPhase.THINKING -> PerimeterFrameView.SignalMode.THINKING
            st.callPhase == CallPhase.SPEAKING -> PerimeterFrameView.SignalMode.SPEAKING
            st.errorSeverity == ErrorSeverity.AUTH_REQUIRED -> PerimeterFrameView.SignalMode.ERROR
            st.errorSeverity == ErrorSeverity.NETWORK_WARNING -> PerimeterFrameView.SignalMode.WARNING
            else -> PerimeterFrameView.SignalMode.OFF
        }
        perimeterView.setSignal(sig, applyLowBrightness)
        perimeterView.setCountdown(if (sig == PerimeterFrameView.SignalMode.LISTENING) st.hangupSeconds else 0)

        standbyContainer.visibility = if (stage == ScreenStage.STANDBY) View.VISIBLE else View.GONE
        callContainer.visibility = if (stage == ScreenStage.CALL) View.VISIBLE else View.GONE
        setupContainer.visibility = if (stage == ScreenStage.SETUP) View.VISIBLE else View.GONE

        if (stage != ScreenStage.STANDBY) walk.stop()
        // The live H.264 decoder and local avatar clips share the hardware decoder.
        if (stage == ScreenStage.SETUP || (stage == ScreenStage.CALL && st.callUsesVideo)) releaseClip()
        ensureStillBitmapLoaded(st.avatarAssets)

        when (stage) {
            ScreenStage.STANDBY -> renderStandby(st)
            ScreenStage.CALL -> renderCall(st)
            ScreenStage.SETUP -> renderSetup(st)
        }
        if (settingsOverlay.visibility == View.VISIBLE) renderSettings(st)
        if (::webSetupOverlay.isInitialized && webSetupOverlay.visibility == View.VISIBLE) renderWebSetup(st)
        applyKioskMode(st.kioskEnabled)
    }

    // Kiosk (always-foreground): pin this task while the setting is on. The in-app
    // settings overlay stays reachable, so the user can turn it off at any time.
    // On builds where lock task is unavailable this silently falls back to normal.
    private fun applyKioskMode(enabled: Boolean) {
        // Phones never pin the app: the user must be able to leave
        // the standby screen and use the phone normally.
        if (portraitMode) return
        try {
            val am = getSystemService(ActivityManager::class.java) ?: return
            val locked = am.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE
            if (enabled && !locked) {
                try {
                    startLockTask()
                    EchoMuseRuntime.diagLog("Diag: Kiosk startLockTask ok")
                } catch (e: Exception) {
                    EchoMuseRuntime.diagLog("Diag: Kiosk startLockTask failed: " + e.message)
                }
            } else if (!enabled && locked) {
                try {
                    stopLockTask()
                    EchoMuseRuntime.diagLog("Diag: Kiosk stopLockTask ok")
                } catch (e: Exception) {
                    EchoMuseRuntime.diagLog("Diag: Kiosk stopLockTask failed: " + e.message)
                }
            }
        } catch (_: Exception) {
            // Lock task not permitted on this device/build: continue unpinned.
        }
    }

    private fun renderStandby(st: EchoMuseUiState) {
        val muted = st.hardwareMicMuted || st.softwareMicMuted
        val blocked = muted && st.errorSeverity == ErrorSeverity.NONE
        standbyPrimaryCard.isEnabled = !blocked
        talk.isEnabled = !blocked
        val action = when (st.errorSeverity) {
            ErrorSeverity.AUTH_REQUIRED -> "再ペアリングを開始"
            ErrorSeverity.NETWORK_WARNING -> "再接続"
            else -> when {
                !blocked -> "タップして話す"
                st.softwareMicMuted && !st.hardwareMicMuted -> "マイクアイコンをタップでON"
                else -> "本体上部のボタンでマイクをON"
            }
        }
        if (talk.text != action) {
            talk.text = action
            val inset = if (blocked || st.errorSeverity != ErrorSeverity.NONE) 0 else 109
            talk.setPadding(inset, 0, inset, 0)
            talk.background = roundedBg(if (blocked) 0x20FFFFFF else mint, 37f)
            talk.setTextColor(if (blocked) Color.WHITE else ink)
            if (blocked || st.errorSeverity != ErrorSeverity.NONE) talk.setCompoundDrawables(null, null, null, null)
            else talk.icon(R.drawable.ic_mic, 30, ink)
        }
        if (micState.tag != muted) {
            micState.tag = muted
            micState.text = if (muted) "マイクOFF" else ""
            micState.contentDescription = if (muted) "マイクOFF" else "マイクON"
            micState.setTextColor(0xFFFF949A.toInt())
            micState.icon(if (muted) R.drawable.ic_muted else R.drawable.ic_mic, 25,
                if (muted) 0xFFFF949A.toInt() else mint)
        }
        if (standbyNightBtn.tag != st.nightDimEnabled) {
            standbyNightBtn.tag = st.nightDimEnabled
            val nightIconRes = if (st.nightDimEnabled) R.drawable.ic_sun else R.drawable.ic_moon
            if (portraitMode) {
                // Portrait button is a FrameLayout with a centered
                // ImageView; also keeps the glyph at the portrait
                // size instead of the landscape 26px.
                portraitNightIcon?.setImageResource(nightIconRes)
            } else {
                (standbyNightBtn as TextView).icon(nightIconRes, 26)
            }
            standbyNightBtn.contentDescription = if (st.nightDimEnabled) "通常の明るさ" else "夜間モード"
        }
        pinnedNoticeView.text = st.pinnedNotice.ifEmpty { if (!st.linkConnected) st.linkStatusText else "" }
        if (::destLabelView.isInitialized) {
            val destText = "宛先：" + st.destLabel
            if (destLabelView.text.toString() != destText) {
                destLabelView.text = destText
                layoutDestPlate()
            }
        }
        val hasAvatar = st.errorSeverity == ErrorSeverity.NONE && st.avatarAssets.hasAnyMedia
        standbyPrimaryTitle.visibility = if (hasAvatar) View.GONE else View.VISIBLE
        if (hasAvatar) {
            if (loadedStillBitmap != null) {
                standbyAvatarImage.setImageBitmap(loadedStillBitmap)
                standbyAvatarImage.visibility = View.VISIBLE
            } else {
                standbyAvatarImage.visibility = View.GONE
            }
            showClip(standbyAvatarVideo, st.avatarAssets.idleClip, st.avatarAssets)
            standbyPrimaryCard.setOnClickListener {
                EchoMuseRuntime.startVoiceCall()
            }
            standbyPrimaryCard.setOnLongClickListener(null)
        } else {
            releaseClip()
            standbyAvatarVideo.visibility = View.GONE
            standbyAvatarImage.visibility = View.GONE
            standbyPrimaryTitle.text = st.errorMessage.ifEmpty { st.museName } +
                if (st.errorSeverity == ErrorSeverity.NETWORK_WARNING) "\n長押しでWi-Fi設定" else ""
            standbyPrimaryCard.setOnClickListener {
                when (st.errorSeverity) {
                    ErrorSeverity.AUTH_REQUIRED -> EchoMuseRuntime.openSetupStep(2)
                    ErrorSeverity.NETWORK_WARNING -> EchoMuseRuntime.reconnectNow()
                    else -> EchoMuseRuntime.startVoiceCall()
                }
            }
            standbyPrimaryCard.setOnLongClickListener(null)
            if (st.errorSeverity == ErrorSeverity.NETWORK_WARNING) {
                standbyPrimaryCard.setOnLongClickListener {
                    startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                    true
                }
            }
        }
        renderBoard(st)
        renderAnniversaries(st)
    }

    // ---- Standby board (weather / warnings) ----

    private fun renderBoard(st: EchoMuseUiState) {
        val board = st.board
        val enabled = st.boardEnabled && st.boardRegion != null
        val heading = st.boardRegion?.heading ?: ""
        if (::weeklyHeading.isInitialized && weeklyHeading.text.toString() != heading) {
            weeklyHeading.text = heading
        }
        val precip = if (enabled) board.precipText else null
        if (precip != lastPrecipText) {
            lastPrecipText = precip
            precipPanel.visibility = if (precip.isNullOrEmpty()) View.GONE else View.VISIBLE
            if (!precip.isNullOrEmpty()) precipTextView.text = precip
        }
        val days: List<BoardDay> = if (enabled) board.weekly else emptyList()
        val weeklyKey = days.joinToString("|") {
            it.dateLabel + it.weekdayLabel + it.weatherCode + it.tempMax + "/" + it.tempMin +
                if (it.tempsActual) "A" else ""
        }
        if (weeklyKey != lastWeeklyKey) {
            lastWeeklyKey = weeklyKey
            weeklyPanel.visibility = if (days.isEmpty()) View.GONE else View.VISIBLE
            days.take(7).forEachIndexed { i, day ->
                val col = weeklyColumns[i]
                col.root.visibility = View.VISIBLE
                col.date.text = day.dateLabel
                col.weekday.text = day.weekdayLabel
                col.weekday.setTextColor(
                    when (day.weekdayLabel) {
                        "日" -> 0xFFFF949A.toInt()
                        "土" -> 0xFF8ECBFF.toInt()
                        else -> Color.WHITE
                    }
                )
                col.icon.kind = weatherKind(day.weatherCode)
                col.temps.text = if (day.tempMax != null || day.tempMin != null) {
                    "${day.tempMax?.toString() ?: "—"}°/${day.tempMin?.toString() ?: "—"}°"
                } else {
                    "—"
                }
                // AMeDAS actuals (today after 17:00) read in
                // light orange, apart from the white forecast
                // columns.
                col.temps.setTextColor(
                    if (day.tempsActual) 0xFFFFB37A.toInt() else Color.WHITE,
                )
            }
            for (i in days.size until weeklyColumns.size) {
                weeklyColumns[i].root.visibility = View.INVISIBLE
            }
        }
        val warnText = if (enabled) board.warningText else null
        val signature = listOf(
            warnText, board.warningLevel, board.specialWarning,
        ).joinToString("||")
        if (signature != bandSignature) {
            bandSignature = signature
            restartBand(warnText, board.warningLevel, board.specialWarning)
        }
        if (portraitMode) renderPortraitBoardExtras(st) else updateLandscapeCalendarCard()
    }

    private fun setPortraitBandOffset(bandVisible: Boolean) {
        if (portraitMode) return
        val lp = standbyPortrait.layoutParams as? FrameLayout.LayoutParams ?: return
        // v9.2: with the calendar card shown, the shrunken avatar
        // already sits near the top edge (disc top at panel y=10);
        // shifting the whole group up by 26 would clip it. In that
        // state the group stays put and the weekly panel takes the
        // whole lift instead (see setWeeklyBandOffset).
        val target = if (bandVisible && !landscapeCalShown) -2 else 24
        if (lp.topMargin != target) {
            lp.topMargin = target
            standbyPortrait.layoutParams = lp
        }
    }

    // v8.3: the portrait shift alone left the weekly panel's temperature
    // row dipping under the info band (temps bottom 452 vs band top 444).
    // When the band is visible, also lift the weekly panel inside the
    // portrait group by 16px (352 -> 336): temps bottom becomes 436,
    // which stays above the band even at the burn-in drift's worst
    // downward shift (+4). The avatar rim ends at 332 inside the group,
    // so a 4px gap remains. No band -> 352, exactly the old layout.
    private fun setWeeklyBandOffset(bandVisible: Boolean) {
        if (portraitMode) return
        if (!::weeklyPanel.isInitialized) return
        val lp = weeklyPanel.layoutParams as? FrameLayout.LayoutParams ?: return
        // v9.2: with the calendar card shown, the portrait group no
        // longer shifts up (see setPortraitBandOffset), so the panel
        // absorbs the full lift: 352 -> 310 puts its top at panel
        // y=334 (temps bottom 436), the same clearance as the
        // classic two-part offset, and the card above it compresses
        // instead (see applyLandscapeCalendarLayout).
        val target = when {
            bandVisible && landscapeCalShown -> 310
            bandVisible -> 336
            else -> 352
        }
        if (lp.topMargin != target) {
            lp.topMargin = target
            weeklyPanel.layoutParams = lp
        }
    }

    // v8.4: the left group had no band offset, so the talk button's
    // frame dipped under the info band (button bottom 446 vs band top
    // 444, and 450 at the burn-in drift's worst downward shift +4).
    // When the band is visible, lift the whole left group -- clock
    // block and talk button -- by 10px (clock top 88 -> 78, talk top
    // 372 -> 362): the button bottom becomes 436, which stays above
    // the band even at the drift's worst (+4 -> 440 < 444). The
    // group's internal spacing is untouched (precip panel bottom 356,
    // talk top 362, the same 6px gap as without the band), and the
    // walk swap only translates these views, so both the normal and
    // swapped arrangements keep the same clearance. No band ->
    // original margins, exactly the old layout.
    private fun setLeftBandOffset(bandVisible: Boolean) {
        if (portraitMode) return
        if (!::clockGroup.isInitialized || !::talk.isInitialized) return
        val clockLp = clockGroup.layoutParams as? FrameLayout.LayoutParams ?: return
        val clockTarget = if (bandVisible) 78 else 88
        if (clockLp.topMargin != clockTarget) {
            clockLp.topMargin = clockTarget
            clockGroup.layoutParams = clockLp
        }
        val talkLp = talk.layoutParams as? FrameLayout.LayoutParams ?: return
        val talkTarget = if (bandVisible) 362 else 372
        if (talkLp.topMargin != talkTarget) {
            talkLp.topMargin = talkTarget
            talk.layoutParams = talkLp
        }
    }

    private fun restartBand(
        warnText: String?,
        level: BoardAlertLevel,
        special: Boolean,
    ) {
        bandJob?.cancel()
        bandJob = null
        val segments = ArrayList<String>()
        if (warnText != null) segments += warnText
        landscapeCalBand = segments.isNotEmpty()
        if (segments.isEmpty()) {
            infoBand.visibility = View.GONE
            infoBand.alpha = 1f
            setPortraitBandOffset(false)
            setWeeklyBandOffset(false)
            setLeftBandOffset(false)
            return
        }
        infoBand.setBandStyle(level == BoardAlertLevel.WARNING)
        infoBand.alpha = 1f
        infoBand.visibility = View.VISIBLE
        if (portraitMode) {
            // Phone: the warning is a static card inserted into the
            // stack; the cards below simply shift down. No marquee
            // (the label wraps) and no band offsets.
            val bg = if (level == BoardAlertLevel.WARNING) 0xFFC62828.toInt() else 0xFFF59E0B.toInt()
            infoBand.background = roundedBg(bg, 36f)
            infoBand.setSegmentText(segments.joinToString("　"))
            infoBand.setCentered(true)
            return
        }
        setPortraitBandOffset(true)
        setWeeklyBandOffset(true)
        setLeftBandOffset(true)
        bandJob = uiScope.launch {
            val t0 = SystemClock.uptimeMillis()
            suspend fun pause(ms: Long) {
                var waited = 0L
                while (waited < ms) {
                    val chunk = minOf(200L, ms - waited)
                    delay(chunk)
                    waited += chunk
                    if (special) {
                        infoBand.alpha =
                            if (((SystemClock.uptimeMillis() - t0) / 700L) % 2L == 0L) 1f else 0.5f
                    }
                }
            }
            var segIdx = 0
            while (isActive) {
                if (!standbyContainer.isShown) {
                    pause(400L)
                    continue
                }
                val text = segments[segIdx % segments.size]
                infoBand.setSegmentText(text)
                val textW = infoBand.textWidthPx()
                if (textW <= 960f - 48f) {
                    infoBand.setCentered(true)
                    pause(if (segments.size > 1) 6_000L else 1_000L)
                } else {
                    infoBand.setCentered(false)
                    infoBand.setScrollOffset(0f)
                    pause(2_000L)
                    val distance = textW - 960f + 64f
                    val stepMs = 33L
                    val stepPx = 60f * stepMs / 1000f // ~60 px/s marquee
                    var moved = 0f
                    while (isActive && moved < distance) {
                        moved += stepPx
                        infoBand.setScrollOffset(-moved.coerceAtMost(distance))
                        if (special) {
                            infoBand.alpha =
                                if (((SystemClock.uptimeMillis() - t0) / 700L) % 2L == 0L) 1f else 0.5f
                        }
                        delay(stepMs)
                    }
                    pause(1_200L)
                }
                segIdx++
            }
        }
    }

    // ---- Landscape (Echo) calendar card ----

    private fun setLandscapeLp(view: View, x: Int, y: Int, w: Int, h: Int) {
        val lp = view.layoutParams as? FrameLayout.LayoutParams ?: return
        if (lp.leftMargin == x && lp.topMargin == y && lp.width == w && lp.height == h) return
        lp.leftMargin = x
        lp.topMargin = y
        lp.width = w
        lp.height = h
        view.layoutParams = lp
    }

    /**
     * Applies the avatar / card geometry for the calendar card's
     * shown state. Hidden: the exact traditional layout (rim 324 at
     * (8,8), disc 318 at (11,11)). Shown: the avatar element scales
     * to 208/318 (rim 214 at (33,-17), disc 208 at (36,-14), so the
     * disc spans panel y 10..218) and the card takes (…, 198, 452,
     * H) in portrait-group coordinates (panel y 222..222+H). H is
     * 152 normally; while the info band is up, the weekly panel's
     * top rises to panel y=334, so the card compresses to 110 (its
     * bottom, panel y=332, stays above it) — the disc keeps the
     * specified size in both states, and the rows scroll inside
     * the smaller window. The band offsets are re-applied because
     * their targets depend on the shown state.
     */
    private fun applyLandscapeCalendarLayout(shown: Boolean) {
        landscapeCalShown = shown
        if (shown) {
            // The halo and the rim scale and move with the avatar
            // element: same center (140, 90) as the shrunk card,
            // sizes in the full layout's proportions.
            setLandscapeLp(standbyAvatarHalo, 28, -22, 225, 225)
            standbyAvatarHalo.background = roundedBg(0x17FFFFFF, 112f)
            setLandscapeLp(standbyAvatarRim, 33, -17, 214, 214)
            standbyAvatarRim.background = roundedBg(0x75FFFFFF, 107f)
            setLandscapeLp(standbyPrimaryCard, 36, -14, 208, 208)
            standbyPrimaryCard.background = roundedBg(Color.WHITE, 104f)
            standbyPrimaryCard.outlineProvider = roundedOutline(104f)
            setLandscapeLp(standbyAvatarImage, 9, 19, 190, 190)
            setLandscapeLp(standbyAvatarVideo, 9, 19, 190, 190)
            standbyPrimaryTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15f)
            standbyPrimaryTitle.setPadding(29, 0, 29, 0)
            // The nameplate straddles the shrunk disc (36,-14,208),
            // riding higher than the disc's bottom edge: centered
            // on the edge it would span y 179..209 and cover the
            // calendar card's top frame (the card starts at
            // y=198). Centered at 180 it spans y 165..195 — its
            // bottom edge still crosses the disc's rim (194) by
            // a pixel, so it reads as a nameplate, and clears
            // the card frame by 3px.
            destPlateCenterX = 140
            destPlateBottomY = 180
        } else {
            setLandscapeLp(standbyAvatarHalo, 0, 0, 340, 340)
            standbyAvatarHalo.background = roundedBg(0x17FFFFFF, 170f)
            setLandscapeLp(standbyAvatarRim, 8, 8, 324, 324)
            standbyAvatarRim.background = roundedBg(0x75FFFFFF, 162f)
            setLandscapeLp(standbyPrimaryCard, 11, 11, 318, 318)
            standbyPrimaryCard.background = roundedBg(Color.WHITE, 159f)
            standbyPrimaryCard.outlineProvider = roundedOutline(159f)
            setLandscapeLp(standbyAvatarImage, 14, 29, 290, 290)
            setLandscapeLp(standbyAvatarVideo, 14, 29, 290, 290)
            standbyPrimaryTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 23f)
            standbyPrimaryTitle.setPadding(44, 0, 44, 0)
            // The nameplate straddles the full disc (11,11,318).
            destPlateCenterX = 170
            destPlateBottomY = 329
        }
        layoutDestPlate()
        val cardH = if (landscapeCalBand) 110 else 152
        setLandscapeLp(landscapeCalCard, -86, 198, 452, cardH)
        val viewH = cardH - 40
        val vpLp = landscapeCalViewport.layoutParams as FrameLayout.LayoutParams
        if (vpLp.height != viewH) {
            vpLp.height = viewH
            landscapeCalViewport.layoutParams = vpLp
        }
        val fadeLp = landscapeCalFade.layoutParams as FrameLayout.LayoutParams
        val fadeTop = 34 + viewH - 22
        if (fadeLp.topMargin != fadeTop) {
            fadeLp.topMargin = fadeTop
            landscapeCalFade.layoutParams = fadeLp
        }
        setPortraitBandOffset(landscapeCalBand)
        setWeeklyBandOffset(landscapeCalBand)
    }

    // Event text matches the weekly forecast's date labels (15px),
    // as does the time column. All-day events get a faint mint
    // wash across the row so they read as day-spanning at a
    // glance, distinct from timed rows; the 終日 label stays.
    private fun landscapeCalEventRow(time: String, title: String, allDay: Boolean): LinearLayout {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        if (allDay) {
            row.setPadding(6, 0, 6, 0)
            row.background = roundedBg(0x2A3DD598, 6f, 0, 0)
        }
        row.addView(
            label(time, 15).apply {
                setTextColor(0xFFB4C1DF.toInt())
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                isSingleLine = true
                ellipsize = android.text.TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(128, 27),
        )
        row.addView(
            label(title, 15).apply {
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                isSingleLine = true
                ellipsize = android.text.TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, 27, 1f),
        )
        return row
    }

    private fun landscapeCalNoteRow(text: String, color: Int): LinearLayout {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        row.addView(
            label(text, 15).apply {
                setTextColor(color)
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                isSingleLine = true
                ellipsize = android.text.TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, 27, 1f),
        )
        return row
    }

    /**
     * Rebuilds the landscape calendar card from the current state.
     * The display decision is the shared calendarCardDisplay (the
     * same four states as the phone's card); the card shows one
     * day at a time — the tab selection from
     * calTabSelectedDate — and calendarTabDisplay picks that
     * day's rows or its empty label. The auto-scroll restarts
     * with each rebuild, so it always applies to the selected
     * day's list. Key-guarded: it only rebuilds when the display
     * actually changes, so the per-second clock tick can call it
     * freely.
     */
    private fun updateLandscapeCalendarCard() {
        if (portraitMode || !::landscapeCalCard.isInitialized) return
        val st = EchoMuseRuntime.state.value
        val zone = java.time.ZoneId.systemDefault()
        val nowLdt = LocalDateTime.now()
        val today = nowLdt.toLocalDate()
        val selected = calTabSelectedDate(today)
        val groups = if (st.calendarIcsSet) {
            bucketizeCalendarEvents(st.calendarEvents, nowLdt, zone)
        } else {
            emptyList()
        }
        val display = calendarCardDisplay(st.calendarFetchStatus, groups, today)
        val key = today.toString() + "|" + st.calendarFetchStatus.name + "|" +
            landscapeCalBand + "|tab=" + selected + "|" +
            groups.joinToString("|") { g ->
                g.dayLabel + g.events.joinToString(",") { e -> e.startMs.toString() + ":" + e.summary }
            }
        if (key == lastLandscapeCalKey) return
        lastLandscapeCalKey = key
        val show = display !is CalendarCardDisplay.Hidden
        applyLandscapeCalendarLayout(show)
        if (!show) {
            landscapeCalCard.visibility = View.GONE
            stopLandscapeCalScroll()
            return
        }
        styleCalTab(landscapeCalTabToday, calTabOffset == 0, 11f)
        styleCalTab(landscapeCalTabTomorrow, calTabOffset == 1, 11f)
        landscapeCalRows.removeAllViews()
        landscapeCalRows.translationY = 0f
        when (display) {
            is CalendarCardDisplay.Hidden -> Unit
            is CalendarCardDisplay.FetchFailed ->
                landscapeCalRows.addView(landscapeCalNoteRow("取得失敗", 0xFFFF949A.toInt()))
            is CalendarCardDisplay.Events -> {
                when (val tab = calendarTabDisplay(display.groups, selected, today)) {
                    is CalendarTabDisplay.Events -> {
                        val dayStartMs = tab.group.date.atStartOfDay(zone).toInstant().toEpochMilli()
                        for (e in tab.group.events.take(12)) {
                            landscapeCalRows.addView(
                                landscapeCalEventRow(
                                    calendarTimeLabel(e, dayStartMs, zone),
                                    e.summary,
                                    e.allDay,
                                )
                            )
                        }
                    }
                    is CalendarTabDisplay.Empty ->
                        landscapeCalRows.addView(landscapeCalNoteRow(tab.label, Color.WHITE))
                }
            }
        }
        landscapeCalCard.visibility = View.VISIBLE
        landscapeCalCard.post { restartLandscapeCalScroll() }
    }

    private fun stopLandscapeCalScroll() {
        landscapeCalJob?.cancel()
        landscapeCalJob = null
        if (::landscapeCalRows.isInitialized) landscapeCalRows.translationY = 0f
        if (::landscapeCalThumb.isInitialized) landscapeCalThumb.visibility = View.GONE
        if (::landscapeCalFade.isInitialized) landscapeCalFade.visibility = View.GONE
    }

    /**
     * Auto-scroll for the landscape calendar card: when the rows
     * overflow the fixed frame, the content slowly scrolls up —
     * this is a standby display, so nobody swipes it — with a pause
     * at both ends, then loops. The bottom fade and the scrollbar
     * thumb keep the overflow perceptible while parked at the top.
     */
    private fun restartLandscapeCalScroll() {
        stopLandscapeCalScroll()
        if (landscapeCalCard.visibility != View.VISIBLE) return
        // The rows container is measured AT_MOST the viewport, so
        // its measured height never exceeds the frame even when
        // the rows overflow — v9.2 read exactly that height, got
        // maxOff = 0 on every rebuild, and the scroll job (and
        // the fade/thumb) never started. Row heights are fixed
        // at 27px, so the content height is computed from the row
        // count, and the viewport height from its layout params.
        val contentH = landscapeCalRows.childCount * 27
        val viewH = (landscapeCalViewport.layoutParams as FrameLayout.LayoutParams).height
        val maxOff = contentH - viewH
        if (maxOff <= 0) return
        landscapeCalFade.visibility = View.VISIBLE
        // Scrollbar track: y 40 .. card bottom - 6.
        val trackTop = 40
        val trackH = landscapeCalCard.height - 46
        val thumbH = maxOf(18, viewH * trackH / contentH)
        val thumbLp = landscapeCalThumb.layoutParams as FrameLayout.LayoutParams
        thumbLp.height = thumbH
        thumbLp.topMargin = trackTop
        landscapeCalThumb.layoutParams = thumbLp
        landscapeCalThumb.visibility = View.VISIBLE
        fun placeThumb(off: Float) {
            val lp = landscapeCalThumb.layoutParams as FrameLayout.LayoutParams
            val y = trackTop + ((trackH - thumbH) * off / maxOff).toInt()
            if (lp.topMargin != y) {
                lp.topMargin = y
                landscapeCalThumb.layoutParams = lp
            }
        }
        landscapeCalJob = uiScope.launch {
            suspend fun pause(ms: Long) {
                var waited = 0L
                while (waited < ms) {
                    val chunk = minOf(200L, ms - waited)
                    delay(chunk)
                    waited += chunk
                }
            }
            while (isActive) {
                if (!standbyContainer.isShown) {
                    pause(400L)
                    continue
                }
                landscapeCalRows.translationY = 0f
                placeThumb(0f)
                pause(2_000L)
                var off = 0f
                val stepMs = 33L
                val stepPx = 30f * stepMs / 1000f // ~30 px/s upward scroll
                while (isActive && off < maxOff) {
                    if (!standbyContainer.isShown) break
                    off = minOf(maxOff.toFloat(), off + stepPx)
                    landscapeCalRows.translationY = -off
                    placeThumb(off)
                    delay(stepMs)
                }
                if (off >= maxOff) pause(1_500L)
            }
        }
    }

    private fun renderCall(st: EchoMuseUiState) {
        updateCallRemainingText()
        callName.text = st.museName
        val countdown = st.callPhase == CallPhase.LISTENING && st.hangupSeconds > 0
        callHeaderText.setTextColor(if (countdown) 0xFFFFD38A.toInt() else mint)
        callHeaderText.text = when (st.callPhase) {
            CallPhase.CONNECTING -> "接続中"
            CallPhase.WAKING_VM -> "起動しています（通常5〜15秒）"
            CallPhase.LISTENING -> if (countdown) "あと${st.hangupSeconds}秒で終了　話すと続きます" else "聞いています"
            CallPhase.THINKING -> "考えています"
            CallPhase.SPEAKING -> "${st.museName} が話しています"
            CallPhase.IDLE -> ""
        }
        // Keep the surface attached while waiting for the first live frame.
        val live = st.callUsesVideo && st.liveVideoActive
        callLiveVideoView.visibility = when {
            live -> View.VISIBLE
            st.callUsesVideo -> View.INVISIBLE
            else -> View.GONE
        }
        if (live && st.liveVideoWidth > 0 && st.liveVideoHeight > 0 &&
            (st.liveVideoWidth != lastLiveVideoW || st.liveVideoHeight != lastLiveVideoH)) {
            lastLiveVideoW = st.liveVideoWidth
            lastLiveVideoH = st.liveVideoHeight
            applyAspectFitMatrix(callLiveVideoView, lastLiveVideoW, lastLiveVideoH)
        }
        val assets = st.avatarAssets
        val clip = if (st.callUsesVideo) null else when (st.callPhase) {
            CallPhase.CONNECTING, CallPhase.WAKING_VM -> assets.wakingClip
            CallPhase.THINKING -> assets.workingClip
            else -> assets.idleClip
        }
        showClip(callAvatarVideo, clip, assets)
        val still = !live && loadedStillBitmap != null
        if (still) callAvatarImage.setImageBitmap(loadedStillBitmap)
        callAvatarImage.visibility = if (still) View.VISIBLE else View.GONE
        val visualize = !live && !still && clip == null
        stageVisualizer.visibility = if (visualize) View.VISIBLE else View.GONE
        if (visualize) stageVisualizer.updateState(st.callPhase, st.micRms)
        val transcript = st.transcriptText.ifBlank {
            if (st.callPhase == CallPhase.LISTENING) "どうぞ、お話しください。" else ""
        }
        if (transcript != lastRenderedTranscript) {
            lastRenderedTranscript = transcript
            captionTextView.text = transcript
            if (!userScrolledUp) captionScrollView.post { captionScrollView.fullScroll(View.FOCUS_DOWN) }
        }
        bargeInBtn.visibility = if (st.callPhase == CallPhase.SPEAKING) View.VISIBLE else View.GONE
    }

    private fun renderSetup(st: EchoMuseUiState) {
        val step = st.effectiveSetupStep
        setupCloseBtn.visibility = if (st.hasSdkToken && st.isPaired) View.VISIBLE else View.GONE

        setupPrimaryBtn.background = roundedBg(if (step == 2 && st.pairingWindowOpen) 0xFFF59E0B.toInt() else mint, 30f)
        when (step) {
            1 -> {
                setupStepHeader.text = "SDKトークン"
                setupTitle.text = "トークンの登録"
                setupStatus.text = if (st.hasSdkToken) {
                    "登録済み: ${st.sdkTokenMasked}\n(${st.sdkTokenFingerprint})"
                } else {
                    "gadgets.muse.ai の Settings > SDK tokens で発行した 48文字のトークン（mgst_...）を登録してください。"
                }
                if (st.hasSdkToken) {
                    setupPrimaryBtn.text = "次へ：ペアリング ▶"
                    setupPrimaryBtn.setOnClickListener { EchoMuseRuntime.openSetupStep(2) }
                    setupSecondaryBtn.visibility = View.VISIBLE
                    setupSecondaryBtn.text = "変更"
                    setupSecondaryBtn.setOnClickListener { showTokenInputDialog() }
                } else {
                    setupPrimaryBtn.text = "画面でトークンを入力"
                    setupPrimaryBtn.setOnClickListener { showTokenInputDialog() }
                    setupSecondaryBtn.visibility = View.GONE
                }

                setupHelpTitle.text = "PCから登録する場合"
                setupHelp.text = "USBで接続し、リポジトリ直下で次のコマンドを実行します。\npwsh scripts/set-sdk-token.ps1 mgst_..."
            }
            2 -> {
                setupStepHeader.text = "Bluetooth ペアリング"
                setupTitle.text = "${st.bleName}"
                if (st.pairingWindowOpen) {
                    val mm = st.pairingRemainingSec / 60
                    val ss = st.pairingRemainingSec % 60
                    setupStatus.text = "📡 受付中（残り %02d:%02d）\n%s".format(mm, ss, st.pairingStatusText)
                    setupPrimaryBtn.text = "受付を停止"

                    setupPrimaryBtn.setOnClickListener { EchoMuseRuntime.stopBlePairing() }
                } else {
                    setupStatus.text = st.pairingStatusText.ifEmpty { "受付を開始すると、10分間接続できます。" }
                    setupPrimaryBtn.text = "受付を開始（10分間）"
                    setupPrimaryBtn.setOnClickListener { EchoMuseRuntime.startBlePairing() }
                }
                setupSecondaryBtn.visibility = View.VISIBLE
                setupSecondaryBtn.text = "◀ トークン"
                setupSecondaryBtn.setOnClickListener {
                    EchoMuseRuntime.stopBlePairing()
                    EchoMuseRuntime.openSetupStep(1)
                }

                setupHelpTitle.text = "スマホの Muse アプリで接続"
                setupHelp.text = "Settings → Devices → Developer mode で「Allow community devices」を有効にします。\n" +
                    "「Add Device」から上のデバイスを選び、表示されたWi-Fiに接続してください。"
            }
            else -> {
                setupStepHeader.text = "接続完了"
                setupTitle.text = "✓ ${st.museName} とペアリング完了"
                setupStatus.text = "ノードID: ${st.nodeId}\n状態: ${st.linkStatusText}"
                setupPrimaryBtn.text = "スマートディスプレイを開始 ▶"

                setupPrimaryBtn.setOnClickListener { EchoMuseRuntime.openSetupStep(null) }
                setupSecondaryBtn.visibility = View.GONE

                setupHelpTitle.text = "使い方"
                setupHelp.text = "・「Hey Muse」と話しかけるか、待機画面の「タップして話す」を押すとリアルタイム音声対話が始まります。\n" +
                    "・「さようなら」と言うか右下の「終了」を押すと待機時計に戻ります。"
            }
        }
    }

    private fun renderSettings(st: EchoMuseUiState) {
        // Matches the option-button corner radius used when the
        // overlay was built (larger on the portrait phone layout).
        val optRadius = if (portraitMode) resources.displayMetrics.widthPixels / 1080f * 38f else 24f
        fun TextView.selectOption(selected: Boolean) {
            if (tag == selected) return
            tag = selected
            isSelected = selected
            setTextColor(if (selected) ink else Color.WHITE)
            background = if (selected) roundedBg(mint, optRadius) else roundedBg(0x12FFFFFF, optRadius, 0x2BFFFFFF, 1)
        }
        wakeSwitch.isChecked = st.wakeWordEnabled
        // The sensitivity chips only mean something while the wake
        // word is on: with it off they are greyed out and do not
        // take taps. The dim state is part of each chip's render
        // key (not a one-shot override after selectOption), so a
        // later render can never repaint the selected chip back to
        // mint while the toggle is off -- that was the bug behind
        // "OFFにしてもグレーアウトしない": the flip-only override
        // was undone by the next render's selectOption call.
        sensitivityDimmed = !st.wakeWordEnabled
        sensitivityCaption.setTextColor(if (sensitivityDimmed) 0xFF5B6B8C.toInt() else 0xFFB4C1DF.toInt())
        fun TextView.selectSensitivity(selected: Boolean) {
            val key: Any = if (sensitivityDimmed) "dim" else selected
            if (tag == key) return
            tag = key
            isSelected = selected && !sensitivityDimmed
            isEnabled = !sensitivityDimmed
            isClickable = !sensitivityDimmed
            when {
                sensitivityDimmed -> {
                    setTextColor(0xFF5B6B8C.toInt())
                    background = roundedBg(0x08FFFFFF, optRadius, 0x14FFFFFF, 1)
                }
                selected -> {
                    setTextColor(ink)
                    background = roundedBg(mint, optRadius)
                }
                else -> {
                    setTextColor(Color.WHITE)
                    background = roundedBg(0x12FFFFFF, optRadius, 0x2BFFFFFF, 1)
                }
            }
        }
        sensitivityButtons.forEach { (level, button) -> button.selectSensitivity(level == st.wakeSensitivity) }
        modeButtons.forEachIndexed { i, button -> button.selectOption((i == 1) == st.videoCallEnabled) }
        sessionLimitButtons.forEach { (sec, button) -> button.selectOption(sec == st.sessionLimitSec) }
        kioskSwitch.isChecked = st.kioskEnabled
        detectionLogStatus.text = detectionLogSizeText(EchoMuseRuntime.detectionLogSizeBytes())
        boardSwitch.isChecked = st.boardEnabled
        val region = st.boardRegion
        regionPrefButton.text = region?.prefName ?: "未選択"
        regionAreaButton.text = region?.areaName ?: "—"
        regionCityButton.text = region?.cityName ?: "—"
        listOf(regionPrefButton, regionAreaButton, regionCityButton).forEach { btn ->
            btn.setTextColor(ink)
            btn.background = roundedBg(mint, optRadius)
        }
        tokenStatus.text = if (st.hasSdkToken) "登録済み" else "未登録"
        pairStatus.text = st.bleName + " ・ " + if (st.isPaired) st.linkStatusText else "未接続"
        calendarStatus.text = if (st.calendarIcsSet) "設定済み" else "未設定"
        destStatus.text = st.destLabel +
            if (st.destEntryCount > 0) "（${st.destEntryCount}件）" else ""
        slideshowStatus.text = when {
            st.slideshowCount == 0 -> "未登録"
            st.slideshowPinnedIndex >= 0 -> "${st.slideshowCount}枚・固定中"
            else -> "${st.slideshowCount}枚"
        }
        transitionButton.text = transitionLabel(st.slideshowTransition)
    }

    private fun stillCacheKey(assets: AvatarAssets): String? {
        val file = assets.stillFile?.takeIf { it.isFile } ?: return null
        return "${assets.ownerKey}|${file.absolutePath}|${assets.revision}|${assets.stillVersion}|${file.lastModified()}|${file.length()}"
    }

    private fun ensureStillBitmapLoaded(assets: AvatarAssets) {
        val key = stillCacheKey(assets)
        if (key == loadedStillKey) return
        loadedStillKey = key
        val path = assets.stillFile?.takeIf { it.isFile }?.absolutePath
        loadedStillBitmap = if (path != null) {
            try {
                BitmapFactory.decodeFile(path)
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
    }

    private fun avatarVideo() = TextureView(this).apply {
        visibility = View.GONE
        isOpaque = false
        val view = this
        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                if (resumed && view.isShown) renderState(EchoMuseRuntime.state.value)
            }

            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                if (view === clipTarget) clipPlayer?.let { applyAspectFitMatrix(view, it.videoWidth, it.videoHeight) }
            }

            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                if (view === clipTarget) releaseClip()
                return true
            }

            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
        }
    }

    private fun showClip(view: TextureView, file: File?, assets: AvatarAssets) {
        view.visibility = if (file == null) View.GONE else View.VISIBLE
        if (view === clipTarget && playingClip == file && playingAssets == assets) return
        releaseClip()
        if (!resumed || file == null) return
        val texture = view.surfaceTexture ?: return
        val player = MediaPlayer()
        clipPlayer = player
        clipTarget = view
        playingClip = file
        playingAssets = assets
        try {
            player.setDataSource(file.absolutePath)
            val surface = Surface(texture)
            try {
                player.setSurface(surface)
            } finally {
                surface.release()
            }
            player.setVolume(0f, 0f)
            player.isLooping = true
            player.setOnVideoSizeChangedListener { mp, w, h ->
                if (mp === clipPlayer) applyAspectFitMatrix(view, w, h)
            }
            player.setOnPreparedListener { if (it === clipPlayer) it.start() }
            player.setOnErrorListener { mp, _, _ ->
                if (mp === clipPlayer) releaseClip()
                true
            }
            player.prepareAsync()
        } catch (_: Exception) {
            releaseClip()
        }
    }

    private fun releaseClip() {
        val player = clipPlayer
        clipPlayer = null
        clipTarget = null
        playingClip = null
        playingAssets = null
        player?.release()
    }

    private fun applyAspectFitMatrix(view: TextureView, videoW: Int, videoH: Int) {
        val vw = view.width.toFloat()
        val vh = view.height.toFloat()
        if (vw <= 0f || vh <= 0f || videoW <= 0 || videoH <= 0) return
        val videoAspect = videoW.toFloat() / videoH.toFloat()
        val viewAspect = vw / vh
        val scaleX: Float
        val scaleY: Float
        if (videoAspect > viewAspect) {
            scaleX = 1f
            scaleY = viewAspect / videoAspect
        } else {
            scaleX = videoAspect / viewAspect
            scaleY = 1f
        }
        val m = Matrix()
        m.setScale(scaleX, scaleY, vw / 2f, vh / 2f)
        view.setTransform(m)
    }

    private fun roundedOutline(radiusPx: Float): ViewOutlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
        }
    }

    private fun roundedBg(
        fillColor: Int,
        radiusPx: Float,
        strokeColor: Int = 0,
        strokeWidthPx: Int = 0,
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusPx
        setColor(fillColor)
        if (strokeWidthPx > 0) setStroke(strokeWidthPx, strokeColor)
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
}
