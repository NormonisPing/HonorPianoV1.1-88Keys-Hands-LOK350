package com.example.honorpiano

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View

class PianoWaterfallView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    // 完整 88 键音域: A0 (21) ~ C8 (108)
    private var minPitch = 21
    private var maxPitch = 108

    private var song: Song? = null
    private var synth: PianoSynthEngine? = null

    var isPlaying: Boolean = false
        private set
    var speedMultiplier: Float = 1.0f
    var handMode: Int = 0       // 0=双手, 1=仅右手, 2=仅左手
    var showHandsOverlay: Boolean = true // 虚拟教学手形开关

    private var currentBeat: Float = 0f
    private var lastFrameMs: Long = 0L
    private var nextTriggerIndex: Int = 0
    private var maxBeat: Float = 16f

    private val bgPaint = Paint().apply { color = Color.parseColor("#080B12") }
    private val laneLinePaint = Paint().apply { color = Color.parseColor("#131B2A"); strokeWidth = 1.5f }
    private val beatLinePaint = Paint().apply { color = Color.parseColor("#1E293B"); strokeWidth = 2f }
    private val rightNotePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F97316") }
    private val leftNotePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#38BDF8") }
    private val mutedNotePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#334155") }

    private val noteTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 16f
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }

    private val whiteKeyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F8FAFC") }
    private val blackKeyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A") }
    private val activeRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FB923C") }
    private val activeLeftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#38BDF8") }
    private val activeBlackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FACC15") }

    private val keyBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#475569")
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
    }
    private val keyLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#334155")
        textSize = 12f
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }
    private val strikeLinePaint = Paint().apply { color = Color.parseColor("#22C55E"); strokeWidth = 4f }

    private val palmRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#A6F97316") }
    private val palmLeftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#A638BDF8") }
    private val fingerActivePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FACC15") }
    private val fingerStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
    }
    private val fingerNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0B0F19")
        textSize = 16f
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }

    fun setFull88Keys(full: Boolean) {
        if (full) {
            minPitch = 21
            maxPitch = 108
        } else {
            minPitch = 48
            maxPitch = 84
        }
        invalidate()
    }

    fun loadSong(s: Song, synthEngine: PianoSynthEngine) {
        song = s
        synth = synthEngine
        maxBeat = (s.notes.maxOfOrNull { it.startBeat + it.durationBeats } ?: 16f) + 2f
        restart()
    }

    fun restart() {
        currentBeat = 0f
        nextTriggerIndex = 0
        lastFrameMs = SystemClock.elapsedRealtime()
        isPlaying = true
        postInvalidateOnAnimation()
    }

    fun togglePlayPause(): Boolean {
        isPlaying = !isPlaying
        if (isPlaying) {
            lastFrameMs = SystemClock.elapsedRealtime()
            postInvalidateOnAnimation()
        }
        return isPlaying
    }

    private fun isBlackKey(pitch: Int): Boolean = when (pitch % 12) {
        1, 3, 6, 8, 10 -> true
        else -> false
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawRect(0f, 0f, w, h, bgPaint)
        val currentSong = song ?: return

        val now = SystemClock.elapsedRealtime()
        if (isPlaying) {
            val dtSec = ((now - lastFrameMs).coerceIn(0L, 100L)) / 1000f
            val beatsPerSec = (currentSong.bpm / 60f) * speedMultiplier
            currentBeat += dtSec * beatsPerSec
            if (currentBeat > maxBeat) isPlaying = false
        }
        lastFrameMs = now

        val handAreaHeight = if (showHandsOverlay) h * 0.16f else 0f
        val keyboardHeight = h * 0.24f
        val waterfallBottom = h - keyboardHeight - handAreaHeight
        val pixelsPerBeat = waterfallBottom / 6.5f

        val whiteNotes = (minPitch..maxPitch).filter { !isBlackKey(it) }
        val whiteW = w / whiteNotes.size
        val keyRects = HashMap<Int, RectF>()

        whiteNotes.forEachIndexed { idx, p ->
            val left = idx * whiteW
            keyRects[p] = RectF(left, waterfallBottom, left + whiteW, waterfallBottom + keyboardHeight)
            canvas.drawLine(left, 0f, left, waterfallBottom, laneLinePaint)
        }
        val blackW = whiteW * 0.62f
        val blackH = keyboardHeight * 0.60f
        for (p in minPitch..maxPitch) {
            if (!isBlackKey(p)) continue
            val prev = keyRects[p - 1] ?: continue
            val left = prev.right - blackW / 2f
            keyRects[p] = RectF(left, waterfallBottom, left + blackW, waterfallBottom + blackH)
        }

        val startBeatGrid = currentBeat.toInt()
        val endBeatGrid = (currentBeat + 7f).toInt()
        for (b in startBeatGrid..endBeatGrid) {
            val y = waterfallBottom - (b - currentBeat) * pixelsPerBeat
            if (y in 0f..waterfallBottom) canvas.drawLine(0f, y, w, y, beatLinePaint)
        }

        val notes = currentSong.notes
        while (nextTriggerIndex < notes.size && notes[nextTriggerIndex].startBeat <= currentBeat) {
            val ev = notes[nextTriggerIndex]
            nextTriggerIndex++
            if (isPlaying) {
                val shouldPlay = when (handMode) {
                    1 -> ev.hand == 0
                    2 -> ev.hand == 1
                    else -> true
                }
                if (shouldPlay) {
                    val durSec = (ev.durationBeats * 60f) / (currentSong.bpm * speedMultiplier)
                    synth?.playNote(ev.pitch, durSec, if (ev.hand == 0) 0.78f else 0.56f)
                }
            }
        }

        val activeHands = HashMap<Int, Int>()
        val activeRightCenters = ArrayList<Pair<Float, Int>>()
        val activeLeftCenters = ArrayList<Pair<Float, Int>>()

        for (ev in notes) {
            val noteEnd = ev.startBeat + ev.durationBeats
            if (noteEnd < currentBeat - 0.1f) continue
            if (ev.startBeat > currentBeat + 7.2f) break

            val kRect = keyRects[ev.pitch.coerceIn(minPitch, maxPitch)] ?: continue
            val bottomY = waterfallBottom - (ev.startBeat - currentBeat) * pixelsPerBeat
            val topY = waterfallBottom - (noteEnd - currentBeat) * pixelsPerBeat

            if (ev.startBeat <= currentBeat && noteEnd >= currentBeat) {
                activeHands[ev.pitch] = ev.hand
                if (ev.hand == 0) activeRightCenters.add(kRect.centerX() to ev.finger)
                else activeLeftCenters.add(kRect.centerX() to ev.finger)
            }

            val isMuted = (handMode == 1 && ev.hand == 1) || (handMode == 2 && ev.hand == 0)
            val paint = when {
                isMuted -> mutedNotePaint
                ev.hand == 0 -> rightNotePaint
                else -> leftNotePaint
            }

            val drawRect = RectF(kRect.left + 1.5f, topY, kRect.right - 1.5f, bottomY.coerceAtMost(waterfallBottom))
            if (drawRect.bottom > drawRect.top) {
                canvas.drawRoundRect(drawRect, 6f, 6f, paint)
                if (drawRect.height() >= 22f && !isMuted && whiteW >= 18f) {
                    canvas.drawText("${ev.finger}", drawRect.centerX(), drawRect.bottom - 5f, noteTextPaint)
                }
            }
        }

        canvas.drawLine(0f, waterfallBottom, w, waterfallBottom, strikeLinePaint)

        for (p in whiteNotes) {
            val r = keyRects[p] ?: continue
            val activeHand = activeHands[p]
            val pPaint = when (activeHand) {
                0 -> activeRightPaint
                1 -> activeLeftPaint
                else -> whiteKeyPaint
            }
            canvas.drawRect(r, pPaint)
            canvas.drawRect(r, keyBorderPaint)
            if (p == 60 || (p % 12 == 0 && whiteW >= 16f)) {
                val txt = if (p == 60) "C4" else "C${(p / 12) - 1}"
                canvas.drawText(txt, r.centerX(), r.bottom - 6f, keyLabelPaint)
            }
        }

        for (p in minPitch..maxPitch) {
            if (!isBlackKey(p)) continue
            val r = keyRects[p] ?: continue
            val pPaint = if (activeHands.containsKey(p)) activeBlackPaint else blackKeyPaint
            canvas.drawRoundRect(r, 3f, 3f, pPaint)
        }

        // 绘制虚拟教学手形（手掌轮廓 + 5根手指落点与指法数字）
        if (showHandsOverlay) {
            val handTop = waterfallBottom + keyboardHeight
            drawVirtualHand(canvas, activeLeftCenters, handTop, handAreaHeight, isLeft = true, fallbackX = w * 0.32f)
            drawVirtualHand(canvas, activeRightCenters, handTop, handAreaHeight, isLeft = false, fallbackX = w * 0.65f)
        }

        if (isPlaying) postInvalidateOnAnimation()
    }

    private fun drawVirtualHand(
        canvas: Canvas,
        activeCenters: List<Pair<Float, Int>>,
        topY: Float,
        areaH: Float,
        isLeft: Boolean,
        fallbackX: Float
    ) {
        val anchorX = if (activeCenters.isNotEmpty()) {
            activeCenters.map { it.first }.average().toFloat()
        } else {
            fallbackX
        }
        val palmPaint = if (isLeft) palmLeftPaint else palmRightPaint
        val palmWidth = 170f
        val palmRect = RectF(
            (anchorX - palmWidth / 2f).coerceIn(12f, width - palmWidth - 12f),
            topY + areaH * 0.38f,
            (anchorX + palmWidth / 2f).coerceIn(palmWidth + 12f, width - 12f),
            topY + areaH * 0.92f
        )
        canvas.drawRoundRect(palmRect, 36f, 36f, palmPaint)

        val fingerOffsets = if (isLeft) {
            listOf(5 to -68f, 4 to -34f, 3 to 0f, 2 to 34f, 1 to 68f)
        } else {
            listOf(1 to -68f, 2 to -34f, 3 to 0f, 4 to 34f, 5 to 68f)
        }
        val activeSet = activeCenters.map { it.second }.toSet()

        for ((fNum, dx) in fingerOffsets) {
            val fx = (palmRect.centerX() + dx).coerceIn(22f, width - 22f)
            val fy = topY + areaH * 0.24f
            val radius = if (activeSet.contains(fNum)) 22f else 16f
            canvas.drawCircle(fx, fy, radius, if (activeSet.contains(fNum)) fingerActivePaint else palmPaint)
            canvas.drawCircle(fx, fy, radius, fingerStrokePaint)
            canvas.drawText(fNum.toString(), fx, fy + 6f, fingerNumPaint)
        }
    }
}
