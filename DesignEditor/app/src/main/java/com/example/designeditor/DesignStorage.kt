package com.example.designeditor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.math.max

class DesignStorage(private val dir: File) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        classDiscriminator = "type"
    }

    private fun file(id: String) = File(dir, "$id.json")

    /** Escreve num ficheiro temporário e só depois substitui, para nunca deixar JSON a meio. */
    suspend fun save(design: Design) = withContext(Dispatchers.IO) {
        val tmp = File(dir, "${design.id}.tmp")
        tmp.writeText(json.encodeToString(Design.serializer(), design))
        tmp.renameTo(file(design.id))
    }

    suspend fun load(id: String): Design? = withContext(Dispatchers.IO) {
        val f = file(id)
        if (!f.exists()) null
        else runCatching { json.decodeFromString(Design.serializer(), f.readText()) }.getOrNull()
    }
}

/** Decodifica a imagem já reduzida para não rebentar a memória com fotos grandes. */
fun decodeScaled(path: String, maxSide: Int = 2048): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0) return null
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
    return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
}