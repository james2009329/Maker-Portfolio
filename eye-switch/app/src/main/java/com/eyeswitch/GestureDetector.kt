package com.eyeswitch

import kotlin.math.abs
import kotlin.math.sign

/**
 * Readings from one camera frame.
 *
 * blink:      how shut both eyes are, 0-1 (uses the less-shut eye, so both must close)
 * lookLeft:   progress toward the left target, 0-1
 * lookRight:  progress toward the right target, 0-1
 * horizontal: raw sideways eye reading, kept so calibration can sample it
 */
data class FaceSignals(
    val blink: Float,
    val lookLeft: Float,
    val lookRight: Float,
    val horizontal: Float
)

/**
 * Raw sideways eye reading while the student looks at the middle, the left target and
 * the right target. Live readings get mapped between these three so 1.0 means looking
 * at that target, for any student and either camera position.
 */
data class Calibration(val centre: Float, val left: Float, val right: Float) {

    /** Left and right must sit on opposite sides of the middle, a clear distance apart. */
    val isValid: Boolean
        get() {
            val dl = left - centre
            val dr = right - centre
            return abs(dl) >= MIN_SPREAD && abs(dr) >= MIN_SPREAD && sign(dl) != sign(dr)
        }

    fun leftProgress(h: Float) = ((h - centre) / (left - centre)).coerceIn(0f, 1f)
    fun rightProgress(h: Float) = ((h - centre) / (right - centre)).coerceIn(0f, 1f)

    companion object {
        const val MIN_SPREAD = 0.08f
    }
}

/**
 * Turns MediaPipe's blendshape scores into FaceSignals.
 *
 * MediaPipe gives each eye an "in" (toward the nose) and "out" (toward the ear) score.
 * Looking right turns the right eye out and the left eye in, so those get averaged into
 * one sideways number: positive = right, negative = left. Using both eyes is steadier.
 */
object Blendshapes {

    fun horizontal(scores: Map<String, Float>): Float {
        fun s(name: String) = scores[name] ?: 0f
        val right = (s("eyeLookOutRight") + s("eyeLookInLeft")) / 2f
        val left = (s("eyeLookOutLeft") + s("eyeLookInRight")) / 2f
        return right - left
    }

    fun toSignals(scores: Map<String, Float>, settings: Settings, calibration: Calibration?): FaceSignals {
        fun s(name: String) = scores[name] ?: 0f
        val blink = minOf(s("eyeBlinkLeft"), s("eyeBlinkRight"))
        val h = horizontal(scores)

        if (calibration != null) {
            return FaceSignals(blink, calibration.leftProgress(h), calibration.rightProgress(h), h)
        }

        // Not calibrated yet: use the raw scores, with a manual swap for cameras that
        // report the other way round.
        var right = (s("eyeLookOutRight") + s("eyeLookInLeft")) / 2f
        var left = (s("eyeLookOutLeft") + s("eyeLookInRight")) / 2f
        if (settings.swapLeftRight) {
            val t = left
            left = right
            right = t
        }
        return FaceSignals(blink, left, right, h)
    }
}

/**
 * Decides when a held gesture counts.
 *
 * Same rule for every gesture: hold it for holdDurationMs and it fires once. It can't
 * fire again until the student lets go and refractoryMs has passed. Gestures set to
 * "Nothing" are ignored.
 */
class GestureDetector(private val settings: Settings) {

    enum class State { NO_FACE, READY, HOLDING, FIRED }

    @Volatile var state: State = State.NO_FACE
        private set

    /** The gesture currently being held, or null. */
    @Volatile var current: Gesture? = null
        private set

    /** 0.0 to 1.0, how far through the hold. Used for the fill rings. */
    @Volatile var holdProgress: Float = 0f
        private set

    private var heldSinceMs = 0L
    private var firedForThisHold = false
    private var lastFiredAtMs = 0L

    /** Call when a frame has no face. Resets everything so progress can't carry over. */
    fun onNoFace() {
        current = null
        firedForThisHold = false
        holdProgress = 0f
        state = State.NO_FACE
    }

    /** Call once per frame with a face. Returns the gesture to act on, or null. */
    fun onFace(signals: FaceSignals, nowMs: Long): Gesture? {
        val candidate = pickGesture(signals)

        // Changing gesture or letting go restarts the timer.
        if (candidate != current) {
            current = candidate
            heldSinceMs = nowMs
            firedForThisHold = false
        }

        if (candidate == null) {
            holdProgress = 0f
            state = State.READY
            return null
        }

        val heldFor = nowMs - heldSinceMs
        val hold = settings.holdDurationMs
        holdProgress = (heldFor.toFloat() / hold.toFloat()).coerceIn(0f, 1f)

        val longEnough = heldFor >= hold
        val outOfRefractory = (nowMs - lastFiredAtMs) >= settings.refractoryMs

        if (longEnough && outOfRefractory && !firedForThisHold) {
            firedForThisHold = true
            lastFiredAtMs = nowMs
            state = State.FIRED
            return candidate
        }

        state = if (firedForThisHold) State.FIRED else State.HOLDING
        return null
    }

    private fun pickGesture(s: FaceSignals): Gesture? {
        // Eyes shut means no iris to read, so the gaze reading is just noise.
        if (s.blink >= settings.blinkThreshold) {
            return if (settings.isEnabled(Gesture.BLINK)) Gesture.BLINK else null
        }

        val threshold = settings.gazeThreshold
        val left = s.lookLeft >= threshold && settings.isEnabled(Gesture.LOOK_LEFT)
        val right = s.lookRight >= threshold && settings.isEnabled(Gesture.LOOK_RIGHT)

        return when {
            left && right -> if (s.lookLeft >= s.lookRight) Gesture.LOOK_LEFT else Gesture.LOOK_RIGHT
            left -> Gesture.LOOK_LEFT
            right -> Gesture.LOOK_RIGHT
            else -> null
        }
    }

    /** Clears everything, e.g. after a setting changes. */
    fun reset() {
        onNoFace()
        lastFiredAtMs = 0L
    }
}
