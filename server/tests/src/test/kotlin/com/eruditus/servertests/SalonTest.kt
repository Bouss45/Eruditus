package com.eruditus.servertests

import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Salons sur le serveur principal, durées du VPS (annonce 3 s, question 20 s) : création, codes,
 * appartenance, démarrage, réponses, limiteur (spec/serveur.md § 5.7, T84 – T96, T106, T110).
 * Les étapes et la purge sont dans [SalonEtapesTest], sur le serveur « salon court ».
 */
class SalonTest {
    private val serveur = Serveur.principal

    private fun compter(collection: String, filtre: String) = serveur.compter(collection, filtre)

    private fun ecrits(salon: String) = listOf(
        compter("eruditus_salon_membres", "salon = '$salon'"),
        compter("eruditus_salon_reponses", "salon = '$salon'"),
        compter("eruditus_vues_salon", "joueur.id != ''"),
    )

    // --- Nominal -----------------------------------------------------------------------------------

    @Test
    fun `creer puis rejoindre, code sans casse ni espaces, salon actuel`() {
        val hote = Compte.creer(serveur)
        val invite = Compte.creer(serveur)
        assertEquals(JsonNull, hote.salonActuel().obj.champ("salon"))
        val salon = hote.creerSalon().salon()
        val code = salon.str("code")
        assertTrue("Code mal formé : $code", Regex("^[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{6}$").matches(code))
        assertEquals("attente", salon.str("etat"))
        assertTrue(salon.bool("estHote"))
        assertEquals(hote.pseudo, salon.str("hote"))

        val saisi = " " + code.substring(0, 3).lowercase() + " " + code.substring(3) + " "
        val rejoint = invite.rejoindre(saisi).salon()
        assertEquals(salon.str("id"), rejoint.str("id"))
        assertFalse(rejoint.bool("estHote"))
        assertEquals(listOf(hote.pseudo, invite.pseudo), rejoint.tableau("joueurs").map { it.jsonObject.str("pseudo") })
        // Déjà membre : le salon, sans rien changer.
        assertEquals(salon.str("id"), invite.rejoindre(code).salon().str("id"))
        assertEquals(2, compter("eruditus_salon_membres", "salon = '${salon.str("id")}'"))
        assertEquals(salon.str("id"), invite.salonActuel().salon().str("id"))
        assertEquals(salon.str("id"), hote.salonActuel().salon().str("id"))
    }

    // --- T84 – T85 : réponses ----------------------------------------------------------------------

    @Test
    fun `T84 deux reponses au meme numero, a la suite et en parallele`() {
        val s = serveur.salonDeDeux()
        attendreJusqua(s.horaire.debut + 30)
        assertEquals(200, s.hote.repondreSalon(s.id, 1, 0).status)
        s.hote.repondreSalon(s.id, 1, 1).doitEtreErreur(409, "deja_repondu")

        val pool = Executors.newFixedThreadPool(4)
        val reponses = (0 until 4).map { pool.submit(Callable { s.invite.repondreSalon(s.id, 1, it % 4) }) }.map { it.get() }
        pool.shutdown()
        assertEquals(1, reponses.count { it.status == 200 })
        reponses.filter { it.status != 200 }.forEach { it.doitEtreErreur(409, "deja_repondu") }
        assertEquals(2, compter("eruditus_salon_reponses", "salon = '${s.id}'"))
    }

    @Test
    fun `T85 repondre pour un autre joueur, champs ignores`() {
        val s = serveur.salonDeDeux()
        attendreJusqua(s.horaire.debut + 30)
        val r = s.invite.repondreSalonBrut(s.id, buildJsonObject {
            put("numero", 1); put("choix", 2)
            put("joueur", s.hote.id); put("pseudo", s.hote.pseudo); put("id", s.hote.id); put("membre", s.hote.id)
        })
        assertEquals("$r", 200, r.status)
        assertEquals(buildJsonObject { }, r.obj)
        val lignes = serveur.lister("eruditus_salon_reponses", "salon = '${s.id}'")
        assertEquals(listOf(s.invite.id), lignes.map { it.str("joueur") })
        assertEquals(200, s.hote.repondreSalon(s.id, 1, 0).status)
    }

    // --- T86 : salon introuvable, corps identique ------------------------------------------------

    @Test
    fun `T86 chaque route d'un salon introuvable repond le meme corps`() {
        val s = serveur.salonDeDeux()
        val dehors = Compte.creer(serveur)
        val exclu = Compte.creer(serveur)
        val supprime = serveur.salonDeDeux(demarrer = false)
        serveur.su.delete("/api/collections/eruditus_salons/records/${supprime.id}").also { assertEquals(204, it.status) }
        // Exclu par le superutilisateur : la route d'exclusion arrive au sujet 2 (D160).
        val salonExclu = serveur.salonDeDeux(demarrer = false)
        val membre = serveur.lister("eruditus_salon_membres", "salon = '${salonExclu.id}' && joueur = '${salonExclu.invite.id}'").single()
        serveur.regler("eruditus_salon_membres", membre.str("id"), "etat" to "exclu")

        val corpsReponse = buildJsonObject { put("numero", 1); put("choix", 0) }
        val corpsCorrection = buildJsonObject { put("numero", 1) }
        fun routes(compte: Compte, id: String): List<Reponse> = listOf(
            compte.etatSalon(id),
            compte.demarrer(id),
            compte.quitterSalon(id),
            compte.questionSalon(id),
            compte.repondreSalonBrut(id, corpsReponse),
            compte.api.post("$SALONS/$id/correction", corpsCorrection, jeton = compte.jeton),
        )

        val avant = ecrits(s.id)
        val corps = mutableSetOf<String>()
        val inconnus = listOf("abcdefghijklmno", "x", "%20", "a".repeat(500), supprime.id)
        for (id in inconnus) routes(dehors, id).forEach { it.doitEtreErreur(404, "salon_introuvable"); corps += it.corps }
        routes(dehors, s.id).forEach { it.doitEtreErreur(404, "salon_introuvable"); corps += it.corps }
        routes(salonExclu.invite, salonExclu.id).forEach { it.doitEtreErreur(404, "salon_introuvable"); corps += it.corps }
        dehors.api.get("$SALONS/", dehors.jeton).also { it.doitEtreErreur(404, "salon_introuvable"); corps += it.corps }
        // Parti : la question et la réponse, plus l'état ni les corrections.
        attendreJusqua(s.horaire.debut + 30)
        assertEquals(204, s.invite.quitterSalon(s.id).status)
        s.invite.questionSalon(s.id).also { it.doitEtreErreur(404, "salon_introuvable"); corps += it.corps }
        s.invite.repondreSalon(s.id, 1, 0).also { it.doitEtreErreur(404, "salon_introuvable"); corps += it.corps }
        assertEquals(200, s.invite.etatSalon(s.id).status)
        assertEquals("Corps différents : $corps", 1, corps.size)
        assertEquals(avant, ecrits(s.id))
        assertEquals(0, compter("eruditus_salon_membres", "joueur = '${dehors.id}' || joueur = '${exclu.id}'"))

        // Jetons : superutilisateur, `users`, aucun.
        for (jeton in listOf(serveur.jetonSu, serveur.jetonUsers(), null)) {
            for (r in listOf(
                serveur.api.get("$SALONS/${s.id}", jeton),
                serveur.api.get("$SALONS/actuel", jeton),
                serveur.api.post(SALONS, jeton = jeton),
                serveur.api.post("$SALONS/rejoindre", buildJsonObject { put("code", s.code) }, jeton = jeton),
                serveur.api.post("$SALONS/${s.id}/question", jeton = jeton),
            )) assertTrue("$r", r.status == 401 || r.status == 403)
        }
    }

    // --- T89 – T90 : codes -------------------------------------------------------------------------

    @Test
    fun `T89 deviner des codes, limite du compte puis limiteur par IP`() {
        val attente = serveur.salonDeDeux(demarrer = false)
        val compte = Compte.creer(serveur)
        val mauvais = listOf("23456", "2345678", "0AAAAA", "OAAAAA", "1AAAAA", "IAAAAA", "LAAAAA", "ÉAAAAA", "😀AAAA", "")
        val corps = mutableSetOf<String>()
        for (code in mauvais) compte.rejoindre(code).also { it.doitEtreErreur(400, "code_invalide"); corps += it.corps }
        // 11e refus dans l'heure : la limite passe avant toute recherche, même pour un bon code.
        compte.rejoindre(attente.code).doitEtreErreur(409, "code_essais_trop_nombreux")
        val alphabet = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"
        repeat(40) {
            val code = (1..6).map { alphabet.random() }.joinToString("")
            compte.rejoindre(code).doitEtreErreur(409, "code_essais_trop_nombreux")
        }
        assertEquals(0, compter("eruditus_salon_membres", "joueur = '${compte.id}'"))

        // Plusieurs comptes : chacun ses 10 refus. Limiteur : 20 essais par 10 min et par IP.
        val ip = Ips.nouvelle()
        repeat(2) {
            val autre = Compte.creer(serveur)
            repeat(10) { autre.rejoindre("ZZZZZ$it", ip).also { r -> r.doitEtreErreur(400, "code_invalide"); corps += r.corps } }
        }
        assertEquals(429, Compte.creer(serveur).rejoindre(attente.code, ip).status)
        assertEquals("Corps différents : $corps", 1, corps.size)
    }

    @Test
    fun `T90 code d'un salon demarre, ferme ou dont on est exclu`() {
        val compte = Compte.creer(serveur)
        val inconnu = compte.rejoindre("ZZZZZZ").corps
        val demarre = serveur.salonDeDeux()
        val ferme = serveur.salonDeDeux(demarrer = false)
        assertEquals(204, ferme.hote.quitterSalon(ferme.id).status)
        val exclu = serveur.salonDeDeux(demarrer = false)
        val membre = serveur.lister("eruditus_salon_membres", "salon = '${exclu.id}' && joueur = '${exclu.invite.id}'").single()
        serveur.regler("eruditus_salon_membres", membre.str("id"), "etat" to "exclu")
        for ((qui, code) in listOf(compte to demarre.code, compte to ferme.code, exclu.invite to exclu.code)) {
            val r = qui.rejoindre(code)
            r.doitEtreErreur(400, "code_invalide")
            assertEquals(inconnu, r.corps)
        }
        assertEquals("exclu", serveur.fiche("eruditus_salon_membres", membre.str("id")).str("etat"))
    }

    // --- T91 – T96 ---------------------------------------------------------------------------------

    @Test
    fun `T91 salons en rafale, un seul vivant par compte, limiteur`() {
        val ip = Ips.nouvelle()
        val compte = Compte.creer(serveur)
        val ids = (1..5).map { compte.creerSalon(ip).salon().str("id") }
        assertEquals(listOf("ferme", "ferme", "ferme", "ferme", "attente"), ids.map { serveur.fiche("eruditus_salons", it).str("etat") })
        assertEquals(ids.last(), compte.salonActuel().salon().str("id"))
        // Fermé : le code est vidé (D143).
        assertEquals("", serveur.fiche("eruditus_salons", ids.first()).str("code"))
        repeat(5) { assertEquals(200, Compte.creer(serveur).creerSalon(ip).status) }
        assertEquals(429, Compte.creer(serveur).creerSalon(ip).status)
    }

    @Test
    fun `T93 l'horloge et les reglages envoyes par l'app sont ignores`() {
        val hote = Compte.creer(serveur)
        val r = hote.api.post(SALONS, buildJsonObject {
            put("nombreQuestions", 40); put("dureeS", 5); put("duree_ms", 1); put("maintenant", 0); put("demarreLe", 0)
        }, jeton = hote.jeton)
        val salon = r.salon()
        assertEquals(1, salon.int("nombreQuestions"))
        assertEquals(20_000, salon.objet("horaire").int("questionMs"))
        val invite = Compte.creer(serveur)
        assertEquals(200, invite.rejoindre(salon.str("code")).status)
        val horaire = Horaire(hote.api.post("$SALONS/${salon.str("id")}/demarrer", buildJsonObject {
            put("demarreLe", 0); put("maintenant", 0)
        }, jeton = hote.jeton).salon())
        assertTrue(Math.abs(horaire.demarreLe - System.currentTimeMillis()) < 5_000)
        attendreJusqua(horaire.debut + 30)
        val envoi = System.currentTimeMillis()
        val reponse = invite.api.requete(
            "POST", "$SALONS/${salon.str("id")}/reponse",
            buildJsonObject {
                put("numero", 1); put("choix", 0); put("maintenant", 0); put("debut", 0); put("fin", 9_999_999_999_999)
                put("temps_ms", 1); put("delaiMs", 999_999)
            }.toString(),
            jeton = invite.jeton,
        )
        assertEquals("$reponse", 200, reponse.status)
        val temps = serveur.lister("eruditus_salon_reponses", "salon = '${salon.str("id")}'").single().int("temps_ms")
        val attendu = envoi - horaire.debut
        assertTrue("temps_ms $temps, attendu ~$attendu", temps >= attendu - 50 && temps <= attendu + 1_000)
    }

    @Test
    fun `T94 demarrer sans etre l'hote, seul, deux fois, banque insuffisante`() {
        val seul = Compte.creer(serveur)
        val salonSeul = seul.creerSalon().salon().str("id")
        seul.demarrer(salonSeul).doitEtreErreur(409, "joueurs_insuffisants")

        val s = serveur.salonDeDeux(demarrer = false)
        s.invite.demarrer(s.id).doitEtreErreur(403, "pas_hote")
        serveur.seulementActives(emptySet()) { s.hote.demarrer(s.id).doitEtreErreur(503, "banque_insuffisante") }
        val fiche = serveur.fiche("eruditus_salons", s.id)
        assertEquals("attente", fiche.str("etat"))
        assertEquals("", fiche.str("demarre_le"))
        assertEquals(0, fiche.tableau("questions").size)
        s.demarrer()
        s.hote.demarrer(s.id).doitEtreErreur(409, "salon_demarre")
        assertEquals(s.horaire.demarreLe, Horaire(s.hote.etatSalon(s.id).salon()).demarreLe)
    }

    @Test
    fun `T95 salon plein, deux arrivees pour la derniere place`() {
        val s = serveur.salonDeDeux(demarrer = false)
        Compte.creer(serveur).rejoindre(s.code).doitEtreErreur(409, "salon_complet")

        val hote = Compte.creer(serveur)
        val salon = hote.creerSalon().salon()
        val candidats = (1..4).map { Compte.creer(serveur) }
        val pool = Executors.newFixedThreadPool(4)
        val reponses = candidats.map { c -> pool.submit(Callable { c.rejoindre(salon.str("code")) }) }.map { it.get() }
        pool.shutdown()
        assertEquals(1, reponses.count { it.status == 200 })
        reponses.filter { it.status != 200 }.forEach { it.doitEtreErreur(409, "salon_complet") }
        assertEquals(2, compter("eruditus_salon_membres", "salon = '${salon.str("id")}' && etat = 'membre'"))
    }

    @Test
    fun `T96 rejoindre apres le demarrage, lire un salon sans en etre membre`() {
        val s = serveur.salonDeDeux()
        val dehors = Compte.creer(serveur)
        dehors.rejoindre(s.code).doitEtreErreur(400, "code_invalide")
        dehors.etatSalon(s.id).doitEtreErreur(404, "salon_introuvable")
        attendreJusqua(s.horaire.debut + 30)
        dehors.questionSalon(s.id).doitEtreErreur(404, "salon_introuvable")
        assertEquals(0, compter("eruditus_vues_salon", "joueur = '${dehors.id}'"))
    }

    // --- T106 : comptes supprimés ------------------------------------------------------------------

    private fun supprimerCompte(c: Compte) {
        val r = c.api.post("/api/eruditus/v1/comptes/suppression", buildJsonObject { put("motDePasse", c.motDePasse) }, jeton = c.jeton)
        assertEquals("$r", 204, r.status)
    }

    @Test
    fun `T106 supprimer le compte d'un membre puis de l'hote`() {
        val attente = serveur.salonDeDeux(demarrer = false)
        supprimerCompte(attente.invite)
        assertEquals(listOf(attente.hote.pseudo), attente.hote.etatSalon(attente.id).salon().tableau("joueurs").map { it.jsonObject.str("pseudo") })

        val s = serveur.salonDeDeux()
        attendreJusqua(s.horaire.debut + 30)
        for (c in listOf(s.hote, s.invite)) {
            assertEquals(200, c.questionSalon(s.id).status)
            assertEquals(200, c.repondreSalon(s.id, 1, 0).status)
        }
        supprimerCompte(s.invite)
        for (collection in listOf("eruditus_salon_membres", "eruditus_salon_reponses", "eruditus_vues_salon")) {
            assertEquals(collection, 0, compter(collection, "joueur = '${s.invite.id}'"))
        }
        assertEquals(200, s.hote.etatSalon(s.id).status)

        val autre = serveur.salonDeDeux()
        supprimerCompte(autre.hote)
        assertEquals(0, compter("eruditus_salons", "id = '${autre.id}'"))
        assertEquals(0, compter("eruditus_salon_membres", "salon = '${autre.id}'"))
        autre.invite.etatSalon(autre.id).doitEtreErreur(404, "salon_introuvable")
        autre.invite.questionSalon(autre.id).doitEtreErreur(404, "salon_introuvable")
        assertEquals(JsonNull, autre.invite.salonActuel().obj.champ("salon"))
    }

    // --- T110 : le code jamais dans le journal des requêtes ----------------------------------------

    @Test
    fun `T110 code jamais dans le journal des requetes, null des le demarrage`() {
        val s = serveur.salonDeDeux()
        assertEquals(JsonNull, s.hote.etatSalon(s.id).salon().champ("code"))
        assertEquals(JsonNull, s.invite.salonActuel().salon().champ("code"))
        assertEquals("", serveur.fiche("eruditus_salons", s.id).str("code"))
        // Les journaux de PocketBase s'écrivent par lots : attendre que la requête « rejoindre » y soit.
        val limite = System.currentTimeMillis() + 15_000
        var logs: Reponse
        do {
            Thread.sleep(500)
            logs = serveur.su.get("/api/logs?perPage=500&sort=-created")
        } while (!logs.corps.contains("/salons/rejoindre") && System.currentTimeMillis() < limite)
        assertTrue("Requête rejoindre absente des journaux", logs.corps.contains("/salons/rejoindre"))
        assertFalse("Code dans les journaux", logs.corps.contains(s.code))
    }

    // --- Limiteur (D156) ---------------------------------------------------------------------------

    @Test
    fun `limiteur, la regle des salons passe avant celle d'Eruditus`() {
        val s = serveur.salonDeDeux(demarrer = false)
        val ip = Ips.nouvelle()
        repeat(125) { assertEquals(200, s.hote.etatSalon(s.id, ip).status) }
    }
}
