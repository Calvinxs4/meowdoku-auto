package com.meowdoku.auto.overlay

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs

/** Diferencia toque de arraste. Um toque sem movimento chama performClick(). */
class DragTouchListener(
    view: View,
    private val currentPosition: () -> Position,
    private val moveTo: (Int, Int) -> Unit,
) : View.OnTouchListener {

    private val slop = ViewConfiguration.get(view.context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var start = Position(0, 0)
    private var dragging = false

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouch(v: View, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX
                downY = event.rawY
                start = currentPosition()
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                if (!dragging && (abs(dx) > slop || abs(dy) > slop)) dragging = true
                if (dragging) moveTo(start.x + dx.toInt(), start.y + dy.toInt())
            }
            MotionEvent.ACTION_UP -> if (!dragging) v.performClick()
        }
        return true
    }
}
