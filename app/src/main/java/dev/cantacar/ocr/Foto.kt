package dev.cantacar.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import java.io.IOException
import java.io.InputStream

/**
 * Una foto da leggere. Lo scatto resta in memoria e quella della galleria si legge da dove sta: l'app
 * non scrive mai su disco l'immagine di un documento.
 */
sealed interface Foto {
    /** Appena scattata, in JPEG. [gradi]: di quanto girarla in senso orario. */
    class Scatto(val jpeg: ByteArray, val gradi: Int) : Foto
    class Galleria(val uri: Uri) : Foto
    /** Una fattura arrivata per posta elettronica. */
    class Pdf(val uri: Uri) : Foto
}

/** Più di così non serve al motore e una foto da 50 megapixel non starebbe in memoria. */
private const val LATO_MINIMO = 2600
private const val LATO_PICCOLO = 2400

/** Un A4 a 300 punti per pollice. */
private const val LATO_PDF = 3508

/** Le righe di una fattura stanno in poche pagine: il resto sono condizioni e allegati. */
private const val PAGINE = 4

/** Quante pagine da leggere: una per le foto, 0 se il file non si apre. */
internal fun Foto.pagine(context: Context): Int = if (this is Foto.Pdf) conPdf(context) { minOf(it.pageCount, PAGINE) } ?: 0 else 1

/** `null` se non è un PDF, se ha una password o se chi lo tiene non lo lascia leggere per intero. */
private fun <T> Foto.Pdf.conPdf(context: Context, usa: (PdfRenderer) -> T): T? = try {
    context.contentResolver.openFileDescriptor(uri, "r")?.use { file -> PdfRenderer(file).use(usa) }
} catch (_: IOException) {
    null
} catch (_: SecurityException) {
    null
} catch (_: IllegalArgumentException) {
    null
} catch (_: IllegalStateException) {
    null
}

private fun PdfRenderer.grigia(pagina: Int): Grigia = openPage(pagina).use { p ->
    val scala = LATO_PDF / maxOf(p.width, p.height).toFloat()
    val bitmap = Bitmap.createBitmap(maxOf(1, (p.width * scala).toInt()), maxOf(1, (p.height * scala).toInt()), Bitmap.Config.ARGB_8888)
    // Dove la pagina non scrive resta trasparente: senza bianco sarebbe tutto nero.
    bitmap.eraseColor(Color.WHITE)
    p.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
    bitmap.inGrigio().also { bitmap.recycle() }
}

/** Apre la foto in grigio, dritta secondo la fotocamera e grande abbastanza da leggere. `null` se non si può. */
internal fun Foto.apri(context: Context, pagina: Int = 0): Grigia? = if (this is Foto.Pdf) conPdf(context) { it.grigia(pagina) } else foto(context)

private fun Foto.foto(context: Context): Grigia? = try {
    fun flusso(): InputStream = when (this) {
        is Foto.Scatto -> jpeg.inputStream()
        is Foto.Galleria -> context.contentResolver.openInputStream(uri) ?: throw IOException()
        is Foto.Pdf -> throw IOException()
    }
    val gradi = when (this) {
        is Foto.Scatto -> gradi
        is Foto.Galleria -> flusso().use(::gradiExif)
        is Foto.Pdf -> 0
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
