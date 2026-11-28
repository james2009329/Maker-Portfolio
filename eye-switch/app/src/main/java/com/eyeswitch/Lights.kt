package com.eyeswitch

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.view.View
import android.view.animation.LinearInterpolator

/**
 * Full-screen colour reward.
 *
 * Safety: some of these students have seizure disorders that flashing light can
 * trigger. WCAG 2.3.1 allows at most three flashes per second, and this never flashes:
 * it fades in over FADE_IN_MS, drifts between two similar colours (DRIFT_MS each way),
 * and fades out over FADE_OUT_MS.
 *
 * These are constants, not settings, so nobody can speed them up by accident. Colours
 * are soft, and there's no red.
 */
class Lights(private val view: View) {

    private var animator: ValueAnimator? = null
    private val evaluator = ArgbEvaluator()

    fun show(gesture: Gesture, lengthMs: Long) {
        cancel()
        val (from, to) = colours(gesture)
        val total = lengthMs.toFloat()

        view.setBackgroundColor(from)
        view.alpha = 0f
        view.visibility = View.VISIBLE

        val anim = ValueAnimator.ofFloat(0f, total)
        anim.duration = lengthMs
        anim.interpolator = LinearInterpolator()
        anim.addUpdateListener { va ->
            val t = va.animatedValue as Float
            val alpha = when {
                t < FADE_IN_MS -> t / FADE_IN_MS
                t > total - FADE_OUT_MS -> ((total - t) / FADE_OUT_MS).coerceIn(0f, 1f)
                else -> 1f
            }
            // One slow sweep from one colour to the other and back every 2 x DRIFT_MS.
            val phase = (t % (2 * DRIFT_MS)) / DRIFT_MS
            val mix = if (phase <= 1f) phase else 2f - phase
            view.setBackgroundColor(evaluator.evaluate(smooth(mix), from, to) as Int)
            view.alpha = alpha * MAX_ALPHA
        }
        anim.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                view.visibility = View.GONE
            }
        })
        anim.start()
        animator = anim
    }

    fun cancel() {
        animator?.cancel()
        animator = null
        view.visibility = View.GONE
    }

    /** Each gesture gets its own colours, so the student can learn which is which. */
    private fun colours(g: Gesture): Pair<Int, Int> = Palette.of(g) to Palette.partnerOf(g)

    private fun smooth(x: Float) = x * x * (3f - 2f * x)

    companion object {
        private const val FADE_IN_MS = 600f
        private const val FADE_OUT_MS = 900f
        private const val DRIFT_MS = 2500f
        /** Slightly transparent so the teacher can still see the camera view. */
        private const val MAX_ALPHA = 0.85f
    }
}
