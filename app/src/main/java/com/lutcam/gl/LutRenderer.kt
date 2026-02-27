package com.lutcam.gl

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import com.lutcam.R
import com.lutcam.data.AdjustParams
import com.lutcam.util.CubeLUT
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

class LutRenderer(private val ctx: Context) : GLSurfaceView.Renderer {

    // pending updates from main thread
    @Volatile private var pendingBitmap: Bitmap? = null
    @Volatile private var pendingLut: CubeLUT?   = null
    @Volatile private var lutDirty  = false
    @Volatile private var hasLut    = false
    @Volatile var params = AdjustParams()

    private var program  = 0
    private var imgTex   = 0
    private var lutTex   = 0
    private var quadVbo  = IntArray(2)

    private var vpW = 0; private var vpH = 0
    private var frame = 0

    // uniform locations
    private var uImg = -1; private var uLut   = -1; private var uHasLut  = -1
    private var uLutI= -1; private var uExp   = -1; private var uTemp    = -1
    private var uBri = -1; private var uSat   = -1; private var uCon     = -1
    private var uGrn = -1; private var uChr   = -1; private var uRes     = -1
    private var uTime= -1

    private val VERTS = floatArrayOf(-1f,-1f, 1f,-1f, -1f,1f, 1f,1f)
    private val TEXCO = floatArrayOf( 0f, 1f, 1f, 1f,  0f,0f, 1f,0f)

    fun setImage(bmp: Bitmap) { pendingBitmap = bmp }
    fun setLut(lut: CubeLUT?) { pendingLut = lut; lutDirty = true; hasLut = lut != null }
    fun applyParams(p: AdjustParams) { params = p }

    override fun onSurfaceCreated(gl: GL10?, cfg: EGLConfig?) {
        GLES30.glClearColor(0.05f, 0.05f, 0.05f, 1f)
        program = buildProgram()
        cacheUniforms()

        GLES30.glGenBuffers(2, quadVbo, 0)
        uploadFloats(quadVbo[0], VERTS)
        uploadFloats(quadVbo[1], TEXCO)

        imgTex = genTex(GLES30.GL_TEXTURE_2D)
        lutTex = genTex(GLES30.GL_TEXTURE_3D)
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        vpW = w; vpH = h; GLES30.glViewport(0, 0, w, h)
    }

    override fun onDrawFrame(gl: GL10?) {
        pendingBitmap?.let { bmp ->
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, imgTex)
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
            pendingBitmap = null
        }
        if (lutDirty) {
            pendingLut?.let { lut ->
                GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTex)
                val s = lut.size
                GLES30.glTexImage3D(GLES30.GL_TEXTURE_3D, 0, GLES30.GL_RGB8,
                    s, s, s, 0, GLES30.GL_RGB, GLES30.GL_UNSIGNED_BYTE, lut.data)
            }
            lutDirty = false
        }

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        GLES30.glUseProgram(program)

        val aPos = GLES30.glGetAttribLocation(program, "aPosition")
        val aTex = GLES30.glGetAttribLocation(program, "aTexCoord")
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo[0])
        GLES30.glVertexAttribPointer(aPos, 2, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glEnableVertexAttribArray(aPos)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo[1])
        GLES30.glVertexAttribPointer(aTex, 2, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glEnableVertexAttribArray(aTex)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, imgTex)
        GLES30.glUniform1i(uImg, 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTex)
        GLES30.glUniform1i(uLut, 1)
        GLES30.glUniform1i(uHasLut, if (hasLut) 1 else 0)

        val p = params
        GLES30.glUniform1f(uLutI, p.lutIntensity)
        GLES30.glUniform1f(uExp,  p.exposure)
        GLES30.glUniform1f(uTemp, p.temperature)
        GLES30.glUniform1f(uBri,  p.brightness)
        GLES30.glUniform1f(uSat,  p.saturation)
        GLES30.glUniform1f(uCon,  p.contrast)
        GLES30.glUniform1f(uGrn,  p.grain)
        GLES30.glUniform1f(uChr,  p.chromatic)
        GLES30.glUniform2f(uRes,  vpW.toFloat(), vpH.toFloat())
        GLES30.glUniform1f(uTime, (frame % 3000) * 0.013f)
        frame++

        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
    }

    /** Call from GL thread; returns a flipped ARGB_8888 bitmap of current viewport. */
    fun readPixels(): Bitmap? {
        if (vpW == 0 || vpH == 0) return null
        val buf = ByteBuffer.allocateDirect(vpW * vpH * 4).order(ByteOrder.nativeOrder())
        GLES30.glReadPixels(0, 0, vpW, vpH, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
        buf.rewind()
        val raw = Bitmap.createBitmap(vpW, vpH, Bitmap.Config.ARGB_8888)
        raw.copyPixelsFromBuffer(buf)
        val m = Matrix().apply { postScale(1f, -1f, vpW * 0.5f, vpH * 0.5f) }
        val flipped = Bitmap.createBitmap(raw, 0, 0, vpW, vpH, m, true)
        raw.recycle()
        return flipped
    }

    // ── helpers ──────────────────────────────────────────────────

    private fun buildProgram(): Int {
        fun src(id: Int) = ctx.resources.openRawResource(id).bufferedReader().readText()
        fun shader(type: Int, code: String): Int {
            val s = GLES30.glCreateShader(type)
            GLES30.glShaderSource(s, code); GLES30.glCompileShader(s); return s
        }
        val vs = shader(GLES30.GL_VERTEX_SHADER,   src(R.raw.vertex_shader))
        val fs = shader(GLES30.GL_FRAGMENT_SHADER, src(R.raw.fragment_shader))
        return GLES30.glCreateProgram().also { p ->
            GLES30.glAttachShader(p, vs); GLES30.glAttachShader(p, fs)
            GLES30.glLinkProgram(p)
        }
    }

    private fun cacheUniforms() {
        fun u(n: String) = GLES30.glGetUniformLocation(program, n)
        uImg = u("uImageTex"); uLut = u("uLutTex"); uHasLut = u("uHasLut")
        uLutI= u("uLutIntensity"); uExp= u("uExposure");   uTemp= u("uTemperature")
        uBri = u("uBrightness");   uSat= u("uSaturation"); uCon = u("uContrast")
        uGrn = u("uGrain");        uChr= u("uChromatic");  uRes = u("uResolution")
        uTime= u("uTime")
    }

    private fun genTex(target: Int): Int {
        val t = IntArray(1); GLES30.glGenTextures(1, t, 0)
        GLES30.glBindTexture(target, t[0])
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        if (target == GLES30.GL_TEXTURE_3D)
            GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_CLAMP_TO_EDGE)
        return t[0]
    }

    private fun uploadFloats(vbo: Int, data: FloatArray) {
        val buf = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buf.put(data).rewind()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, buf, GLES30.GL_STATIC_DRAW)
    }
}
