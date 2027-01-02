package dev.cantacar.modulo

import dev.cantacar.data.Cambio
import dev.cantacar.data.Carburante
import dev.cantacar.modulo.DalLibretto.Avviso
import dev.cantacar.ocr.Dato
import dev.cantacar.ocr.DatiLibretto
import dev.cantacar.ocr.Letto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DalLibrettoTest {
    private fun dati(vararg campi: Pair<Dato, String>, dubbi: Set<Dato> = emptySet()) =
        DatiLibretto(campi.associate { (d, v) -> d to Letto(v, d !in dubbi) }, 10)

    private val foto = dati(
        Dato.TARGA to "ZZ999ZZ", Dato.MODELLO to "Panda", Dato.CARBURANTE to "benzina", Dato.TELAIO to "ZFA31200003123456",
        dubbi = setOf(Dato.TELAIO),
    )

    @Test
    fun `un modulo vuoto si riempie e i dubbi si segnalano finche non si correggono`() {
        val (m, dal) = ModuloAuto().compila(foto)
        assertEquals(ModuloAuto(nome = "Panda", modello = "Panda", targa = "ZZ999ZZ", telaio = "ZFA31200003123456", carburante = Carburante.BENZINA), m)
        assertNull(dal.avviso(Dato.TARGA, m))
        assertEquals(Avviso.Dubbio, dal.avviso(Dato.TELAIO, m))
        assertNull(dal.avviso(Dato.TELAIO, m.copy(telaio = "ZFA31200003123457")))
        assertNull(dal.avviso(Dato.MARCA, m))
    }

    @Test
    fun `quello che ha scritto l'utente resta, e si dice cosa c'e sul libretto`() {
        val (m, dal) = ModuloAuto(nome = "La rossa", targa = "ZZ998ZZ", carburante = Carburante.IBRIDA, modello = "PANDA").compila(foto)
        assertEquals("La rossa", m.nome)
        assertEquals("ZZ998ZZ", m.targa)
        assertEquals(Carburante.IBRIDA, m.carburante)
        assertEquals("ZFA31200003123456", m.telaio)
        assertEquals(Avviso.Diverso("ZZ999ZZ"), dal.avviso(Dato.TARGA, m))
        assertEquals(Avviso.Diverso("benzina"), dal.avviso(Dato.CARBURANTE, m))
        assertNull(dal.avviso(Dato.MODELLO, m))
        assertNull(dal.avviso(Dato.TARGA, m.copy(targa = "ZZ999ZZ")))
    }

    @Test
    fun `benzina sul libretto non risponde alla domanda sull'impianto, GPL si`() {
        assertNull(ModuloAuto().compila(foto).first.gas)
        assertEquals(Gas.GPL, ModuloAuto().compila(dati(Dato.GAS to "GPL")).first.gas)
        val (m, dal) = ModuloAuto(gas = Gas.NO).compila(dati(Dato.GAS to "GPL"))
        assertEquals(Gas.NO, m.gas)
        assertEquals(Avviso.Diverso("GPL"), dal.avviso(Dato.GAS, m))
    }

    @Test
    fun `il cambio letto e gia scelto ma da controllare, quello dell'utente resta`() {
        val pagina3 = dati(Dato.CAMBIO to "manuale", dubbi = setOf(Dato.CAMBIO))
        val (m, dal) = ModuloAuto().compila(pagina3)
        assertEquals(Cambio.MANUALE, m.cambio)
        assertEquals(Avviso.Dubbio, dal.avviso(Dato.CAMBIO, m))
        assertNull(dal.avviso(Dato.CAMBIO, m.copy(cambio = Cambio.AUTOMATICO)))
        val (m2, dal2) = ModuloAuto(cambio = Cambio.AUTOMATICO).compila(pagina3)
        assertEquals(Cambio.AUTOMATICO, m2.cambio)
        assertEquals(Avviso.Diverso("manuale"), dal2.avviso(Dato.CAMBIO, m2))
    }

    @Test
    fun `manca solo cio che resta vuoto`() {
        val (m, dal) = ModuloAuto(marca = "Fiat", cilindrata = "1242").compila(foto)
        assertEquals(listOf(Dato.IMMATRICOLAZIONE, Dato.POTENZA, Dato.MOTORE), dal.mancanti(m))
        assertEquals(listOf(Dato.IMMATRICOLAZIONE, Dato.MOTORE), dal.mancanti(m.copy(potenzaKw = "51")))
    }

    @Test
    fun `una seconda foto completa la prima e ne corregge i dubbi`() {
        val (m1, dal1) = ModuloAuto().compila(foto)
        val seconda = dati(Dato.TELAIO to "ZFA31200003123458", Dato.MARCA to "Fiat", Dato.MODELLO to "Pan", Dato.TARGA to "ZZ999ZZ", dubbi = setOf(Dato.MODELLO))
        val (m2, dal2) = m1.compila(seconda, dal1)
        assertEquals("ZFA31200003123458", m2.telaio)
        assertNull(dal2.avviso(Dato.TELAIO, m2))
        assertEquals("Fiat", m2.marca)
        // Un valore dubbio non ne sostituisce uno sicuro.
        assertEquals("Panda", m2.modello)
        assertEquals("Panda", m2.nome)
        assertEquals(Carburante.BENZINA, m2.carburante)
    }

    @Test
    fun `una seconda foto non tocca ciò che l'utente ha corretto`() {
        val (m1, dal1) = ModuloAuto().compila(foto)
        val corretto = m1.copy(telaio = "ZFA31200003123450", nome = "Pandino")
        val (m2, dal2) = corretto.compila(dati(Dato.TELAIO to "ZFA31200003123456", Dato.MODELLO to "Panda Cross"), dal1)
        assertEquals("ZFA31200003123450", m2.telaio)
        assertEquals(Avviso.Diverso("ZFA31200003123456"), dal2.avviso(Dato.TELAIO, m2))
        assertEquals("Panda Cross", m2.modello)
        assertEquals("Pandino", m2.nome)
    }

    @Test
    fun `si ritrova dopo la chiusura dell'app`() {
        val dal = ModuloAuto(targa = "ZZ998ZZ").compila(foto).second
        assertEquals(dal, DalLibretto.leggi(dal.salva()))
        assertEquals(DalLibretto(), DalLibretto.leggi(emptyList()))
    }
}
