package com.lutcam.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A parsed 3D LUT: size^3 entries, R G B bytes packed sequentially. */
data class CubeLUT(val size: Int, val data: ByteBuffer)

object LutLoader {

    fun load(ctx: Context, path: String): CubeLUT? = try {
        val stream = when {
            path.startsWith("asset:") -> ctx.assets.open(path.removePrefix("asset:"))
            path.startsWith("file:")  -> java.io.FileInputStream(path.removePrefix("file:"))
            else -> return null
        }
        val ext = path.substringAfterLast('.').lowercase()
        when (ext) {
            "cube"            -> parseCube(stream)
            "bin"             -> parseMsLut(stream)
            else              -> parsePngLut(stream)
        }
    } catch (_: Exception) { null }

    // ── .cube ────────────────────────────────────────────────────
    private fun parseCube(stream: InputStream): CubeLUT? {
        val lines = stream.bufferedReader().readLines()
        var size = 32
        val rgb = ArrayList<Float>(size * size * size * 3)
        for (raw in lines) {
            val t = raw.trim()
            if (t.isEmpty() || t.startsWith('#')) continue
            if (t.startsWith("LUT_3D_SIZE")) { size = t.split("\\s+".toRegex())[1].toInt(); continue }
            if (t.startsWith("TITLE") || t.startsWith("DOMAIN") || t.startsWith("LUT_1D")) continue
            val p = t.split("\\s+".toRegex())
            if (p.size == 3) {
                rgb += p[0].toFloatOrNull() ?: continue
                rgb += p[1].toFloatOrNull() ?: continue
                rgb += p[2].toFloatOrNull() ?: continue
            }
        }
        if (rgb.size != size * size * size * 3) return null
        val buf = ByteBuffer.allocateDirect(rgb.size)
        rgb.forEach { buf.put((it.coerceIn(0f, 1f) * 255f).toInt().toByte()) }
        buf.rewind(); return CubeLUT(size, buf)
    }

    // ── .MS-LUT binary ───────────────────────────────────────────
    private fun parseMsLut(stream: InputStream): CubeLUT? {
        val raw = stream.readBytes()
        if (raw.size < 24 || String(raw, 0, 8, Charsets.ISO_8859_1) != ".MS-LUT ") return null
        val lutSize = raw.int32LE(12)
        val dtype   = raw.int32LE(20)          // 0 = float32, else uint8
        val payload = raw.copyOfRange(24, raw.size)
        val total   = lutSize * lutSize * lutSize * 3
        val buf     = ByteBuffer.allocateDirect(total)
        if (dtype == 0) {
            val floatBytes = total * 4
            val skip = payload.size - floatBytes
            if (skip < 0) return null
            val fb = ByteBuffer.wrap(payload, skip, floatBytes)
                .order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            repeat(total) { buf.put((fb.get().coerceIn(0f, 1f) * 255f).toInt().toByte()) }
        } else {
            val skip = payload.size - total
            if (skip < 0) return null
            buf.put(payload, skip, total)
        }
        buf.rewind(); return CubeLUT(lutSize, buf)
    }

    // ── PNG / JPG / WEBP tile LUTs ───────────────────────────────
    private fun parsePngLut(stream: InputStream): CubeLUT? {
        val bmp = BitmapFactory.decodeStream(stream) ?: return null
        val w = bmp.width; val h = bmp.height
        // Detect layout
        val (lutSize, tilesPerRow) = when {
            w == 512  && h == 512  -> 64 to 8
            w == 4096 && h == 64   -> 64 to 64   // Meizu unrolled
            w == 1089 && h == 33   -> return parseLinear(bmp, 33)
            w == 512  && h == 64   -> 32 to 4
            else -> return null
        }
        val buf = ByteBuffer.allocateDirect(lutSize * lutSize * lutSize * 3)
        val px  = IntArray(lutSize * lutSize)
        for (b in 0 until lutSize) {
            val col = b % tilesPerRow; val row = b / tilesPerRow
            bmp.getPixels(px, 0, lutSize, col * lutSize, row * lutSize, lutSize, lutSize)
            for (p in px) {
                buf.put(((p shr 16) and 0xFF).toByte())
                buf.put(((p shr 8)  and 0xFF).toByte())
                buf.put(( p         and 0xFF).toByte())
            }
        }
        bmp.recycle(); buf.rewind(); return CubeLUT(lutSize, buf)
    }

    // Meizu 33×1089 linear layout
    private fun parseLinear(bmp: Bitmap, size: Int): CubeLUT {
        val px = IntArray(size * size * size)
        bmp.getPixels(px, 0, size * size, 0, 0, size * size, size)
        val buf = ByteBuffer.allocateDirect(px.size * 3)
        for (p in px) {
            buf.put(((p shr 16) and 0xFF).toByte())
            buf.put(((p shr 8)  and 0xFF).toByte())
            buf.put(( p         and 0xFF).toByte())
        }
        bmp.recycle(); buf.rewind(); return CubeLUT(size, buf)
    }

    private fun ByteArray.int32LE(offset: Int) =
        (this[offset].toInt() and 0xFF) or
        ((this[offset+1].toInt() and 0xFF) shl 8) or
        ((this[offset+2].toInt() and 0xFF) shl 16) or
        ((this[offset+3].toInt() and 0xFF) shl 24)
}
