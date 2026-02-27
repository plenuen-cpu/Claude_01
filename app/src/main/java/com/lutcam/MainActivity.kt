package com.lutcam

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.slider.Slider
import com.lutcam.data.AdjustParams
import com.lutcam.data.LutItem
import com.lutcam.data.LutRepository
import com.lutcam.databinding.ActivityMainBinding
import com.lutcam.gl.LutRenderer
import com.lutcam.ui.BrandAdapter
import com.lutcam.ui.LutAdapter
import com.lutcam.util.LutLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding
    private lateinit var renderer: LutRenderer
    private var brandAdapter: BrandAdapter? = null
    private var lutAdapter: LutAdapter? = null

    private var currentLut: LutItem? = null
    private var hasImage = false
    private var isComparing = false
    private var params = AdjustParams()

    // ── Activity result launchers ─────────────────────────────────

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { loadImage(it) }
    }

    private val pickLutFile = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { importLutFile(it) }
    }

    private val requestPerms = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.any { it }) pickImage.launch("image/*")
        else toast(getString(R.string.permission_denied))
    }

    // ── Lifecycle ─────────────────────────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        setupGl()
        setupListeners()
        loadBrands()
    }

    override fun onResume()  { super.onResume();  b.glView.onResume() }
    override fun onPause()   { super.onPause();   b.glView.onPause() }

    // ── GL Setup ──────────────────────────────────────────────────

    private fun setupGl() {
        b.glView.setEGLContextClientVersion(3)
        renderer = LutRenderer(this)
        b.glView.setRenderer(renderer)
        b.glView.renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
    }

    // ── UI Setup ──────────────────────────────────────────────────

    private fun setupListeners() {
        b.rvBrands.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        b.rvLuts.layoutManager   = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)

        b.btnOpen.setOnClickListener       { openImage() }
        b.placeholder.setOnClickListener   { openImage() }
        b.btnSave.setOnClickListener       { saveImage() }
        b.btnCompare.setOnClickListener    { toggleCompare() }
        b.btnAdjust.setOnClickListener     { showAdjustSheet() }
        b.btnImportLut.setOnClickListener  { pickLutFile.launch("*/*") }
    }

    // ── Brands / LUTs ─────────────────────────────────────────────

    private fun loadBrands() {
        lifecycleScope.launch(Dispatchers.IO) {
            val brands = LutRepository.getBrands(this@MainActivity)
            withContext(Dispatchers.Main) {
                brandAdapter = BrandAdapter(brands) { brand -> loadLuts(brand) }
                b.rvBrands.adapter = brandAdapter
                if (brands.isNotEmpty()) loadLuts(brands.first())
            }
        }
    }

    private fun loadLuts(brand: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val luts = LutRepository.getLuts(this@MainActivity, brand)
            withContext(Dispatchers.Main) {
                if (lutAdapter == null) {
                    lutAdapter = LutAdapter(luts, onSelect = ::applyLut,
                        onLongPress = { item -> if (item.isCustom) confirmDelete(item) })
                    b.rvLuts.adapter = lutAdapter
                } else {
                    lutAdapter!!.update(luts)
                }
            }
        }
    }

    private fun applyLut(item: LutItem) {
        currentLut = item
        isComparing = false
        b.btnCompare.text = getString(R.string.btn_compare)
        lifecycleScope.launch(Dispatchers.IO) {
            val lut = LutLoader.load(this@MainActivity, item.path)
            withContext(Dispatchers.Main) {
                b.glView.queueEvent { renderer.setLut(lut); b.glView.requestRender() }
            }
        }
    }

    // ── Image open ────────────────────────────────────────────────

    private fun openImage() {
        val perms = if (Build.VERSION.SDK_INT >= 33)
            arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        val ok = perms.all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }
        if (ok) pickImage.launch("image/*") else requestPerms.launch(perms)
    }

    private fun loadImage(uri: Uri) {
        b.loading.visibility = View.VISIBLE
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val sampleSize = computeSampleSize(uri)
                val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val bmp = contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                } ?: return@launch

                withContext(Dispatchers.Main) {
                    hasImage = true
                    b.placeholder.visibility = View.GONE
                    b.btnSave.visibility    = View.VISIBLE
                    b.btnCompare.visibility = View.VISIBLE
                    b.btnAdjust.visibility  = View.VISIBLE
                    b.loading.visibility    = View.GONE
                    b.glView.queueEvent {
                        renderer.setImage(bmp)
                        b.glView.requestRender()
                    }
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) { b.loading.visibility = View.GONE }
            }
        }
    }

    private fun computeSampleSize(uri: Uri): Int {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        return maxOf(1, maxOf(o.outWidth, o.outHeight) / 4096)
    }

    // ── Save ──────────────────────────────────────────────────────

    private fun saveImage() {
        if (!hasImage) return
        b.loading.visibility = View.VISIBLE
        b.glView.queueEvent {
            val bmp = renderer.readPixels()
            runOnUiThread {
                b.loading.visibility = View.GONE
                if (bmp != null) persistBitmap(bmp)
                else toast(getString(R.string.save_failed))
            }
        }
    }

    private fun persistBitmap(bmp: Bitmap) {
        lifecycleScope.launch(Dispatchers.IO) {
            val name = "LutCam_${System.currentTimeMillis()}.jpg"
            val out: OutputStream? = if (Build.VERSION.SDK_INT >= 29) {
                val cv = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH,
                        Environment.DIRECTORY_PICTURES + "/LutCam")
                }
                contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)
                    ?.let { contentResolver.openOutputStream(it) }
            } else {
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                java.io.File(dir, name).outputStream()
            }
            out?.use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            withContext(Dispatchers.Main) { toast(getString(R.string.saved)) }
        }
    }

    // ── Compare ───────────────────────────────────────────────────

    private fun toggleCompare() {
        if (!hasImage || currentLut == null) return
        isComparing = !isComparing
        b.btnCompare.text = getString(
            if (isComparing) R.string.btn_preview else R.string.btn_compare)
        b.glView.queueEvent {
            if (isComparing) {
                renderer.setLut(null)
            } else {
                currentLut?.let { item ->
                    val lut = LutLoader.load(this@MainActivity, item.path)
                    renderer.setLut(lut)
                }
            }
            b.glView.requestRender()
        }
    }

    // ── Adjust sheet ──────────────────────────────────────────────

    private fun showAdjustSheet() {
        val sheet = BottomSheetDialog(this, R.style.BottomSheetStyle)
        val v = LayoutInflater.from(this).inflate(R.layout.sheet_adjust, null)
        sheet.setContentView(v)

        data class Def(
            val sliderId: Int,
            val labelId: Int,
            val valId: Int,
            val min: Float,
            val max: Float,
            val get: AdjustParams.() -> Float,
            val set: AdjustParams.(Float) -> AdjustParams,
        )

        val defs = listOf(
            Def(R.id.sliderLutInt,     R.id.tvLabelLutInt,     R.id.tvValLutInt,     0f,  1f,  { lutIntensity  }, { copy(lutIntensity  = it) }),
            Def(R.id.sliderExposure,   R.id.tvLabelExposure,   R.id.tvValExposure,   -2f, 2f,  { exposure      }, { copy(exposure      = it) }),
            Def(R.id.sliderTemp,       R.id.tvLabelTemp,       R.id.tvValTemp,       -1f, 1f,  { temperature   }, { copy(temperature   = it) }),
            Def(R.id.sliderBrightness, R.id.tvLabelBrightness, R.id.tvValBrightness, -1f, 1f,  { brightness    }, { copy(brightness    = it) }),
            Def(R.id.sliderSaturation, R.id.tvLabelSaturation, R.id.tvValSaturation, -1f, 1f,  { saturation    }, { copy(saturation    = it) }),
            Def(R.id.sliderContrast,   R.id.tvLabelContrast,   R.id.tvValContrast,   -1f, 1f,  { contrast      }, { copy(contrast      = it) }),
            Def(R.id.sliderGrain,      R.id.tvLabelGrain,      R.id.tvValGrain,      0f,  1f,  { grain         }, { copy(grain         = it) }),
            Def(R.id.sliderChromatic,  R.id.tvLabelChromatic,  R.id.tvValChromatic,  0f,  1f,  { chromatic     }, { copy(chromatic     = it) }),
        )

        defs.forEach { def ->
            val slider  = v.findViewById<Slider>(def.sliderId)
            val valTv   = v.findViewById<TextView>(def.valId)
            slider.valueFrom = def.min
            slider.valueTo   = def.max
            slider.value     = def.get(params).coerceIn(def.min, def.max)
            valTv.text       = fmtVal(slider.value)
            slider.addOnChangeListener { _, value, _ ->
                params = def.set(params, value)
                valTv.text = fmtVal(value)
                b.glView.queueEvent { renderer.applyParams(params); b.glView.requestRender() }
            }
        }

        v.findViewById<View>(R.id.btnReset).setOnClickListener {
            params = AdjustParams()
            defs.forEach { def ->
                val s = v.findViewById<Slider>(def.sliderId)
                s.value = def.get(params).coerceIn(def.min, def.max)
                v.findViewById<TextView>(def.valId).text = fmtVal(s.value)
            }
            b.glView.queueEvent { renderer.applyParams(params); b.glView.requestRender() }
        }

        sheet.show()
    }

    private fun fmtVal(v: Float) = if (v >= 0) "+%.2f".format(v) else "%.2f".format(v)

    // ── Import / Delete LUT ───────────────────────────────────────

    private fun importLutFile(uri: Uri) {
        val fname = contentResolver.query(uri,
            arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "lut.cube"

        if (!fname.endsWith(".cube", ignoreCase = true)) {
            toast(getString(R.string.lut_wrong_format)); return
        }
        lifecycleScope.launch(Dispatchers.IO) {
            val data = contentResolver.openInputStream(uri)?.readBytes() ?: return@launch
            val ok = LutRepository.importUserLut(this@MainActivity, fname.dropLast(5), data)
            withContext(Dispatchers.Main) {
                if (ok) { toast(getString(R.string.lut_imported)); loadBrands() }
            }
        }
    }

    private fun confirmDelete(item: LutItem) {
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_lut_title)
            .setMessage(getString(R.string.delete_lut_msg, item.name))
            .setPositiveButton(R.string.delete) { _, _ ->
                LutRepository.deleteUserLut(this, item.name)
                loadBrands()
            }
            .setNegativeButton(R.string.cancel, null).show()
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
