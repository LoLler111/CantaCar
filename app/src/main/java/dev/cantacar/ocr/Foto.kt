package dev.cantacar.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.net.Uri
import java.io.IOException
import java.io.InputStream

/**
 * Una foto da leggere. Lo scatto resta in memoria e quella della galleria si legge da dove sta: l'app
 * non scrive mai su disco un'immagine del libretto.
 */
sealed interface Foto {
    /** Appena scattata, in JPEG. [gradi]: di quanto girarla in senso orario. */
    class Scatto(val jpeg: ByteArray, val gradi: Int) : Foto
    class Galleria(val uri: Uri) : Foto
}

/** Più di così non serve al motore e una foto da 50 megapixel non starebbe in memoria. */
private const val LATO_MINIMO = 2600
private const val LATO_PICCOLO = 2400

/** Apre la foto in grigio, dritta secondo la fotocamera e grande abbastanza da leggere. `null` se non si può. */
internal fun Foto.apri(context: Context): Grigia? = try {
    fun flusso(): InputStream = when (this) {
        is Foto.Scatto -> jpeg.inputStream()
        is Foto.Galleria -> context.contentResolver.openInputStream(uri) ?: throw IOException()
    }
    val gradi = when (this) {
        is Foto.Scatto -> gradi
        is Foto.Galleria -> flusso().use(::gradiExif)
    }
    val misure = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    flusso().use { BitmapFactory.decodeStream(it, null, misure) }
    val lato = maxOf(misure.outWidth, misure.outHeight)
    val opzioni = BitmapFactory.Options().apply {
        inSampleSize = generateSequence(1) { it * 2 }.first { lato / (it * 2) < LATO_MINIMO }
    }
    flusso().use { BitmapFactory.decodeStream(it, null, opzioni) }?.let { bitmap ->
        val grigia = bitmap.inGrigio()
        bitmap.recycle()
        grigia.ruotata(gradi).let { if (maxOf(it.larghezza, it.altezza) < LATO_PICCOLO) it.raddoppiata() else it }
    }
} catch (_: IOException) {
    null
} catch (_: SecurityException) {
    // Il permesso su una foto scelta tempo fa può essere scaduto.
    null
} catch (_: OutOfMemoryError) {
    null
}

private fun gradiExif(flusso: InputStream): Int = try {
    when (ExifInterface(flusso).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90
        ExifInterface.ORIENTATION_ROTATE_180 -> 180
        ExifInterface.ORIENTATION_ROTATE_270 -> 270
        else -> 0
    }
} catch (_: IOException) {
    0
}

private fun Bitmap.inGrigio(): Grigia {
    val riga = IntArray(width)
    val punti = ByteArray(width * height)
    for (y in 0 until height) {
        getPixels(riga, 0, width, 0, y, width, 1)
        for (x in 0 until width) {
            val c = riga[x]
            punti[y * width + x] = (((c shr 16 and 0xFF) * 77 + (c shr 8 and 0xFF) * 150 + (c and 0xFF) * 29) shr 8).toByte()
        }
    }
    return Grigia(width, height, punti)
}
