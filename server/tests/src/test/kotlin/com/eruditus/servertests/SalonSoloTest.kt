package com.eruditus.servertests

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Le salon et le solo (D150 – D152) sur le serveur « salon court » : une question vue en salon
 * ne compte pas pour l'Elo du solo (T97), les réponses en salon ne bougent jamais la difficulté
 * (T99), le solo ne change pas autrement (T100, T101). Les tests T47 – T81 tournent en plus avec un
 * salon joué à côté sur leurs serveurs ([salonACote]).
 */
class SalonSoloTest {
    private val serveur = Serveur.salonCourt
    private val racine = "/api/eruditus/v1"

    private val ids: List<String> by lazy { serveur.lister("eruditus_questions", "", "ref").map { it.str("id") } }

    /** [compte] voit [question] en salon : l'énoncé, la correction, ou les deux. */
    private fun voirEnSalon(compte: Compte, question: String, enonce: Boolean, correction: Boolean) {
        val s = serveur.seulementActives(setOf(question)) { serveur.salonDeDeux(hote = compte) }
        assertEquals(question, s.questionId)
        attendreJusqua(s.horaire.debut + 30)
        if (enonce) {
            assertEquals(200, compte.questionSalon(s.id).status)
            assertEquals(200, compte.repondreSalon(s.id, 1, s.bonne).status)
        }
        assertEquals(200, s.invite.questionSalon(s.id).status)
        assertEquals(200, s.invite.repondreSalon(s.id, 1, s.bonne).status)
        if (correction) {
            attendreJusqua(s.horaire.finMarge + 30)
            assertEquals(200, compte.correctionSalon(s.id).status)
        }
        assertEquals(1, serveur.compter("eruditus_vues_salon", "joueur = '${compte.id}' && question = '$question'"))
    }

    private fun lignes(partie: String) = serveur.lister("eruditus_reponses", "partie = '$partie'", "numero")

    @Test
    fun `T97 question vue en salon puis servie en solo, joueur provisoire et classe`() {
        var i = 0
        for (classe in listOf(false, true)) {
            for ((enonce, correction) in listOf(true to false, false to true, true to true)) {
                val x = ids[i++ % ids.size]
                val a = Compte.creer(serveur)
                if (classe) serveur.reglerJoueur(a, 1000, 30)
                voirEnSalon(a, x, enonce, correction)
                val compteurAvant = serveur.fiche("eruditus_questions", x).int("difficulte_reponses")
                // 30 réponses : une réponse comptée d'un joueur classé la ferait bouger (D107).
                serveur.regler("eruditus_questions", x, "difficulte_reponses" to 30)
                val difficulte = serveur.fiche("eruditus_questions", x).int("difficulte")
                val nAvant = serveur.fiche("eruditus_joueurs", a.id).int("elo_reponses")
                var comptees = 0
                var servie = false
                var partie = 1
                // 6 questions, jamais servies d'abord : x est servie dans la 1re ou la 2e partie.
                while (!servie) {
                    assertTrue("x jamais servie", partie <= 2)
                    val (id, tours) = a.jouerPartie { BanqueSalon.bonne(it) }
                    val detail = serveur.api.get("$racine/historique/$id", a.jeton).obj.tableau("questions").map { it.jsonObject }
                    for ((k, ligne) in lignes(id).withIndex()) {
                        val (question, reponse) = tours[k]
                        if (ligne.int("elo_avant") > 0) comptees++
                        if (ligne.str("question") == x) {
                            servie = true
                            assertEquals(0, ligne.int("elo_avant"))
                            assertEquals(
                                buildJsonObject { put("niveau", Elo.niveau(difficulte)); put("gain", JsonNull); put("perte", JsonNull) },
                                question.objet("enjeu"),
                            )
                            assertEquals(JsonNull, reponse.objet("correction").objet("elo").champ("variation"))
                            assertEquals(JsonNull, detail[k].champ("variation"))
                        } else if (partie == 1) {
                            assertTrue("Question jamais vue en salon non comptée : $ligne", ligne.int("elo_avant") > 0)
                        }
                    }
                    partie++
                }
                val q = serveur.fiche("eruditus_questions", x)
                assertEquals(difficulte, q.int("difficulte"))
                assertEquals(30, q.int("difficulte_reponses"))
                assertEquals(nAvant + comptees, serveur.fiche("eruditus_joueurs", a.id).int("elo_reponses"))
                serveur.regler("eruditus_questions", x, "difficulte_reponses" to compteurAvant)
            }
        }
    }

    @Test
    fun `T99 trente-cinq comptes classes repondent a la meme question en salon`() {
        val x = ids[3]
        serveur.regler("eruditus_questions", x, "difficulte_reponses" to 30)
        val avant = serveur.fiche("eruditus_questions", x)
        val reponsesAvant = serveur.compter("eruditus_reponses", "question = '$x'")
        val comptes = (1..36).map { Compte.creer(serveur).also { c -> serveur.reglerJoueur(c, 1500, 40) } }
        serveur.seulementActives(setOf(x)) {
            for ((hote, invite) in comptes.chunked(2)) {
                val s = serveur.salonDeDeux(hote, invite)
                assertEquals(x, s.questionId)
                attendreJusqua(s.horaire.debut + 30)
                assertEquals(200, hote.repondreSalon(s.id, 1, s.bonne).status)
                assertEquals(200, invite.repondreSalon(s.id, 1, (s.bonne + 1) % 4).status)
            }
        }
        val apres = serveur.fiche("eruditus_questions", x)
        assertEquals(avant.int("difficulte"), apres.int("difficulte"))
        assertEquals(30, apres.int("difficulte_reponses"))
        assertEquals(reponsesAvant, serveur.compter("eruditus_reponses", "question = '$x'"))
        for (c in comptes) {
            val j = serveur.fiche("eruditus_joueurs", c.id)
            assertEquals(1500, j.int("elo"))
            assertEquals(40, j.int("elo_reponses"))
        }
        serveur.regler("eruditus_questions", x, "difficulte_reponses" to 0)
    }

    @Test
    fun `T100 un salon entier ne change rien au solo`() {
        val a = Compte.creer(serveur)
        val b = Compte.creer(serveur)
        val (partie, _) = a.jouerPartie { BanqueSalon.bonne(it) }
        fun instantane() = listOf(
            a.moi().corps,
            serveur.api.get("$racine/classement", a.jeton).corps,
            serveur.api.get("$racine/classement/elo", a.jeton).corps,
            serveur.api.get("$racine/historique", a.jeton).corps,
            serveur.api.get("$racine/historique/$partie", a.jeton).corps,
            serveur.api.get("$racine/elo/courbe", a.jeton).corps,
        )
        val avant = instantane()
        val s = serveur.salonDeDeux(a, b)
        attendreJusqua(s.horaire.debut + 30)
        for (c in listOf(a, b)) assertEquals(200, c.questionSalon(s.id).status)
        assertEquals(200, a.repondreSalon(s.id, 1, s.bonne).status)
        assertEquals(200, b.repondreSalon(s.id, 1, (s.bonne + 1) % 4).status)
        attendreJusqua(s.horaire.finMarge + 30)
        for (c in listOf(a, b)) assertEquals(200, c.correctionSalon(s.id).status)
        attendreJusqua(s.horaire.fin + 30)
        assertEquals(avant, instantane())

        // Bilan d'une partie du solo : les points du salon n'entrent pas dans le score (D139).
        val score = a.score()
        val bilan = a.jouerPartie { BanqueSalon.bonne(it) }.second.last().second.objet("bilan")
        assertEquals(score + bilan.int("points"), bilan.int("score"))
        assertEquals(a.moi().obj.objet("elo").int("valeur"), bilan.objet("elo").int("valeur"))
    }

    @Test
    fun `T101 une question vue seulement en salon reste jamais servie pour le tirage du solo`() {
        val a = Compte.creer(serveur)
        a.jouerPartie { BanqueSalon.bonne(it) }
        val servies = serveur.lister("eruditus_reponses", "joueur = '${a.id}'").map { it.str("question") }.toSet()
        val y = ids.single { it !in servies }
        voirEnSalon(a, y, enonce = true, correction = true)
        // Vue en salon après les 5 autres : si elle comptait comme servie, elle passerait en dernier.
        val (partie, _) = a.jouerPartie { BanqueSalon.bonne(it) }
        val ligne = lignes(partie).single { it.str("question") == y }
        assertEquals(0, ligne.int("elo_avant"))
    }
}
