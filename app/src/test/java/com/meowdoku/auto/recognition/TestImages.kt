package com.meowdoku.auto.recognition

import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.io.InputStream
import javax.imageio.ImageIO
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Utilitários de imagem para os testes (somente JVM). */
object TestImages {

    const val BACKGROUND: Int = -0x70d11 // 0xFFF8F2EF, o fundo creme do jogo
    const val WHITE: Int = -1

    fun fromStream(stream: InputStream): PixelGrid = fromBuffered(ImageIO.read(stream))

    fun fromFile(file: File): PixelGrid = fromBuffered(ImageIO.read(file))

    fun fromBuffered(img: BufferedImage): PixelGrid {
        val px = IntArray(img.width * img.height)
        img.getRGB(0, 0, img.width, img.height, px, 0, img.width)
        return PixelGrid(img.width, img.height, px)
    }

    fun load(name: String): PixelGrid {
        val stream = TestImages::class.java.getResourceAsStream("/reference/$name.png")
            ?: error("Imagem de referência ausente: $name")
        return stream.use { fromStream(it) }
    }

    fun scaled(p: PixelGrid, width: Int, height: Int): PixelGrid {
        val src = BufferedImage(p.width, p.height, BufferedImage.TYPE_INT_RGB)
        src.setRGB(0, 0, p.width, p.height, p.copyPixels(), 0, p.width)
        val dst = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val g = dst.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.drawImage(src, 0, 0, width, height, null)
        g.dispose()
        return fromBuffered(dst)
    }

    /** Coloca a imagem num quadro maior, em (x, y). */
    fun placed(p: PixelGrid, width: Int, height: Int, x: Int, y: Int, fill: Int = BACKGROUND): PixelGrid {
        val canvas = TestCanvas(width, height, fill)
        for (yy in 0 until p.height) for (xx in 0 until p.width) canvas.set(x + xx, y + yy, p.argb(xx, yy))
        return canvas.grid()
    }

    fun painted(p: PixelGrid, x: Int, y: Int, w: Int, h: Int, color: Int): PixelGrid {
        val canvas = TestCanvas(p.width, p.height, 0)
        System.arraycopy(p.copyPixels(), 0, canvas.pixels, 0, canvas.pixels.size)
        canvas.rect(x, y, w, h, color)
        return canvas.grid()
    }

    fun blank(width: Int, height: Int, color: Int = BACKGROUND): PixelGrid =
        TestCanvas(width, height, color).grid()
}

/** Tela de desenho simples sobre um vetor de pixels. */
class TestCanvas(val width: Int, val height: Int, background: Int) {
    val pixels = IntArray(width * height) { background }

    fun set(x: Int, y: Int, color: Int) {
        if (x in 0 until width && y in 0 until height) pixels[y * width + x] = color
    }

    fun rect(x: Int, y: Int, w: Int, h: Int, color: Int) {
        for (yy in y until y + h) for (xx in x until x + w) set(xx, yy, color)
    }

    fun disc(cx: Double, cy: Double, r: Double, color: Int) {
        for (yy in (cy - r).toInt() - 1..(cy + r).toInt() + 1) {
            for (xx in (cx - r).toInt() - 1..(cx + r).toInt() + 1) {
                val dx = xx + 0.5 - cx
                val dy = yy + 0.5 - cy
                if (dx * dx + dy * dy <= r * r) set(xx, yy, color)
            }
        }
    }

    fun line(x0: Double, y0: Double, x1: Double, y1: Double, thickness: Double, color: Int) {
        val minX = (min(x0, x1) - thickness).toInt()
        val maxX = (max(x0, x1) + thickness).toInt()
        val minY = (min(y0, y1) - thickness).toInt()
        val maxY = (max(y0, y1) + thickness).toInt()
        val dx = x1 - x0
        val dy = y1 - y0
        val len2 = dx * dx + dy * dy
        for (yy in minY..maxY) {
            for (xx in minX..maxX) {
                val px = xx + 0.5
                val py = yy + 0.5
                val t = if (len2 == 0.0) 0.0 else (((px - x0) * dx + (py - y0) * dy) / len2).coerceIn(0.0, 1.0)
                val ex = x0 + t * dx - px
                val ey = y0 + t * dy - py
                if (sqrt(ex * ex + ey * ey) <= thickness / 2) set(xx, yy, color)
            }
        }
    }

    fun grid(): PixelGrid = PixelGrid(width, height, pixels.copyOf())
}

/** Gabarito escrito à mão para uma captura de referência. */
class Truth(
    val rows: Int,
    val columns: Int,
    val maxUnknown: Int,
    val regions: List<String>,
    val cells: List<String>,
) {
    val regionCount: Int get() = regions.joinToString("").toSet().size

    companion object {
        fun parse(text: String): Truth {
            val lines = text.lines().filter { it.isNotBlank() && !it.startsWith("#") }
            val size = lines.first { it.startsWith("size ") }.split(" ")
            val rows = size[1].toInt()
            val columns = size[2].toInt()
            val maxUnknown = lines.first { it.startsWith("max_unknown ") }.split(" ")[1].toInt()
            val regionsAt = lines.indexOf("regions")
            val cellsAt = lines.indexOf("cells")
            return Truth(
                rows, columns, maxUnknown,
                lines.subList(regionsAt + 1, regionsAt + 1 + rows),
                lines.subList(cellsAt + 1, cellsAt + 1 + rows),
            ).also { t ->
                require(t.regions.all { it.length == columns } && t.cells.all { it.length == columns })
            }
        }

        fun load(name: String): Truth {
            val stream = Truth::class.java.getResourceAsStream("/reference/$name.txt")
                ?: error("Gabarito ausente: $name")
            return parse(stream.use { it.readBytes().toString(Charsets.UTF_8) })
        }
    }
}

object Reference {
    val names = listOf("level56_empty", "level56_partial", "level56_solved", "level57_empty")

    /**
     * Imagens extras e privadas, fora do Git: arquivos .png com um .txt do mesmo nome na pasta
     * indicada por MEOWDOKU_REFERENCE_DIR (padrão: app/local-reference).
     */
    fun localDirectory(): File = File(System.getenv("MEOWDOKU_REFERENCE_DIR") ?: "local-reference")

    /** Compara o reconhecimento com o gabarito; devolve as diferenças (vazio = igual). */
    fun differences(d: BoardDetection, t: Truth): List<String> {
        val out = ArrayList<String>()
        if (d.rows != t.rows || d.columns != t.columns) {
            out.add("tamanho ${d.rows}x${d.columns}, esperado ${t.rows}x${t.columns}")
            return out
        }
        val toDetected = HashMap<Char, Int>()
        val toTruth = HashMap<Int, Char>()
        for (r in 0 until t.rows) {
            for (c in 0 until t.columns) {
                val cell = d.cell(r, c)
                val letter = t.regions[r][c]
                if (cell.region >= 0) {
                    if (toDetected.getOrPut(letter) { cell.region } != cell.region) {
                        out.add("região de ($r,$c) inconsistente com as demais casas '$letter'")
                    }
                    if (toTruth.getOrPut(cell.region) { letter } != letter) {
                        out.add("região detectada ${cell.region} mistura letras ('$letter' em ($r,$c))")
                    }
                }
                if (cell.type == CellType.UNKNOWN) continue
                val expected = when (t.cells[r][c]) {
                    'C' -> CellType.CAT
                    'X' -> CellType.X
                    else -> CellType.EMPTY
                }
                if (cell.type != expected) out.add("($r,$c): ${cell.type}, esperado $expected")
            }
        }
        if (d.regionCount != t.regionCount) out.add("${d.regionCount} regiões, esperado ${t.regionCount}")
        val unknown = d.count(CellType.UNKNOWN)
        if (unknown > t.maxUnknown) out.add("$unknown casas UNKNOWN, máximo tolerado ${t.maxUnknown}")
        return out
    }

    fun recognize(p: PixelGrid): BoardDetection =
        (BoardRecognizer().recognize(p) as? RecognitionResult.Board)?.detection
            ?: error("tabuleiro não reconhecido: ${BoardRecognizer().recognize(p)}")
}
