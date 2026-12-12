package com.meowdoku.auto.recognition

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import org.junit.Assert.assertEquals
import org.junit.Test

/** Testa o leitor de PNG e o redimensionamento dos testes (sem AWT). */
class PngDecoderTest {

    /** Monta um PNG RGB 8 bits aplicando o filtro dado a todas as linhas. */
    private fun png(w: Int, h: Int, rgb: (Int, Int) -> Int, filter: Int): ByteArray {
        val bpp = 3
        val stride = w * bpp
        val raw = Array(h) { y -> ByteArray(stride) { i -> (rgb(i / bpp, y) shr (16 - 8 * (i % bpp)) and 0xFF).toByte() } }
        val body = ByteArrayOutputStream()
        for (y in 0 until h) {
            body.write(filter)
            for (i in 0 until stride) {
                val a = if (i >= bpp) raw[y][i - bpp].toInt() and 0xFF else 0
                val b = if (y > 0) raw[y - 1][i].toInt() and 0xFF else 0
                val c = if (y > 0 && i >= bpp) raw[y - 1][i - bpp].toInt() and 0xFF else 0
                val p = a + b - c
                val paeth = minOf(Math.abs(p - a) to a, Math.abs(p - b) to b, Math.abs(p - c) to c, compareBy { it.first }).second
                val pred = when (filter) { 0 -> 0; 1 -> a; 2 -> b; 3 -> (a + b) / 2; else -> paeth }
                body.write((raw[y][i].toInt() - pred) and 0xFF)
            }
        }
        val deflater = Deflater()
        deflater.setInput(body.toByteArray())
        deflater.finish()
        val z = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (!deflater.finished()) z.write(buf, 0, deflater.deflate(buf))
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        fun chunk(type: String, data: ByteArray) {
            fun int(v: Int) = byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte())
            out.write(int(data.size)); out.write(type.toByteArray(Charsets.ISO_8859_1)); out.write(data)
            val crc = CRC32(); crc.update(type.toByteArray(Charsets.ISO_8859_1)); crc.update(data)
            out.write(int(crc.value.toInt()))
        }
        chunk("IHDR", byteArrayOf(0, 0, 0, w.toByte(), 0, 0, 0, h.toByte(), 8, 2, 0, 0, 0))
        chunk("IDAT", z.toByteArray())
        chunk("IEND", ByteArray(0))
        return out.toByteArray()
    }

    private fun color(x: Int, y: Int) = (0xFF shl 24) or (((x * 37 + y * 11) and 0xFF) shl 16) or (((x * 5 + y * 53) and 0xFF) shl 8) or ((x * y * 7 + 3) and 0xFF)

    @Test
    fun decodesEveryPngFilter() {
        for (filter in 0..4) {
            val g = PngDecoder.decode(png(13, 9, ::color, filter))
            assertEquals(13, g.width)
            assertEquals(9, g.height)
            for (y in 0 until 9) for (x in 0 until 13) assertEquals("filtro $filter em ($x,$y)", color(x, y), g.argb(x, y))
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonPng() {
        PngDecoder.decode(ByteArray(40))
    }

    @Test
    fun scalingKeepsSizeAndFlatColor() {
        val flat = TestImages.blank(20, 10, TestImages.BACKGROUND)
        for ((w, h) in listOf(10 to 5, 40 to 20, 33 to 17)) {
            val s = TestImages.scaled(flat, w, h)
            assertEquals(w, s.width)
            assertEquals(h, s.height)
            for (y in 0 until h) for (x in 0 until w) assertEquals(TestImages.BACKGROUND, s.argb(x, y))
        }
    }

    @Test
    fun identityScalingKeepsPixels() {
        val g = PngDecoder.decode(png(8, 8, ::color, 4))
        val s = TestImages.scaled(g, 8, 8)
        for (y in 0 until 8) for (x in 0 until 8) assertEquals(g.argb(x, y), s.argb(x, y))
    }

    @Test
    fun upscalingInterpolatesBetweenNeighbours() {
        val g = PixelGrid(2, 1, intArrayOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt()))
        val s = TestImages.scaled(g, 4, 1)
        assertEquals(0xFF000000.toInt(), s.argb(0, 0))
        assertEquals(0xFFFFFFFF.toInt(), s.argb(3, 0))
        val mid = s.argb(1, 0) and 0xFF
        assertEquals(true, mid in 1..254)
    }
}
