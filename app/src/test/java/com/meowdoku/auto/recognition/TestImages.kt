package com.meowdoku.auto.recognition

import java.io.File
import java.io.InputStream
import java.util.zip.Inflater
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Utilitários de imagem para os testes.
 *
 * Não usa java.awt nem javax.imageio: os testes locais do AGP compilam contra o android.jar, que
 * não os tem. A leitura de PNG e o redimensionamento são feitos só com java.util.zip e aritmética.
 */
object TestImages {

    const val BACKGROUND: Int = -0x70d11 // 0xFFF8F2EF, o fundo creme do jogo
    const val WHITE: Int = -1

    fun fromStream(stream: InputStream): PixelGrid = PngDecoder.decode(stream.readBytes())

    fun fromFile(file: File): PixelGrid = PngDecoder.decode(file.readBytes())

    fun load(name: String): PixelGrid {
        val stream = TestImages::class.java.getResourceAsStream("/reference/$name.png")
            ?: error("Imagem de referência ausente: $name")
        return stream.use { fromStream(it) }
    }

    /** Redimensiona por interpolação bilinear (centros de pixel alinhados). */
    fun scaled(p: PixelGrid, width: Int, height: Int): PixelGrid {
        require(width > 0 && height > 0) { "tamanho inválido: ${width}x$height" }
        val src = p.copyPixels()
        val out = IntArray(width * height)
        val sx = p.width.toDouble() / width
        val sy = p.height.toDouble() / height
        for (y in 0 until height) {
            val fy = ((y + 0.5) * sy - 0.5).coerceIn(0.0, (p.height - 1).toDouble())
            val y0 = fy.toInt()
            val y1 = min(y0 + 1, p.height - 1)
            val wy = fy - y0
            for (x in 0 until width) {
                val fx = ((x + 0.5) * sx - 0.5).coerceIn(0.0, (p.width - 1).toDouble())
                val x0 = fx.toInt()
                val x1 = min(x0 + 1, p.width - 1)
                val wx = fx - x0
                val c00 = src[y0 * p.width + x0]
                val c10 = src[y0 * p.width + x1]
                val c01 = src[y1 * p.width + x0]
                val c11 = src[y1 * p.width + x1]
                var argb = 0xFF shl 24
                for (shift in intArrayOf(16, 8, 0)) {
                    val top = ((c00 shr shift) and 0xFF) * (1 - wx) + ((c10 shr shift) and 0xFF) * wx
                    val bottom = ((c01 shr shift) and 0xFF) * (1 - wx) + ((c11 shr shift) and 0xFF) * wx
                    val v = (top * (1 - wy) + bottom * wy + 0.5).toInt().coerceIn(0, 255)
                    argb = argb or (v shl shift)
                }
                out[y * width + x] = argb
            }
        }
        return PixelGrid(width, height, out)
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

/**
 * Leitor mínimo de PNG (sem AWT): não entrelaçado, profundidade 8 ou 16 bits, tipos de cor
 * 0 (cinza), 2 (RGB), 3 (paleta), 4 (cinza+alfa) e 6 (RGBA). Alfa é ignorado: o resultado é opaco.
 */
object PngDecoder {
    private val SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    fun decode(bytes: ByteArray): PixelGrid {
        require(bytes.size > 8 && (0 until 8).all { bytes[it] == SIGNATURE[it] }) { "não é um PNG" }
        var width = 0
        var height = 0
        var depth = 0
        var colorType = 0
        var palette = ByteArray(0)
        val data = java.io.ByteArrayOutputStream()
        var pos = 8
        while (pos + 8 <= bytes.size) {
            val length = int32(bytes, pos)
            val type = String(bytes, pos + 4, 4, Charsets.ISO_8859_1)
            val body = pos + 8
            require(length >= 0 && body + length + 4 <= bytes.size) { "PNG truncado no bloco $type" }
            when (type) {
                "IHDR" -> {
                    width = int32(bytes, body)
                    height = int32(bytes, body + 4)
                    depth = bytes[body + 8].toInt()
                    colorType = bytes[body + 9].toInt()
                    require(bytes[body + 12].toInt() == 0) { "PNG entrelaçado não é suportado" }
                }
                "PLTE" -> palette = bytes.copyOfRange(body, body + length)
                "IDAT" -> data.write(bytes, body, length)
            }
            if (type == "IEND") break
            pos = body + length + 4
        }
        require(width > 0 && height > 0) { "PNG sem IHDR" }
        require(depth == 8 || depth == 16) { "profundidade $depth não suportada" }
        val channels = when (colorType) {
            0 -> 1
            2 -> 3
            3 -> 1
            4 -> 2
            6 -> 4
            else -> error("tipo de cor $colorType não suportado")
        }
        require(colorType != 3 || depth == 8) { "paleta só com 8 bits" }
        val bpp = channels * depth / 8 // bytes por pixel
        val stride = width * bpp
        val raw = ByteArray((stride + 1) * height)
        val inflater = Inflater()
        inflater.setInput(data.toByteArray())
        var filled = 0
        while (filled < raw.size) {
            val n = inflater.inflate(raw, filled, raw.size - filled)
            if (n == 0 && (inflater.finished() || inflater.needsInput() || inflater.needsDictionary())) break
            filled += n
        }
        inflater.end()
        require(filled == raw.size) { "dados do PNG incompletos ($filled de ${raw.size})" }

        val rows = Array(height) { ByteArray(stride) }
        for (y in 0 until height) {
            val filter = raw[y * (stride + 1)].toInt()
            val line = rows[y]
            val prior = if (y > 0) rows[y - 1] else null
            System.arraycopy(raw, y * (stride + 1) + 1, line, 0, stride)
            for (i in 0 until stride) {
                val a = if (i >= bpp) line[i - bpp].toInt() and 0xFF else 0
                val b = if (prior != null) prior[i].toInt() and 0xFF else 0
                val c = if (prior != null && i >= bpp) prior[i - bpp].toInt() and 0xFF else 0
                val x = line[i].toInt() and 0xFF
                val value = when (filter) {
                    0 -> x
                    1 -> x + a
                    2 -> x + b
                    3 -> x + (a + b) / 2
                    4 -> x + paeth(a, b, c)
                    else -> error("filtro PNG $filter inválido")
                }
                line[i] = value.toByte()
            }
        }

        val step = depth / 8
        val px = IntArray(width * height)
        for (y in 0 until height) {
            val line = rows[y]
            for (x in 0 until width) {
                val o = x * bpp
                fun ch(k: Int) = line[o + k * step].toInt() and 0xFF // byte mais significativo
                val argb = when (colorType) {
                    0, 4 -> ch(0).let { g -> rgb(g, g, g) }
                    2, 6 -> rgb(ch(0), ch(1), ch(2))
                    else -> {
                        val i = ch(0)
                        require(i * 3 + 2 < palette.size) { "índice de paleta fora do limite" }
                        rgb(palette[i * 3].toInt() and 0xFF, palette[i * 3 + 1].toInt() and 0xFF, palette[i * 3 + 2].toInt() and 0xFF)
                    }
                }
                px[y * width + x] = argb
            }
        }
        return PixelGrid(width, height, px)
    }

    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    private fun int32(b: ByteArray, o: Int) =
        ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or
            ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)

    private fun paeth(a: Int, b: Int, c: Int): Int {
        val p = a + b - c
        val pa = kotlin.math.abs(p - a)
        val pb = kotlin.math.abs(p - b)
        val pc = kotlin.math.abs(p - c)
        return if (pa <= pb && pa <= pc) a else if (pb <= pc) b else c
    }
}
