package com.meowdoku.auto.recognition

import android.graphics.Bitmap
import com.meowdoku.auto.automation.modules.BoardDetector

/** Liga o reconhecimento ao contrato [BoardDetector] da automação, usando bitmaps capturados. */
class BitmapBoardDetector(
    private val recognizer: BoardRecognizer = BoardRecognizer(),
) : BoardDetector<Bitmap, BoardDetection> {

    override fun detect(frame: Bitmap): BoardDetection? =
        (recognize(frame) as? RecognitionResult.Board)?.detection

    /** Trabalho pesado: chamar fora da thread principal. */
    fun recognize(frame: Bitmap): RecognitionResult {
        val width = frame.width
        val height = frame.height
        val pixels = IntArray(width * height)
        frame.getPixels(pixels, 0, width, 0, 0, width, height)
        return recognizer.recognize(PixelGrid(width, height, pixels))
    }
}
