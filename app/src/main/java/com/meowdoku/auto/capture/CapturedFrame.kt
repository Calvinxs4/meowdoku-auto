package com.meowdoku.auto.capture

import android.graphics.Bitmap

/** Imagem capturada. O bitmap não é alterado nem reciclado depois de publicado. */
class CapturedFrame(val bitmap: Bitmap, val capturedAtMillis: Long)

object Frames {
    val store = FrameStore<CapturedFrame>()
}
