package com.eruditus.android.salon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Les réglages de l'app pendant un salon (spec/ecrans.md § 18.4) : décalage des demandes de la
 * question et de la correction, tiré entre 0 et 250 ms ; requête en échec : nouvel essai toutes les
 * 2 s, puis « Pas de connexion » après 30 s sans succès.
 */
class ReglesSalonTest {

    @Test
    fun `le decalage est tire entre 0 et 250 ms, et varie`() {
        val tirages = List(2_000) { ReglesSalon.decalage(Random(it)) }
        assertTrue(tirages.all { it in 0L..250L })
        assertTrue("des petits", tirages.any { it < 25 })
        assertTrue("des grands", tirages.any { it > 225 })
        assertTrue(tirages.toSet().size > 100)
    }

    @Test
    fun `constantes de la spec`() {
        assertEquals(2_000L, ReglesSalon.RELANCE_MS)
        assertEquals(30_000L, ReglesSalon.COUPURE_MS)
        assertEquals(250L, ReglesSalon.DECALAGE_MAX_MS)
    }

    @Test
    fun `echecs successifs - un nouvel essai toutes les 2 s, puis Pas de connexion apres 30 s`() {
        val suivi = SuiviConnexion()
        assertEquals(false, suivi.perdue)
        assertEquals(SuiteEchec.Relancer, suivi.echec(0))
        assertTrue(suivi.perdue)
        for (t in 2_000L..28_000L step 2_000) assertEquals("à $t ms", SuiteEchec.Relancer, suivi.echec(t))
        assertEquals(SuiteEchec.Abandonner, suivi.echec(30_000))
    }

    @Test
    fun `un succes remet le compte a zero`() {
        val suivi = SuiviConnexion()
        suivi.echec(0)
        suivi.echec(20_000)
        suivi.succes()
        assertEquals(false, suivi.perdue)
        assertEquals(SuiteEchec.Relancer, suivi.echec(40_000))
        assertEquals(SuiteEchec.Relancer, suivi.echec(69_999))
        assertEquals(SuiteEchec.Abandonner, suivi.echec(70_000))
    }
}
