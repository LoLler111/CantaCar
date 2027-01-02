package dev.cantacar.ocr

import android.content.Context
import android.graphics.Rect
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import java.io.IOException

/**
 * Tesseract, tutto sul telefono. È l'unico punto dell'app che lo conosce. Il testo letto non si salva e
 * non finisce nei log: torna solo come elenco di parole a chi lo ha chiesto.
 */
class Motore internal constructor(context: Context, progresso: (Int) -> Unit) : AutoCloseable {
    private val api = TessBaseAPI { progresso(it.percent) }

    init {
        val cartella = context.noBackupFilesDir
        copiaModello(context, File(cartella, "tessdata/$LINGUA.traineddata"))
        if (!api.init(cartella.path, LINGUA, TessBaseAPI.OEM_LSTM_ONLY)) {
            api.recycle()
            throw IOException("Modello OCR non valido")
        }
        api.setVariable("user_defined_dpi", "300")
    }

    fun parole(foto: Grigia): List<Parola> {
        api.pageSegMode = TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT
        api.setImage(foto.punti, foto.larghezza, foto.altezza, 1, foto.larghezza)
        // È l'unica lettura che dice a che punto è e che si può fermare; il suo testo non serve.
        api.getHOCRText(0)
        val risultati = api.resultIterator ?: return emptyList()
        val parola = TessBaseAPI.PageIteratorLevel.RIL_WORD
        return buildList {
            risultati.begin()
            do {
                val testo = risultati.getUTF8Text(parola)
                val r = risultati.getBoundingRect(parola)
                if (!testo.isNullOrBlank()) add(Parola(testo, Zona(r.left, r.top, r.right, r.bottom), risultati.confidence(parola).toInt()))
            } while (risultati.next(parola))
            risultati.delete()
        }
    }

    /** Le righe di numeri di un quadro strumenti, con punti e virgole: un decimale è il parziale, non i km. */
    fun righe(quadro: Grigia, vista: Vista): List<String> {
        val foto = quadro.larga(vista.larghezza)
        api.pageSegMode = if (vista.blocco) TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK else TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT
        api.setVariable(TessBaseAPI.VAR_CHAR_WHITELIST, "0123456789.,")
        api.setImage(foto.punti, foto.larghezza, foto.altezza, 1, foto.larghezza)
        return api.utF8Text.orEmpty().lines().filter { it.isNotBlank() }
    }

    /** Rilegge un pezzo dell'ultima foto cercando solo maiuscole e cifre: per targa, telaio e motore è più preciso. */
    fun sigla(foto: Grigia, zona: Zona): String {
        val m = (zona.basso - zona.alto) / 3
        api.pageSegMode = TessBaseAPI.PageSegMode.PSM_SINGLE_LINE
        api.setVariable(TessBaseAPI.VAR_CHAR_WHITELIST, "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789")
        api.setRectangle(
            Rect(maxOf(0, zona.sinistra - m), maxOf(0, zona.alto - m), minOf(foto.larghezza, zona.destra + m), minOf(foto.altezza, zona.basso + m)),
        )
        return api.utF8Text.orEmpty()
    }

    /** Da un altro thread: la lettura in corso finisce subito, senza risultati. */
    fun ferma() = api.stop()

    override fun close() = api.recycle()

    private fun copiaModello(context: Context, file: File) {
        context.assets.open("tessdata/$LINGUA.traineddata").use { dentro ->
            // La misura cambia con un modello nuovo, o se la copia si era interrotta.
            if (file.length() == dentro.available().toLong()) return
            file.parentFile?.mkdirs()
            file.outputStream().use { dentro.copyTo(it) }
        }
    }

    private companion object {
        const val LINGUA = "ita"
    }
}
