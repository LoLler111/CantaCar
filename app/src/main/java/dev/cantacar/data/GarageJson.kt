package dev.cantacar.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.DateTimeException
import java.time.LocalDate

/**
 * Lettura e scrittura dei dati con `org.json` del framework (nessuna dipendenza). Lo stesso formato
 * serve per backup e sincronizzazione ([Copia]).
 *
 * La lettura è tollerante: campi sconosciuti ignorati, campi facoltativi mancanti con il default, un
 * elemento non valido si scarta senza bloccare gli altri. Tutto ciò che si perde è contato in
 * [Letto.perdite]. **Ogni cambio di formato: file nuovo in `src/test/resources/compat/` e test in
 * `CompatibilitaTest`, senza togliere i vecchi.**
 */
object GarageJson {

    const val VERSION = 1

    class Letto(
        val garage: Garage,
        /** Elementi o valori scartati perché illeggibili: se più di 0, tenere una copia dell'originale. */
        val perdite: Int,
        /** Versione dichiarata dal file, può essere più recente di [VERSION]. */
        val version: Int,
    )

    /** @param salvataIl solo nei file di copia e sincronizzazione. */
    fun encode(garage: Garage, salvataIl: Long? = null): String = JSONObject()
        .put("version", VERSION)
        .put("salvataIl", salvataIl)
        .put("auto", array(garage.auto, ::json))
        .put("letture", array(garage.letture, ::json))
        .put("componenti", array(garage.componenti, ::json))
        .put("voci", array(garage.voci, ::json))
        .put("interventi", array(garage.interventi, ::json))
        .apply {
            if (garage.eliminati.isNotEmpty()) {
                put("eliminati", array(garage.eliminati.entries) { JSONObject().put("id", it.key).put("il", it.value) })
            }
        }
        .toString()

    /** @throws JSONException se il testo non è un oggetto JSON. */
    fun decode(testo: String): Letto {
        val root = JSONObject(testo)
        val lettore = Lettore()
        val garage = lettore.garage(root)
        return Letto(garage, lettore.perdite, root.optInt("version", 1))
    }

    private fun <T> array(elementi: Iterable<T>, json: (T) -> JSONObject): JSONArray =
        JSONArray().apply { elementi.forEach { put(json(it)) } }

    // I campi vuoti o uguali al default non si scrivono: `put` di org.json ignora i valori null.

    private fun json(a: Auto) = base(a)
        .put("nome", a.nome)
        .put("carburante", a.carburante.codice)
        .put("marca", a.marca)
        .put("modello", a.modello)
        .put("targa", a.targa)
        .put("telaio", a.telaio)
        .put("immatricolazione", a.immatricolazione?.toString())
        .put("cilindrata", a.cilindrata)
        .put("potenzaKw", a.potenzaKw)
        .put("codiceMotore", a.codiceMotore)
        .put("cambio", a.cambio?.codice)
        .put("kmAnnui", a.kmAnnui)
        .put("archiviata", true.takeIf { a.archiviata })
        .put("eliminataIl", a.eliminataIl)

    private fun json(l: Lettura) = base(l)
        .put("autoId", l.autoId)
        .put("data", l.data.toString())
        .put("km", l.km)
        .put("origine", l.origine.codice)

    private fun json(c: Componente) = base(c)
        .put("autoId", c.autoId)
        .put("tipo", c.tipo.codice)
        .put("nome", c.nome)
        .put("dataInizio", c.dataInizio?.toString())
        .put("kmInizio", c.kmInizio)

    private fun json(v: Voce) = base(v)
        .put("autoId", v.autoId)
        .put("componenteId", v.componenteId)
        .put("tipoLavoro", v.tipoLavoro)
        .put("nome", v.nome)
        .put("ogniKm", v.ogniKm)
        .put("ogniMesi", v.ogniMesi)
        .put("scadenzaFissa", v.scadenzaFissa?.toString())
        .put("origine", v.origine.codice)
        .put("fonte", v.fonte?.codice)
        .put("attiva", false.takeIf { !v.attiva })
        .put("promemoriaSenzaIntervallo", true.takeIf { v.promemoriaSenzaIntervallo })
        .put("statoIniziale", v.statoIniziale.codice)

    private fun json(i: Intervento) = base(i)
        .put("autoId", i.autoId)
        .put("data", i.data?.toString())
        .put("km", i.km)
        .put("voci", i.voci.takeIf { it.isNotEmpty() }?.let { JSONArray(it) })
        .put("descrizione", i.descrizione)
        .put("costoCentesimi", i.costoCentesimi)
        .put("officina", i.officina)
        .put("nota", i.nota)
        .put("foto", i.foto)

    private fun base(e: Elemento) = JSONObject().put("id", e.id).put("updatedAt", e.updatedAt)

    /** Legge un documento contando in [perdite] ciò che non si capisce. */
    private class Lettore {
        var perdite = 0
            private set

        fun garage(root: JSONObject): Garage {
            val auto = lista(root, "auto", ::auto)
            val idAuto = auto.mapTo(HashSet()) { it.id }

            // Il componente principale si ricava sempre dall'auto: se manca o è rovinato si ricrea.
            val principali = auto.map(Garage::componentePrincipale)
            val idPrincipali = principali.mapTo(HashSet()) { it.id }
            val salvati = lista(root, "componenti", ::componente).diAuto(idAuto) { it.autoId }.associateBy { it.id }
            val componenti = principali.filter { it.id !in salvati } +
                salvati.values.map { c -> if (c.id in idPrincipali) principali.first { it.id == c.id } else c }
            val componentiPerId = componenti.associateBy { it.id }
            val eliminati = eliminati(root)

            return Garage(
                auto = auto,
                letture = lista(root, "letture", ::lettura).diAuto(idAuto) { it.autoId },
                componenti = componenti,
                // Una voce senza il suo componente non ha una partenza affidabile: non si riattacca ad altro.
                // Se l'impianto l'ha tolto l'utente, la voce resta (spenta) perché dà il nome allo storico.
                voci = lista(root, "voci", ::voce).tieni {
                    componentiPerId[it.componenteId]?.autoId == it.autoId || (it.componenteId in eliminati && it.autoId in idAuto)
                },
                interventi = lista(root, "interventi", ::intervento).diAuto(idAuto) { it.autoId },
                eliminati = eliminati,
            ).conFiltroLiquido()
        }

        /**
         * Le prime versioni avevano un solo lavoro per i due filtri del GPL: quello salvato è la fase gassosa,
         * qui si aggiunge la liquida. L'id è fisso, così due telefoni sincronizzati non ne creano due. Se il
         * filtro era già stato cambiato non si sa se anche questo: resta da verificare.
         */
        private fun Garage.conFiltroLiquido(): Garage {
            val impianti = componenti.filter { it.tipo == TipoComponente.GPL }.mapTo(HashSet()) { it.id }
            val conLiquido = voci.filter { it.tipoLavoro == "filtro_gpl_liquido" }.mapTo(HashSet()) { it.componenteId }
            val nuove = voci.filter { it.tipoLavoro == "filtri_gpl" && it.componenteId in impianti - conLiquido }.map { gassosa ->
                val cambiato = interventi.any { gassosa.id in it.voci }
                Voce(
                    id = "${gassosa.id}-liquido",
                    autoId = gassosa.autoId,
                    componenteId = gassosa.componenteId,
                    tipoLavoro = "filtro_gpl_liquido",
                    ogniKm = 30_000,
                    attiva = gassosa.attiva,
                    statoIniziale = if (cambiato) StatoIniziale.NON_LO_SO else gassosa.statoIniziale,
                    updatedAt = gassosa.updatedAt,
                )
            }
            return if (nuove.isEmpty()) this else copy(voci = voci + nuove)
        }

        private fun auto(o: JSONObject): Auto? {
            return Auto(
                id = o.testo("id") ?: return null,
                nome = o.testo("nome").orEmpty(),
                carburante = o.codice("carburante", Carburante.entries) ?: Carburante.ALTRO,
                marca = o.testo("marca"),
                modello = o.testo("modello"),
                targa = o.testo("targa"),
                telaio = o.testo("telaio"),
                immatricolazione = o.data("immatricolazione"),
                cilindrata = o.intero("cilindrata", min = 1),
                potenzaKw = o.intero("potenzaKw", min = 1),
                codiceMotore = o.testo("codiceMotore"),
                cambio = o.codice("cambio", Cambio.entries),
                kmAnnui = o.intero("kmAnnui"),
                archiviata = o.optBoolean("archiviata", false),
                eliminataIl = o.lungo("eliminataIl", min = 1),
                updatedAt = o.lungo("updatedAt") ?: 0L,
            )
        }

        private fun lettura(o: JSONObject): Lettura? {
            return Lettura(
                id = o.testo("id") ?: return null,
                autoId = o.testo("autoId") ?: return null,
                data = o.data("data") ?: return null,
                km = o.intero("km") ?: return null,
                origine = o.codice("origine", OrigineLettura.entries) ?: OrigineLettura.MANO,
                updatedAt = o.lungo("updatedAt") ?: 0L,
            )
        }

        private fun componente(o: JSONObject): Componente? {
            return Componente(
                id = o.testo("id") ?: return null,
                autoId = o.testo("autoId") ?: return null,
                tipo = o.codice("tipo", TipoComponente.entries) ?: TipoComponente.ALTRO,
                nome = o.testo("nome"),
                dataInizio = o.data("dataInizio"),
                kmInizio = o.intero("kmInizio"),
                updatedAt = o.lungo("updatedAt") ?: 0L,
            )
        }

        private fun voce(o: JSONObject): Voce? {
            return Voce(
                id = o.testo("id") ?: return null,
                autoId = o.testo("autoId") ?: return null,
                componenteId = o.testo("componenteId") ?: return null,
                tipoLavoro = o.testo("tipoLavoro") ?: return null,
                nome = o.testo("nome"),
                ogniKm = o.intero("ogniKm", min = 1),
                ogniMesi = o.intero("ogniMesi", min = 1),
                scadenzaFissa = o.data("scadenzaFissa"),
                // Nel dubbio il valore è dell'utente: così nessun piano futuro lo sostituisce.
                origine = o.codice("origine", OrigineIntervallo.entries) ?: OrigineIntervallo.UTENTE,
                fonte = o.codice("fonte", Fonte.entries),
                attiva = o.optBoolean("attiva", true),
                promemoriaSenzaIntervallo = o.optBoolean("promemoriaSenzaIntervallo", false),
                // Nel dubbio "non lo so": porta a "da verificare", non a una data inventata.
                statoIniziale = o.codice("statoIniziale", StatoIniziale.entries) ?: StatoIniziale.NON_LO_SO,
                updatedAt = o.lungo("updatedAt") ?: 0L,
            )
        }

        private fun intervento(o: JSONObject): Intervento? {
            return Intervento(
                id = o.testo("id") ?: return null,
                autoId = o.testo("autoId") ?: return null,
                data = o.data("data"),
                km = o.intero("km"),
                voci = o.testi("voci"),
                descrizione = o.testo("descrizione"),
                costoCentesimi = o.lungo("costoCentesimi"),
                officina = o.testo("officina"),
                nota = o.testo("nota"),
                foto = o.testo("foto"),
                updatedAt = o.lungo("updatedAt") ?: 0L,
            )
        }

        private fun eliminati(root: JSONObject): Map<String, Long> {
            val eliminati = LinkedHashMap<String, Long>()
            for (o in root.oggetti("eliminati")) {
                val id = o?.testo("id")
                val il = o?.lungo("il", min = 1)
                if (id == null || il == null) perdite++ else eliminati[id] = maxOf(il, eliminati[id] ?: 0L)
            }
            return eliminati
        }

        /** Elementi validi, senza doppioni di id. */
        private fun <T : Elemento> lista(root: JSONObject, chiave: String, leggi: (JSONObject) -> T?): List<T> {
            val visti = HashSet<String>()
            return root.oggetti(chiave).mapNotNull { o ->
                o?.let(leggi)?.takeIf { visti.add(it.id) }.also { if (it == null) perdite++ }
            }
        }

        private fun <T> List<T>.diAuto(idAuto: Set<String>, autoId: (T) -> String): List<T> =
            tieni { autoId(it) in idAuto }

        private fun <T> List<T>.tieni(valido: (T) -> Boolean): List<T> =
            filter(valido).also { perdite += size - it.size }

        private fun JSONObject.oggetti(chiave: String): List<JSONObject?> {
            if (isNull(chiave)) return emptyList()
            val array = optJSONArray(chiave) ?: return emptyList<JSONObject?>().also { perdite++ }
            return List(array.length()) { array.optJSONObject(it) }
        }

        private fun JSONObject.testo(chiave: String): String? {
            if (isNull(chiave)) return null
            val testo = opt(chiave) as? String
            if (testo == null) perdite++
            return testo?.takeIf { it.isNotBlank() }
        }

        private fun JSONObject.testi(chiave: String): List<String> {
            if (isNull(chiave)) return emptyList()
            val array = optJSONArray(chiave) ?: return emptyList<String>().also { perdite++ }
            return List(array.length()) { array.opt(it) as? String }.mapNotNull { t -> t.also { if (it == null) perdite++ } }
        }

        private fun <T : Any> JSONObject.valore(chiave: String, leggi: (String) -> T?): T? {
            val testo = testo(chiave) ?: return null
            val valore = try {
                leggi(testo)
            } catch (e: DateTimeException) {
                null
            }
            if (valore == null) perdite++
            return valore
        }

        private fun JSONObject.data(chiave: String): LocalDate? = valore(chiave) { LocalDate.parse(it) }

        private fun <E : Codificato> JSONObject.codice(chiave: String, valori: List<E>): E? =
            valore(chiave) { codice -> valori.firstOrNull { it.codice == codice } }

        private fun JSONObject.lungo(chiave: String, min: Long = 0, max: Long = Long.MAX_VALUE): Long? {
            if (isNull(chiave)) return null
            val numero = (opt(chiave) as? Number)?.takeIf { it is Int || it is Long }?.toLong()?.takeIf { it in min..max }
            if (numero == null) perdite++
            return numero
        }

        private fun JSONObject.intero(chiave: String, min: Int = 0): Int? =
            lungo(chiave, min.toLong(), Int.MAX_VALUE.toLong())?.toInt()
    }
}
