package com.irfan.aura

import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.View

class SkyView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    val renderer = SkyRenderer(context)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        renderer.draw(canvas, width, height)
    }
}
