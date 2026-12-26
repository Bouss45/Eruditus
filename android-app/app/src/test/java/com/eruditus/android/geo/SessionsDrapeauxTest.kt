package com.eruditus.android.geo

import com.eruditus.android.ui.designsystem.components.ArriveeBonne
import com.eruditus.android.ui.designsystem.components.EtatChoix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.random.Random

/**
 * L'état des écrans du mode Géographie et leur enchaînement (spec/ecrans.md § 19) : compteurs de
 * l'écran Géographie relus dans le fichier, réponse vérifiée sur le téléphone et écrite aussitôt,
 * un seul appui par drapeau, « Drapeau suivant » puis « Voir le bilan », Fin de session.
 */
class SessionsDrapeauxTest {

    @get:Rule
    val dossier = TemporaryFolder()

    private val pays = continent("afrique", "F", 12) + continent("ameriques", "M", 11) + continent("asie", "S", 13) +
        continent("europe", "E", 14) + continent("oceanie", "O", 10)
    private val fichier by lazy { FichierGeoDrapeaux(File(dossier.root, FichierGeoDrapeaux.NOM), pays.map { it.code }.toSet()) }
    private var maintenant = 1_000L
    private val geo by lazy { SessionsDrapeaux(pays, fichier, { maintenant }, Random(7)) }

    private fun continent(region: String, prefixe: String, n: Int) =
        List(n) { Pays("$prefixe$it", "Nom $prefixe$it", "Capitale", null, region, null) }

    private fun maitrise() = Progres(serie = 3, vues = 3, vuLe = 10)

    private fun mauvaise(e: EtatSessionDrapeaux) = (e.bonneReponse + 1) % 4

    // Écran Géographie (§ 19.1) ----------------------------------------------------------------

    @Test
    fun `au depart, rien de maitrise, les 5 continents dans l'ordre`() {
        val etat = geo.geographie()
        assertEquals(0, etat.maitrises)
        assertEquals(60, etat.total)
        assertEquals(
            listOf(
                CompteContinent("afrique", 0, 12),
                CompteContinent("ameriques", 0, 11),
                CompteContinent("asie", 0, 13),
                CompteContinent("europe", 0, 14),
                CompteContinent("oceanie", 0, 10),
            ),
            etat.continents,
        )
    }

    @Test
    fun `compteurs relus dans le fichier a chaque arrivee`() {
        fichier.ecrire(mapOf("E0" to maitrise(), "E1" to maitrise(), "O3" to maitrise(), "F0" to Progres(2, 2, 10)))
        val etat = geo.geographie()
        assertEquals(3, etat.maitrises)
        assertEquals(CompteContinent("europe", 2, 14), etat.continents[3])
        assertEquals(CompteContinent("oceanie", 1, 10), etat.continents[4])
        assertEquals(CompteContinent("afrique", 0, 12), etat.continents[0])
    }

    // Session (§ 19.2) -------------------------------------------------------------------------

    @Test
    fun `une session de 10 drapeaux du continent, 4 choix neutres, rien de repondu`() {
        val e = geo.commencer("europe")
        assertEquals(10, e.total)
        assertEquals(1, e.numero)
        assertFalse(e.corrigee)
        assertTrue(e.questions.all { it.pays.region == "europe" })
        assertEquals(List(4) { EtatChoix.Neutre }, e.etatsChoix)
    }

    @Test
    fun `bonne reponse, verifiee sur le telephone et ecrite aussitot`() {
        maintenant = 5_000L
        val depart = geo.commencer("europe")
        val e = geo.repondre(depart, depart.bonneReponse)
        assertTrue(e.corrigee)
        assertTrue(e.juste)
        assertEquals(1, e.bonnes)
        assertEquals(Progres(serie = 1, vues = 1, vuLe = 5_000L), fichier.lire()[e.question.pays.code])
        assertEquals(
            List(4) { if (it == e.bonneReponse) EtatChoix.Bonne(ArriveeBonne.Choisie) else EtatChoix.Verrouille },
            e.etatsChoix,
        )
    }

    @Test
    fun `mauvaise reponse, la bonne revelee, la serie a 0`() {
        val depart = geo.commencer("europe")
        val code = depart.question.pays.code
        fichier.ecrire(mapOf(code to Progres(2, 2, 10)))
        val e = geo.repondre(depart.copy(progression = mapOf(code to Progres(2, 2, 10))), mauvaise(depart))
        assertFalse(e.juste)
        assertEquals(0, e.bonnes)
        assertEquals(Progres(serie = 0, vues = 3, vuLe = 1_000L), fichier.lire()[code])
        assertEquals(EtatChoix.Mauvaise, e.etatsChoix[mauvaise(depart)])
        assertEquals(EtatChoix.Bonne(ArriveeBonne.ApresErreur), e.etatsChoix[e.bonneReponse])
        assertEquals(2, e.etatsChoix.count { it == EtatChoix.Verrouille })
    }

    @Test
    fun `un seul appui compte par drapeau`() {
        val depart = geo.commencer("asie")
        val e = geo.repondre(depart, mauvaise(depart))
        val ecrit = fichier.lire()
        maintenant = 9_000L
        assertSame(e, geo.repondre(e, e.bonneReponse))
        assertEquals(ecrit, fichier.lire())
    }

    @Test
    fun `drapeau suivant sans effet avant la reponse`() {
        val depart = geo.commencer("asie")
        assertEquals(SuiteSession.Question(depart), geo.continuer(depart))
    }

    @Test
    fun `drapeau suivant, puis voir le bilan apres le 10e`() {
        var e = geo.commencer("oceanie")
        for (n in 1..10) {
            assertEquals(n, e.numero)
            assertEquals(n == 10, e.derniere)
            e = geo.repondre(e, if (n <= 7) e.bonneReponse else mauvaise(e))
            val suite = geo.continuer(e)
            if (n < 10) {
                e = (suite as SuiteSession.Question).etat
                assertFalse(e.corrigee)
            } else {
                val fin = (suite as SuiteSession.Fin).fin
                assertEquals(FinSessionDrapeaux("oceanie", bonnes = 7, total = 10, nouveaux = emptyList(), maitrises = 0, totalContinent = 10), fin)
            }
        }
    }

    @Test
    fun `fin de session, les nouveaux maitrises dans l'ordre de la session et le compteur apres`() {
        // Océanie : 10 drapeaux, tous dans la session ; O1 et O2 à une bonne réponse de la maîtrise,
        // O3 maîtrisé, raté pendant la session.
        fichier.ecrire(mapOf("O1" to Progres(2, 2, 10), "O2" to Progres(2, 2, 10), "O3" to maitrise()))
        var e = geo.commencer("oceanie")
        while (true) {
            e = geo.repondre(e, if (e.question.pays.code == "O3") mauvaise(e) else e.bonneReponse)
            when (val suite = geo.continuer(e)) {
                is SuiteSession.Question -> e = suite.etat
                is SuiteSession.Fin -> {
                    val ordre = e.questions.map { it.pays.code }.filter { it == "O1" || it == "O2" }
                    assertEquals(ordre, suite.fin.nouveaux.map { it.code })
                    assertEquals(9, suite.fin.bonnes)
                    assertEquals(2, suite.fin.maitrises)
                    assertEquals(10, suite.fin.totalContinent)
                    return
                }
            }
        }
    }

    @Test
    fun `session quittee, ses reponses restent, le compteur les voit au retour`() {
        fichier.ecrire(mapOf("O1" to Progres(2, 2, 10)))
        var e = geo.commencer("oceanie")
        while (e.question.pays.code != "O1") {
            e = (geo.continuer(geo.repondre(e, mauvaise(e))) as SuiteSession.Question).etat
        }
        geo.repondre(e, e.bonneReponse)
        assertEquals(CompteContinent("oceanie", 1, 10), geo.geographie().continents[4])
    }
}
