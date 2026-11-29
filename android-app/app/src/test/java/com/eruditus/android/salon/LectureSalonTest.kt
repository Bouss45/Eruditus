package com.eruditus.android.salon

import com.eruditus.android.donnees.api.ClientApi
import com.eruditus.android.donnees.api.CorrectionSalon
import com.eruditus.android.donnees.api.EtapeSalon
import com.eruditus.android.donnees.api.NomEtape
import com.eruditus.android.donnees.api.PlaceSalon
import com.eruditus.android.donnees.api.QuestionSalon
import com.eruditus.android.donnees.api.Resultat
import com.eruditus.android.donnees.api.Route
import com.eruditus.android.donnees.api.TransportFactice
import com.eruditus.android.partie.Verdict
import com.eruditus.android.ui.designsystem.components.EtatChoix
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ce que montre le salon en direct (spec/ecrans.md § 18.3) : le verdict et la lettre de la bonne
 * réponse, les états des quatre choix, le texte qui tient la place du verdict avant la correction,
 * les secondes avant la suite, le classement abrégé.
 */
class LectureSalonTest {

    private val d = SalonsFactices.DEMARRE_LE
    private val salon = runBlocking {
        val transport = TransportFactice()
        transport.repondre(Route.SalonEtat, 200, SalonsFactices.enveloppe(SalonsFactices.salon()))
        (ClientApi(transport) { "j" }.salon(SalonsFactices.ID) as Resultat.Ok).valeur
    }
    private val question = QuestionSalon(1, 1, "?", listOf("A", "B", "C", "D"), 3, d, d + 20_000, d)

    private fun correction(
        choix: Int?,
        bonne: Int = 2,
        correcte: Boolean = choix == bonne,
        enonce: String? = null,
        choixTextes: List<String>? = null,
    ) =
        CorrectionSalon(1, choix, correcte, if (correcte) 3 else 0, bonne, null, null, enonce, choixTextes)

    private fun etat(
        nom: NomEtape,
        numero: Int? = 1,
        reponse: ReponseSalon = ReponseSalon.Aucune,
        correction: CorrectionSalon? = null,
        finQuestion: Long? = 24_000,
        fin: Long? = null,
    ) = SalonEnCours(salon, EtapeSalon(nom, numero, null, null), fin, question, finQuestion, reponse, correction)

    @Test
    fun `bonne reponse choisie - verdict bonne, la bonne reponse s'allume choisie, pas de lettre`() {
        val l = LectureSalon.correction(correction(choix = 2))
        assertEquals(Verdict.Bonne, l.verdict)
        assertNull(l.lettreDetail)
        assertTrue(l.etats[2] is EtatChoix.Bonne)
        assertEquals(listOf(EtatChoix.Verrouille, EtatChoix.Verrouille, EtatChoix.Verrouille), listOf(l.etats[0], l.etats[1], l.etats[3]))
    }

    @Test
    fun `mauvaise reponse - verdict fausse, la lettre de la bonne, mon choix en rouge, la bonne revelee`() {
        val l = LectureSalon.correction(correction(choix = 0))
        assertEquals(Verdict.Fausse, l.verdict)
        assertEquals('C', l.lettreDetail)
        assertEquals(EtatChoix.Mauvaise, l.etats[0])
        assertTrue(l.etats[2] is EtatChoix.Bonne)
    }

    @Test
    fun `sans reponse - la lettre de la bonne, aucun choix en rouge`() {
        val l = LectureSalon.correction(correction(choix = null))
        assertEquals(Verdict.TempsEcoule, l.verdict)
        assertEquals('C', l.lettreDetail)
        assertTrue(l.etats.none { it == EtatChoix.Mauvaise })
        assertTrue(l.etats[2] is EtatChoix.Bonne)
    }

    @Test
    fun `joueur absent - aucune question recue, enonce et 4 choix lus dans la correction, etats a leur place`() {
        val c = correction(choix = 0, enonce = "Dans la correction ?", choixTextes = listOf("a", "b", "c", "d"))
        val t = LectureSalon.texte(c, question = null)!!
        assertEquals("Dans la correction ?", t.enonce)
        assertEquals(listOf("a", "b", "c", "d"), t.choix)
        val l = LectureSalon.correction(c)
        assertEquals(EtatChoix.Mauvaise, l.etats[0])
        assertTrue(l.etats[2] is EtatChoix.Bonne)
        assertEquals('C', l.lettreDetail)
        assertEquals("c", t.choix[c.bonneReponse])
    }

    @Test
    fun `joueur present - la correction redonne ceux de la question servie`() {
        val c = correction(choix = 2, enonce = question.enonce, choixTextes = question.choix)
        assertEquals(LectureSalon.TexteQuestion(question.enonce, question.choix), LectureSalon.texte(c, question))
    }

    @Test
    fun `la correction prime sur la question gardee`() {
        val c = correction(choix = 2, enonce = "Corrigée ?", choixTextes = listOf("w", "x", "y", "z"))
        assertEquals(LectureSalon.TexteQuestion("Corrigée ?", listOf("w", "x", "y", "z")), LectureSalon.texte(c, question))
    }

    @Test
    fun `ancien serveur - repli sur la question deja recue, sinon rien`() {
        val ancien = correction(choix = 2)
        assertEquals(LectureSalon.TexteQuestion(question.enonce, question.choix), LectureSalon.texte(ancien, question))
        assertNull(LectureSalon.texte(ancien, question = null))
    }

    @Test
    fun `sans correction - la question servie, sans correction ni question rien`() {
        assertEquals(LectureSalon.TexteQuestion(question.enonce, question.choix), LectureSalon.texte(null, question))
        assertNull(LectureSalon.texte(null, null))
    }

    @Test
    fun `texte d'attente - envoye pendant le chrono, correction pendant la marge`() {
        val ouverte = etat(NomEtape.Question)
        assertNull(LectureSalon.attente(ouverte, maintenant = 10_000))
        assertEquals(AttenteSalon.ReponseEnvoyee, LectureSalon.attente(ouverte.copy(reponse = ReponseSalon.Envoyee), 10_000))
        assertNull(LectureSalon.attente(ouverte.copy(reponse = ReponseSalon.Envoi(1)), 10_000))
        assertEquals(AttenteSalon.Correction, LectureSalon.attente(etat(NomEtape.Marge), 24_500))
        assertEquals(AttenteSalon.Correction, LectureSalon.attente(etat(NomEtape.Marge, reponse = ReponseSalon.Envoyee), 24_500))
    }

    @Test
    fun `temps ecoule - le chrono est a 0 sans que la marge ait commence`() {
        assertEquals(AttenteSalon.TempsEcoule, LectureSalon.attente(etat(NomEtape.Question), maintenant = 24_000))
        assertEquals(AttenteSalon.TempsEcoule, LectureSalon.attente(etat(NomEtape.Question, reponse = ReponseSalon.Perdue), 24_050))
    }

    @Test
    fun `la correction affichee remplace tout texte d'attente`() {
        assertNull(LectureSalon.attente(etat(NomEtape.Correction, correction = correction(2)), 27_000))
    }

    @Test
    fun `la question suivante n'est pas encore la - Correction, pas un chrono qui repart`() {
        val ancienne = etat(NomEtape.Question, numero = 2, correction = null, finQuestion = 24_000)
        assertEquals(AttenteSalon.Correction, LectureSalon.attente(ancienne, maintenant = 36_100))
    }

    @Test
    fun `pas de question, pas d'attente`() {
        assertNull(LectureSalon.attente(etat(NomEtape.Annonce).copy(question = null), 1_000))
    }

    @Test
    fun `secondes avant la suite - arrondies vers le haut, jamais 0`() {
        val e = etat(NomEtape.Correction, correction = correction(2), fin = 36_000)
        assertEquals(8, LectureSalon.secondesAvantLaSuite(e, 28_000))
        assertEquals(8, LectureSalon.secondesAvantLaSuite(e, 28_001))
        assertEquals(1, LectureSalon.secondesAvantLaSuite(e, 35_999))
        assertEquals(1, LectureSalon.secondesAvantLaSuite(e, 36_000))
        assertEquals(1, LectureSalon.secondesAvantLaSuite(etat(NomEtape.Question, numero = 2, correction = correction(2)), 36_100))
    }

    private fun place(rang: Int, pseudo: String, moi: Boolean = false) = PlaceSalon(rang, pseudo, 10 - rang, 0, moi, false)

    @Test
    fun `classement abrege - les 5 premiers, et ma ligne dessous si je suis plus bas`() {
        val tous = (1..8).map { place(it, "J$it", moi = it == 8) }
        val (top, moi) = LectureSalon.extraitDuClassement(tous)
        assertEquals((1..5).map { "J$it" }, top.map { it.pseudo })
        assertEquals("J8", moi!!.pseudo)
        val dedans = (1..8).map { place(it, "J$it", moi = it == 3) }
        assertNull(LectureSalon.extraitDuClassement(dedans).second)
        assertEquals(3, LectureSalon.extraitDuClassement(listOf(place(1, "A"), place(2, "B"), place(3, "C"))).first.size)
        assertNull(LectureSalon.extraitDuClassement(emptyList()).second)
    }
}
