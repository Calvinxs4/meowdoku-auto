package com.meowdoku.auto.recognition

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface

/** Desenha o resultado sobre uma cópia da imagem, para conferir a olho. */
object BoardAnnotator {

    fun annotate(source: Bitmap, detection: BoardDetection): Bitmap {
        val out = source.copy(Bitmap.Config.ARGB_8888, true) ?: return source
        val canvas = Canvas(out)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = maxOf(2f, out.width / 240f)
        }
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
            color = Color.WHITE
            setShadowLayer(4f, 0f, 0f, Color.BLACK)
        }
        for (cell in detection.cells) {
            val rect = detection.geometry.tileRect(cell.row, cell.column)
            stroke.color = when (cell.type) {
                CellType.CAT -> Color.rgb(0, 200, 83)
                CellType.X -> Color.rgb(229, 57, 53)
                CellType.EMPTY -> Color.argb(160, 90, 90, 90)
                CellType.UNKNOWN -> Color.rgb(255, 214, 0)
            }
            canvas.drawRect(
                rect.left + 1f, rect.top + 1f, rect.right - 1f, rect.bottom - 1f, stroke,
            )
            if (cell.type != CellType.EMPTY) {
                label.textSize = rect.height * 0.3f
                canvas.drawText(
                    DiagnosticFormatter.symbol(cell.type).toString(),
                    (rect.left + rect.right) / 2f,
                    (rect.top + rect.bottom) / 2f + label.textSize * 0.35f,
                    label,
                )
            }
        }
        return out
    }
}
