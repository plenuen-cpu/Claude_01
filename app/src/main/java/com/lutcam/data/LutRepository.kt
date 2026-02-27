package com.lutcam.data

import android.content.Context
import java.io.File

object LutRepository {

    fun getBrands(ctx: Context): List<String> {
        val list = mutableListOf<String>()
        if (getUserLutsDir(ctx).listFiles()?.isNotEmpty() == true) list += "My LUTs"
        try { ctx.assets.list("luts")?.sorted()?.forEach { list += it } } catch (_: Exception) {}
        return list
    }

    fun getLuts(ctx: Context, brand: String): List<LutItem> =
        if (brand == "My LUTs") userLuts(ctx) else assetLuts(ctx, brand)

    private fun assetLuts(ctx: Context, brand: String): List<LutItem> {
        val result = mutableListOf<LutItem>()
        fun scan(assetPath: String, category: String) {
            val entries = try { ctx.assets.list(assetPath) ?: emptyArray() }
                          catch (_: Exception) { emptyArray() }
            for (e in entries.sorted()) {
                val full = "$assetPath/$e"
                val children = try { ctx.assets.list(full) ?: emptyArray() }
                               catch (_: Exception) { emptyArray() }
                if (children.isEmpty()) {
                    val ext = e.substringAfterLast('.', "").lowercase()
                    if (ext in listOf("png","jpg","jpeg","webp","bin","cube")) {
                        val raw = e.substringBeforeLast('.').replace('_',' ').replace('-',' ').trim()
                        val name = raw.split(' ').let { parts ->
                            if (parts.first().all(Char::isDigit) && parts.size > 1)
                                parts.drop(1).joinToString(" ") else raw
                        }
                        result += LutItem(name, brand, category, "asset:$full")
                    }
                } else {
                    scan(full, e)
                }
            }
        }
        scan("luts/$brand", brand)
        return result
    }

    private fun userLuts(ctx: Context): List<LutItem> =
        getUserLutsDir(ctx)
            .listFiles()?.filter { it.extension == "cube" }
            ?.map { LutItem(it.nameWithoutExtension.replace('_',' '), "My LUTs", "Custom", "file:${it.absolutePath}", true) }
            ?: emptyList()

    fun getUserLutsDir(ctx: Context): File =
        File(ctx.filesDir, "user_luts").also { it.mkdirs() }

    fun importUserLut(ctx: Context, name: String, data: ByteArray): Boolean = try {
        File(getUserLutsDir(ctx), "$name.cube").writeBytes(data); true
    } catch (_: Exception) { false }

    fun deleteUserLut(ctx: Context, name: String) =
        File(getUserLutsDir(ctx), "$name.cube").delete()
}
