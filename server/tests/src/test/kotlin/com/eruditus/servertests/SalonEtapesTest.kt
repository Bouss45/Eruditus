package com.eruditus.servertests

import java.time.Instant
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Étapes, chrono commun, vues, tirage, classement, départs, expiration et purge, sur le serveur
 * « salon court » (spec/serveur.md § 5.7, § 10 ; T82, T83, T87, T92, T98, T102 – T105, T111, T112).
 */
class SalonEtapesTest {
    private val serveur = Serveur.salonCourt

    private fun reponses(s: SalonDeDeux) = serveur.compter("eruditus_salon_reponses", "salon = '${s.id}'")

    private fun vues(c: Compte) = serveur.lister("eruditus_vues_salon", "joueur = '${c.id}'")

    // --- T82 – T83 : réponses hors de leur fenêtre ------------------------------------------------

    @Test
    fun `T82 repondre apres la fin de la marge, puis apres la fin du salon`() {
        val s = serveur.salonDeDeux()
        attendreJusqua(s.horaire.finMarge + 1)
        s.invite.repondreSalon(s.id, 1, s.bonne).doitEtreErreur(409, "reponse_fermee")
        attendreJusqua(s.horaire.fin + 1)
        assertEquals("fini", s.hote.etatSalon(s.id).salon().str("etat"))
        s.invite.repondreSalon(s.id, 1, s.bonne).doitEtreErreur(409, "reponse_fermee")
        assertEquals(0, reponses(s))
        val correction = s.invite.correctionSalon(s.id).obj.objet("correction")
        assertEquals(JsonNull, correction.champ("choix"))
        assertFalse(correction.bool("correcte"))
        assertEquals(0, correction.int("points"))
    }

    @Test
    fun `T83 repondre avant le debut, hors de 1 a n, non entier, apres la correction`() {
        val s = serveur.salonDeDeux(demarrer = false)
        s.invite.repondreSalon(s.id, 1, 0).doitEtreErreur(409, "numero_invalide")
        s.demarrer()
        // Annonce : la question 1 n'a pas commencé.
        s.invite.repondreSalon(s.id, 1, 0).doitEtreErreur(409, "numero_invalide")
        attendreJusqua(s.horaire.debut + 30)
        for (numero in listOf(0, 2, -1, 41)) s.invite.repondreSalon(s.id, numero, 0).doitEtreErreur(409, "numero_invalide")
        s.invite.repondreSalonBrut(s.id, buildJsonObject { put("numero", 1.5); put("choix", 0) }).doitEtreErreur(409, "numero_invalide")
        s.invite.repondreSalonBrut(s.id, buildJsonObject { put("numero", "1"); put("choix", 0) }).doitEtreErreur(400, "requete_invalide")
        s.invite.repondreSalonBrut(s.id, buildJsonObject { put("numero", 1); put("choix", JsonNull) }).doitEtreErreur(400, "requete_invalide")
        s.invite.repondreSalonBrut(s.id, buildJsonObject { put("numero", 1) }).doitEtreErreur(400, "requete_invalide")
        s.invite.repondreSalon(s.id, 1, 4).doitEtreErreur(400, "choix_invalide")
        attendreJusqua(s.horaire.finMarge + 30)
        s.invite.repondreSalon(s.id, 1, 0).doitEtreErreur(409, "reponse_fermee")
        assertEquals(0, reponses(s))
    }

    // --- T112 : énoncé et choix dans la correction, pour qui était absent ----------------------------

    @Test
    fun `T112 correction avec l'enonce et les choix de la question servie, absent compris, jamais avant la marge`() {
        val s = serveur.salonDeDeux()
        attendreJusqua(s.horaire.debut + 30)
        // L'invité est absent : il ne demande jamais la question.
        val servie = s.hote.questionSalon(s.id).obj.objet("question")
        val avant = listOf(s.hote.correctionSalon(s.id), s.invite.correctionSalon(s.id))
        attendreJusqua(s.horaire.finQuestion + 30)
        val pendantMarge = listOf(s.hote.correctionSalon(s.id), s.invite.correctionSalon(s.id))
        for (r in avant + pendantMarge) {
            r.doitEtreErreur(409, "etape_invalide")
            assertFalse("énoncé dans $r", r.corps.contains(servie.str("enonce")))
            assertFalse("choix dans $r", r.corps.contains("Choix "))
        }
        attendreJusqua(s.horaire.finMarge + 30)
        for (c in listOf(s.hote, s.invite)) {
            val correction = c.correctionSalon(s.id).obj.objet("correction")
            assertEquals(servie.str("enonce"), correction.str("enonce"))
            assertEquals(servie.tableau("choix"), correction.tableau("choixTextes"))
            assertEquals(4, correction.tableau("choixTextes").size)
        }
    }

    // --- T87 : question et correction hors de leur étape ------------------------------------------

    @Test
    fun `T87 question avant son debut, correction avant la fin de la marge, question pendant la correction`() {
        val s = serveur.salonDeDeux(demarrer = false)
        val refus = mutableListOf<Reponse>()
        refus += s.invite.questionSalon(s.id)
        refus += s.invite.correctionSalon(s.id)
        s.demarrer()
        refus += s.invite.questionSalon(s.id)
        attendreJusqua(s.horaire.debut + 30)
        refus += s.invite.correctionSalon(s.id)
        attendreJusqua(s.horaire.finQuestion + 30)
        // Marge : plus de question servie, pas encore de correction.
        refus += s.invite.questionSalon(s.id)
        refus += s.invite.correctionSalon(s.id)
        attendreJusqua(s.horaire.finMarge + 30)
        refus += s.invite.questionSalon(s.id)
        val enonce = serveur.fiche("eruditus_questions", s.questionId).str("enonce")
        for (r in refus) {
            r.doitEtreErreur(409, "etape_invalide")
            for (interdit in listOf(enonce, "Choix ", "Explication", "Source", "bonneReponse")) assertFalse("$interdit dans $r", r.corps.contains(interdit))
        }
        assertEquals(0, vues(s.invite).size)
        s.invite.correctionSalon(s.id, 2).doitEtreErreur(409, "numero_invalide")
        assertEquals(200, s.invite.correctionSalon(s.id).status)
    }

    // --- T92 : deux salons -------------------------------------------------------------------------

    @Test
    fun `T92 rejoindre B depuis A, A reste lisible`() {
        val a = serveur.salonDeDeux()
        val b = serveur.salonDeDeux(demarrer = false)
        attendreJusqua(a.horaire.debut + 30)
        // L'invité de A rejoint B, qui a déjà ses deux joueurs : refus, il reste dans A.
        a.invite.rejoindre(b.code).doitEtreErreur(409, "salon_complet")
        assertEquals(204, b.invite.quitterSalon(b.id).status)
        assertEquals(b.id, a.invite.rejoindre(b.code).salon().str("id"))
        assertEquals(b.id, a.invite.salonActuel().salon().str("id"))
        a.invite.questionSalon(a.id).doitEtreErreur(404, "salon_introuvable")
        a.invite.repondreSalon(a.id, 1, 0).doitEtreErreur(404, "salon_introuvable")
        val etat = a.invite.etatSalon(a.id).salon()
        assertTrue(etat.tableau("joueurs").map { it.jsonObject }.single { it.bool("moi") }.bool("parti"))
        attendreJusqua(a.horaire.finMarge + 30)
        assertEquals(200, a.invite.correctionSalon(a.id).status)
    }

    // --- T98 : vues en salon -----------------------------------------------------------------------

    @Test
    fun `T98 une vue par compte et question, mise a jour, gardee apres la purge`() {
        val s = serveur.salonDeDeux()
        val rien = serveur.salonDeDeux()
        val dehors = Compte.creer(serveur)
        attendreJusqua(s.horaire.debut + 30)
        assertEquals(200, s.hote.questionSalon(s.id).status)
        val premiere = vues(s.hote).single().str("vue_le")
        repeat(9) { Thread.sleep(20); assertEquals(200, s.hote.questionSalon(s.id).status) }
        dehors.questionSalon(s.id).doitEtreErreur(404, "salon_introuvable")
        val apres = vues(s.hote).single()
        assertEquals(s.questionId, apres.str("question"))
        assertTrue(Instant.parse(apres.str("vue_le").replace(' ', 'T')) > Instant.parse(premiere.replace(' ', 'T')))
        assertEquals(0, vues(s.invite).size)
        attendreJusqua(s.horaire.finMarge + 30)
        // La correction seule dévoile la question : une vue.
        assertEquals(200, s.invite.correctionSalon(s.id).status)
        assertEquals(s.questionId, vues(s.invite).single().str("question"))
        assertEquals(1, vues(s.hote).size)
        assertEquals(0, vues(dehors).size)
        assertEquals(0, vues(rien.hote).size + vues(rien.invite).size)
        // Départ, fin du salon puis purge : les vues restent (D150).
        assertEquals(204, s.hote.quitterSalon(s.id).status)
        attendreJusqua(s.horaire.fin + 2_100)
        serveur.purger()
        assertEquals(0, serveur.compter("eruditus_salons", "id = '${s.id}'"))
        assertEquals(1, vues(s.hote).size)
        assertEquals(1, vues(s.invite).size)
    }

    // --- T102 : tirage ------------------------------------------------------------------------------

    @Test
    fun `T102 tirage, ni inactive ni en observation, d'abord les questions jamais vues`() {
        val ids = serveur.lister("eruditus_questions", "", "ref").map { it.str("id") }
        val hote = Compte.creer(serveur)
        val invite = Compte.creer(serveur)
        serveur.regler("eruditus_questions", ids[0], "active" to false)
        serveur.regler("eruditus_questions", ids[1], "observation" to true)
        try {
            serveur.ecrireVue(hote, ids[2], "2026-01-01 10:00:00.000Z")
            serveur.ecrireVue(hote, ids[3], "2026-03-01 10:00:00.000Z")
            serveur.ecrireVue(invite, ids[4], "2026-02-01 10:00:00.000Z")
            // Seule ids[5] n'a été vue par aucun membre.
            repeat(3) {
                val s = serveur.salonDeDeux(hote, invite)
                assertEquals(ids[5], s.questionId)
            }
            // Toutes vues : la plus ancienne vue la plus récente d'un membre passe d'abord (ids[2],
            // vue par l'invité en 2025 mais par l'hôte en 2026-01, avant les autres).
            serveur.ecrireVue(invite, ids[2], "2025-06-01 10:00:00.000Z")
            serveur.ecrireVue(hote, ids[5], "2026-11-01 10:00:00.000Z")
            val s = serveur.salonDeDeux(hote, invite)
            assertEquals(ids[2], s.questionId)
            // Points figés au tirage, selon le niveau de la difficulté (D147).
            val difficulte = serveur.fiche("eruditus_questions", ids[2]).int("difficulte")
            val attendus = mapOf(1 to 1, 2 to 1, 3 to 2, 4 to 3, 5 to 3)
            assertEquals(attendus.getValue(Elo.niveau(difficulte)), serveur.fiche("eruditus_salons", s.id).tableau("points").single().texte()!!.toInt())
            attendreJusqua(s.horaire.fin + 30)
        } finally {
            serveur.regler("eruditus_questions", ids[0], "active" to true)
            serveur.regler("eruditus_questions", ids[1], "observation" to false)
        }
    }

    // --- T103 : classement -------------------------------------------------------------------------

    private fun ligneReponse(salon: String, joueur: Compte, points: Int, correcte: Boolean, temps: Int) {
        val r = serveur.su.post("/api/collections/eruditus_salon_reponses/records", buildJsonObject {
            put("salon", salon); put("joueur", joueur.id); put("numero", 1); put("choix", 1)
            put("correcte", correcte); put("points", points); put("temps_ms", temps)
        })
        assertEquals("$r", 200, r.status)
    }

    private fun membre(salon: String, joueur: Compte) {
        val r = serveur.su.post("/api/collections/eruditus_salon_membres/records", buildJsonObject {
            put("salon", salon); put("joueur", joueur.id); put("etat", "membre")
        })
        assertEquals("$r", 200, r.status)
    }

    @Test
    fun `T103 classement, departage et pendant la question`() {
        // Comptes prêts d'avance : le classement final se lit bien avant la purge (2 s).
        val c = Compte.creer(serveur, Compte.pseudoUnique("zz"))
        val d = Compte.creer(serveur, Compte.pseudoUnique("AA"))
        val e = Compte.creer(serveur, Compte.pseudoUnique("mm"))
        val f = Compte.creer(serveur, Compte.pseudoUnique("bb"))
        val g = Compte.creer(serveur, Compte.pseudoUnique("aa"))
        val s = serveur.salonDeDeux()
        attendreJusqua(s.horaire.debut + 30)
        assertEquals(200, s.hote.repondreSalon(s.id, 1, s.bonne).status)
        assertEquals(200, s.invite.repondreSalon(s.id, 1, (s.bonne + 1) % 4).status)
        val pendant = s.hote.etatSalon(s.id).salon()
        assertEquals(0, pendant.tableau("classement").size)
        assertEquals(listOf(true, true), pendant.tableau("joueurs").map { it.jsonObject.bool("repondu") })
        attendreJusqua(s.horaire.finMarge + 30)
        val corrige = s.hote.etatSalon(s.id).salon()
        assertEquals(listOf(s.hote.pseudo, s.invite.pseudo), corrige.tableau("classement").map { it.jsonObject.str("pseudo") })
        assertEquals(listOf(JsonNull, JsonNull), corrige.tableau("joueurs").map { it.jsonObject.champ("repondu") })
        attendreJusqua(s.horaire.fin + 30)

        // Classement final réécrit par le superutilisateur : points, bonnes, temps, ex æquo, pseudo.
        serveur.lister("eruditus_salon_reponses", "salon = '${s.id}'").forEach {
            assertEquals(204, serveur.su.delete("/api/collections/eruditus_salon_reponses/records/${it.str("id")}").status)
        }
        listOf(c, d, e, f, g).forEach { membre(s.id, it) }
        ligneReponse(s.id, s.hote, 3, true, 900) // 1
        ligneReponse(s.id, c, 2, true, 500) // 2
        ligneReponse(s.id, d, 2, true, 900) // 3 ex æquo
        ligneReponse(s.id, g, 2, true, 900) // 3 ex æquo
        ligneReponse(s.id, e, 2, false, 100) // 5 : moins de bonnes
        // f et l'invité : rien, 0 point, au rang 6, par pseudo.
        val classement = s.hote.etatSalon(s.id).salon().tableau("classement").map { it.jsonObject }
        val egaux = listOf(d, g).sortedBy { it.pseudo.lowercase() }.map { it.pseudo }
        val zero = listOf(f, s.invite).sortedBy { it.pseudo.lowercase() }.map { it.pseudo }
        assertEquals(listOf(s.hote.pseudo, c.pseudo) + egaux + listOf(e.pseudo) + zero, classement.map { it.str("pseudo") })
        assertEquals(listOf(1, 2, 3, 3, 5, 6, 6), classement.map { it.int("rang") })
        assertEquals(listOf(3, 2, 2, 2, 2, 0, 0), classement.map { it.int("points") })
        assertEquals(listOf(1, 1, 1, 1, 0, 0, 0), classement.map { it.int("bonnes") })
    }

    // --- T104 : départs ----------------------------------------------------------------------------

    @Test
    fun `T104 l'hote quitte en attente puis apres le demarrage, un membre part et revient`() {
        val attente = serveur.salonDeDeux(demarrer = false)
        assertEquals(204, attente.hote.quitterSalon(attente.id).status)
        assertEquals(204, attente.hote.quitterSalon(attente.id).status)
        assertEquals("ferme", attente.invite.etatSalon(attente.id).salon().str("etat"))
        assertEquals(JsonNull, attente.invite.salonActuel().obj.champ("salon"))
        attente.invite.demarrer(attente.id).doitEtreErreur(403, "pas_hote")
        Compte.creer(serveur).rejoindre(attente.code).doitEtreErreur(400, "code_invalide")

        val s = serveur.salonDeDeux()
        attendreJusqua(s.horaire.debut + 30)
        assertEquals(200, s.invite.repondreSalon(s.id, 1, s.bonne).status)
        assertEquals(204, s.hote.quitterSalon(s.id).status)
        val apres = s.invite.etatSalon(s.id).salon()
        assertEquals("demarre", apres.str("etat"))
        assertEquals(s.horaire.demarreLe, Horaire(apres).demarreLe)
        assertEquals(204, s.invite.quitterSalon(s.id).status)
        s.invite.rejoindre(s.code).doitEtreErreur(400, "code_invalide")
        s.invite.repondreSalon(s.id, 1, 0).doitEtreErreur(404, "salon_introuvable")
        s.invite.questionSalon(s.id).doitEtreErreur(404, "salon_introuvable")
        attendreJusqua(s.horaire.finMarge + 30)
        // Ses points restent au classement, avec ceux de l'hôte parti.
        val classement = s.invite.correctionSalon(s.id).obj.objet("salon").tableau("classement").map { it.jsonObject }
        val lui = classement.single { it.bool("moi") }
        assertEquals(1, lui.int("rang"))
        assertTrue(lui.int("points") > 0)
        assertTrue(lui.bool("parti"))
        assertTrue(classement.single { !it.bool("moi") }.bool("parti"))
    }

    // --- T105 : expiration et purge ----------------------------------------------------------------

    @Test
    fun `T105 expiration a l'heure du serveur, purge apres la conservation`() {
        val attente = serveur.salonDeDeux(demarrer = false)
        val ferme = serveur.salonDeDeux(demarrer = false)
        val joue = serveur.salonDeDeux()
        attendreJusqua(joue.horaire.debut + 30)
        assertEquals(200, joue.hote.questionSalon(joue.id).status)
        assertEquals(200, joue.hote.repondreSalon(joue.id, 1, joue.bonne).status)

        attendreJusqua(Instant.parse(serveur.fiche("eruditus_salons", attente.id).str("created").replace(' ', 'T')).toEpochMilli() + 3_030)
        val expire = attente.hote.etatSalon(attente.id).salon()
        assertEquals("expire", expire.str("etat"))
        assertEquals(JsonNull, expire.champ("code"))
        Compte.creer(serveur).rejoindre(attente.code).doitEtreErreur(400, "code_invalide")
        attente.invite.demarrer(attente.id).doitEtreErreur(403, "pas_hote")
        attente.hote.demarrer(attente.id).doitEtreErreur(409, "salon_demarre")
        assertEquals(JsonNull, attente.hote.salonActuel().obj.champ("salon"))

        // Moins de 24 h (ici 2 s) après la fin : rien de supprimé.
        attendreJusqua(joue.horaire.fin + 30)
        // Fermé maintenant : sa conservation part de la fermeture.
        assertEquals(204, ferme.hote.quitterSalon(ferme.id).status)
        val fermeLe = System.currentTimeMillis()
        serveur.purger()
        for (s in listOf(attente, ferme, joue)) assertEquals(1, serveur.compter("eruditus_salons", "id = '${s.id}'"))
        attendreJusqua(maxOf(joue.horaire.fin, fermeLe) + 2_100)
        serveur.purger()
        for (s in listOf(attente, ferme, joue)) {
            assertEquals(0, serveur.compter("eruditus_salons", "id = '${s.id}'"))
            assertEquals(0, serveur.compter("eruditus_salon_membres", "salon = '${s.id}'"))
            assertEquals(0, serveur.compter("eruditus_salon_reponses", "salon = '${s.id}'"))
        }
        assertEquals(1, vues(joue.hote).size)
        joue.invite.etatSalon(joue.id).doitEtreErreur(404, "salon_introuvable")
    }

    // --- T111 : contrat ----------------------------------------------------------------------------

    private fun verifierSalon(salon: JsonObject) {
        assertEquals(
            setOf("id", "etat", "code", "hote", "estHote", "joueursMax", "nombreQuestions", "horaire", "etape", "maintenant", "joueurs", "classement"),
            salon.keys,
        )
        assertEquals(setOf("demarreLe", "annonceMs", "questionMs", "margeMs", "correctionMs"), salon.objet("horaire").keys)
        assertEquals(setOf("nom", "numero", "debut", "fin"), salon.objet("etape").keys)
        assertEquals(2, salon.int("joueursMax"))
        assertEquals(1, salon.int("nombreQuestions"))
        assertTrue(Math.abs(salon.long("maintenant") - System.currentTimeMillis()) < 5_000)
        salon.tableau("joueurs").forEach { assertEquals(setOf("pseudo", "hote", "moi", "parti", "repondu"), it.jsonObject.keys) }
        salon.tableau("classement").forEach { assertEquals(setOf("rang", "pseudo", "points", "bonnes", "moi", "parti"), it.jsonObject.keys) }
    }

    @Test
    fun `T111 contrat des routes de salon, puis cles du solo inchangees`() {
        val hote = Compte.creer(serveur)
        val invite = Compte.creer(serveur)
        val creation = hote.creerSalon()
        assertEquals(setOf("salon"), creation.obj.keys)
        val salon = creation.salon()
        verifierSalon(salon)
        assertEquals("attente", salon.objet("etape").str("nom"))
        assertEquals(JsonNull, salon.objet("horaire").champ("demarreLe"))
        assertEquals(listOf(true), salon.tableau("joueurs").map { it.jsonObject.bool("hote") })
        val id = salon.str("id")
        verifierSalon(invite.rejoindre(salon.str("code")).salon())
        verifierSalon(invite.salonActuel().salon())
        val demarre = hote.demarrer(id).salon()
        verifierSalon(demarre)
        assertEquals("annonce", demarre.objet("etape").str("nom"))
        assertEquals(JsonNull, demarre.objet("etape").champ("numero"))
        val h = Horaire(demarre)
        assertEquals(h.debut, demarre.objet("etape").long("fin"))

        attendreJusqua(h.debut + 30)
        val q = hote.questionSalon(id)
        assertEquals(setOf("question"), q.obj.keys)
        val question = q.obj.objet("question")
        assertEquals(setOf("numero", "total", "enonce", "choix", "points", "debut", "fin", "maintenant"), question.keys)
        assertEquals(1, question.int("numero"))
        assertEquals(1, question.int("total"))
        assertEquals(4, question.tableau("choix").size)
        assertEquals(h.debut, question.long("debut"))
        assertEquals(h.finQuestion, question.long("fin"))
        val etat = hote.etatSalon(id).salon()
        assertEquals(buildJsonObject { put("nom", "question"); put("numero", 1); put("debut", h.debut); put("fin", h.finQuestion) }, etat.objet("etape"))
        assertEquals(listOf(false, false), etat.tableau("joueurs").map { it.jsonObject.bool("repondu") })
        val bonne = BanqueSalon.bonne(question.str("enonce"))
        val r = hote.repondreSalon(id, 1, bonne)
        assertEquals(buildJsonObject { }, r.obj)

        attendreJusqua(h.finQuestion + 30)
        assertEquals("marge", hote.etatSalon(id).salon().objet("etape").str("nom"))
        attendreJusqua(h.finMarge + 30)
        val c = hote.correctionSalon(id)
        assertEquals(setOf("correction", "salon"), c.obj.keys)
        val correction = c.obj.objet("correction")
        assertEquals(setOf("numero", "enonce", "choixTextes", "choix", "correcte", "points", "bonneReponse", "explication", "source"), correction.keys)
        assertEquals(question.str("enonce"), correction.str("enonce"))
        assertEquals(question.tableau("choix"), correction.tableau("choixTextes"))
        assertEquals(bonne, correction.int("choix"))
        assertTrue(correction.bool("correcte"))
        assertEquals(bonne, correction.int("bonneReponse"))
        assertEquals(question.int("points"), correction.int("points"))
        assertTrue(correction.str("explication").startsWith("Explication de salon"))
        verifierSalon(c.obj.objet("salon"))
        assertEquals("correction", c.obj.objet("salon").objet("etape").str("nom"))
        val classement = c.obj.objet("salon").tableau("classement").map { it.jsonObject }
        assertEquals(buildJsonObject {
            put("rang", 1); put("pseudo", hote.pseudo); put("points", question.int("points")); put("bonnes", 1); put("moi", true); put("parti", false)
        }, classement[0])
        val sans = invite.correctionSalon(id).obj.objet("correction")
        assertEquals(JsonNull, sans.champ("choix"))
        assertEquals(0, sans.int("points"))

        attendreJusqua(h.fin + 30)
        val fin = invite.etatSalon(id).salon()
        assertEquals("fini", fin.str("etat"))
        assertEquals("fin", fin.objet("etape").str("nom"))
        assertEquals(JsonNull, invite.salonActuel().obj.champ("salon"))
        val quitter = invite.quitterSalon(id)
        assertEquals(204, quitter.status)
        assertEquals("", quitter.corps)
        assertNotEquals(JsonPrimitive(""), fin.champ("hote"))

        // Les routes du solo gardent leurs clés (T81) pour un compte qui a joué en salon.
        val partie = hote.nouvellePartie()
        assertEquals(setOf("partie", "question"), partie.obj.keys)
        assertEquals(setOf("numero", "total", "enonce", "choix", "delaiMs", "restantMs", "enjeu"), partie.obj.objet("question").keys)
        assertEquals(setOf("joueur", "score", "rang", "classes", "elo"), hote.moi().obj.keys)
        val enonce = partie.obj.objet("question").str("enonce")
        val rep = hote.repondre(partie.obj.objet("partie").str("id"), 1, BanqueSalon.bonne(enonce))
        assertEquals(
            setOf("numero", "choix", "correcte", "bonneReponse", "horsDelai", "point", "raison", "score", "explication", "source", "elo"),
            rep.obj.objet("correction").keys,
        )
    }
}
