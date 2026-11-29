package com.eruditus.android.salon

import com.eruditus.android.donnees.api.EtapeSalon
import com.eruditus.android.donnees.api.HoraireSalon
import com.eruditus.android.donnees.api.NomEtape
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * L'étape à une heure donnée (D141, spec/serveur.md § 5.7) : annonce 3 s, puis par question k la
 * question (D), la marge (2 s) et la correction (10 s) ; `fin` après la dernière correction. L'app
 * la calcule à partir de l'horaire, comme le serveur, pour reprendre en pleine question ou en
 * pleine correction avec le temps qui reste.
 */
class EtapeSalonTest {

    private val d = SalonsFactices.DEMARRE_LE
    private val horaire = HoraireSalon(d, annonceMs = 3_000, questionMs = 20_000, margeMs = 2_000, correctionMs = 10_000)

    private fun etape(depuisDemarrage: Long, n: Int = 2, h: HoraireSalon = horaire) = ReglesSalon.etape(h, n, d + depuisDemarrage)

    @Test
    fun `sans heure de demarrage, le salon attend`() {
        assertEquals(EtapeSalon(NomEtape.Attente, null, null, null), ReglesSalon.etape(horaire.copy(demarreLe = null), 2, d))
    }

    @Test
    fun `annonce pendant 3 s, meme si l'ecart mesure place l'heure un peu avant le demarrage`() {
        assertEquals(EtapeSalon(NomEtape.Annonce, null, d, d + 3_000), etape(0))
        assertEquals(EtapeSalon(NomEtape.Annonce, null, d, d + 3_000), etape(2_999))
        assertEquals(NomEtape.Annonce, etape(-120).nom)
    }

    @Test
    fun `question 1 de 3 s a 23 s, le temps restant est la fin moins l'heure`() {
        val e = etape(3_000)
        assertEquals(EtapeSalon(NomEtape.Question, 1, d + 3_000, d + 23_000), e)
        // Retour en pleine question, 7 s après son début : il reste 13 s.
        val retour = etape(10_000)
        assertEquals(NomEtape.Question, retour.nom)
        assertEquals(13_000L, retour.fin!! - (d + 10_000))
        assertEquals(NomEtape.Question, etape(22_999).nom)
    }

    @Test
    fun `marge de 2 s puis correction de 10 s`() {
        assertEquals(EtapeSalon(NomEtape.Marge, 1, d + 23_000, d + 25_000), etape(23_000))
        assertEquals(EtapeSalon(NomEtape.Marge, 1, d + 23_000, d + 25_000), etape(24_999))
        assertEquals(EtapeSalon(NomEtape.Correction, 1, d + 25_000, d + 35_000), etape(25_000))
        // Retour en pleine correction, 4 s après son début : il reste 6 s.
        val retour = etape(29_000)
        assertEquals(NomEtape.Correction, retour.nom)
        assertEquals(6_000L, retour.fin!! - (d + 29_000))
    }

    @Test
    fun `question 2 commence a la fin de la correction 1`() {
        assertEquals(EtapeSalon(NomEtape.Question, 2, d + 35_000, d + 55_000), etape(35_000))
        assertEquals(NomEtape.Correction, etape(34_999).nom)
        assertEquals(EtapeSalon(NomEtape.Correction, 2, d + 57_000, d + 67_000), etape(60_000))
    }

    @Test
    fun `apres la derniere correction, la fin`() {
        assertEquals(EtapeSalon(NomEtape.Fin, null, d + 67_000, null), etape(67_000))
        assertEquals(NomEtape.Fin, etape(10_000_000).nom)
    }

    @Test
    fun `une seule question, comme dans le premier sujet`() {
        assertEquals(NomEtape.Correction, ReglesSalon.etape(horaire, 1, d + 34_999).nom)
        assertEquals(EtapeSalon(NomEtape.Fin, null, d + 35_000, null), ReglesSalon.etape(horaire, 1, d + 35_000))
    }

    @Test
    fun `les durees sont celles de l'horaire du serveur, pas des constantes`() {
        val h = HoraireSalon(d, annonceMs = 1_000, questionMs = 10_000, margeMs = 500, correctionMs = 4_000)
        assertEquals(EtapeSalon(NomEtape.Question, 1, d + 1_000, d + 11_000), ReglesSalon.etape(h, 3, d + 1_000))
        assertEquals(EtapeSalon(NomEtape.Question, 2, d + 15_500, d + 25_500), ReglesSalon.etape(h, 3, d + 15_500))
    }
}
