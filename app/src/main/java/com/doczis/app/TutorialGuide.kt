package com.doczis.app

import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ImageView
import android.widget.TextView

/**
 * A simple, staged onboarding engine.
 *
 * Shows one contextual hint at a time (never dumps everything at once) with a short
 * breathing gap before auto-advancing, and lets the user dismiss the whole overlay by
 * tapping anywhere. Anchoring the bubble near a target is optional.
 */
class TutorialGuide(
    private val overlay: View,
    private val bubble: View,
    private val bubbleText: TextView,
    private val dots: TextView,
    private val icon: ImageView,
    private val skipButton: View,
) {

    data class Step(
        val text: String,
        val dot: String = "",
        val anchor: View? = null,
        val aboveAnchor: Boolean = false,
        val isSwipeHint: Boolean = false,
        val durationMs: Long = 4200L,
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private var steps: List<Step> = emptyList()
    private var index = 0
    private var onComplete: (() -> Unit)? = null
    private var swipeStepIndex = -1

    fun configure(
        steps: List<Step>,
        onComplete: (() -> Unit)? = null,
        iconRes: Int = R.drawable.ic_robot,
    ) {
        this.steps = steps
        this.onComplete = onComplete
        icon.setImageResource(iconRes)
        index = 0
        swipeStepIndex = steps.indexOfFirst { it.isSwipeHint }

        // The overlay is intentionally NOT clickable so taps pass through to the app
        // behind (and swiping the pager keeps working). Dismissal happens via the
        // explicit Skip button or when the sequence auto-completes.
        overlay.setOnClickListener(null)
        skipButton.setOnClickListener { done() }
    }

    fun start() {
        if (steps.isEmpty()) {
            done()
            return
        }
        overlay.visibility = View.VISIBLE
        overlay.alpha = 0f
        overlay.animate().alpha(1f).setDuration(260).start()
        showStep(0)
    }

    fun skip() {
        clearPending()
        if (index < steps.lastIndex) {
            index++
            showStep(index)
        } else {
            done()
        }
    }

    /** Advance immediately if we're currently showing the swipe hint. */
    fun advanceIfSwipeHint() {
        if (index == swipeStepIndex) skip()
    }

    /** Hides the overlay entirely (the dim goes away). */
    fun done() {
        clearPending()
        overlay.visibility = View.GONE
        onComplete?.invoke()
    }

    fun isShowing(): Boolean = overlay.visibility == View.VISIBLE

    private fun showStep(i: Int) {
        clearPending()
        val step = steps[i]
        index = i
        android.util.Log.d("DoczisTutorial", "showStep($i) ${step.text.take(45)}")

        bubbleText.text = step.text
        dots.text = step.dot
        icon.visibility = View.VISIBLE
        bubble.visibility = View.VISIBLE

        positionBubble(step)
        bubble.alpha = 0f
        bubble.translationY = 12f
        bubble.animate().alpha(1f).translationY(0f).setDuration(360).start()

        mainHandler.postDelayed({
            if (index == i) skip()
        }, step.durationMs)
    }

    private fun positionBubble(step: Step) {
        val anchor = step.anchor
        if (anchor == null || anchor.width == 0 || anchor.height == 0 ||
            !anchor.isAttachedToWindow
        ) {
            // Default: top-left, just below the app header (never overlapping it).
            bubble.translationX = 16f
            bubble.translationY = 88f
            return
        }

        val anchorLoc = IntArray(2)
        val overlayLoc = IntArray(2)
        anchor.getLocationInWindow(anchorLoc)
        overlay.getLocationInWindow(overlayLoc)
        val ax = anchorLoc[0] - overlayLoc[0]
        val ay = anchorLoc[1] - overlayLoc[1]

        // Clamp width so the bubble never runs off the right edge.
        val availW = overlay.width - 32
        bubble.measure(
            View.MeasureSpec.makeMeasureSpec(availW, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(overlay.height, View.MeasureSpec.AT_MOST)
        )
        val bw = bubble.measuredWidth

        val left = (ax + anchor.width / 2 - bw / 2).coerceIn(16, maxOf(16, overlay.width - bw - 16))
        var top = if (step.aboveAnchor) ay - bubble.measuredHeight - 14
        else ay + anchor.height + 14
        if (top < 16) top = ay + anchor.height + 14

        bubble.translationX = left.toFloat()
        bubble.translationY = top.toFloat()
    }

    private fun clearPending() {
        mainHandler.removeCallbacksAndMessages(null)
        bubble.animate().cancel()
        overlay.animate().cancel()
    }

    fun release() {
        clearPending()
        overlay.setOnClickListener(null)
    }
}
