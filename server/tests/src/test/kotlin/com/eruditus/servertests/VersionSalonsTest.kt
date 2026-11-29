package com.eruditus.servertests

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Version minimale des salons (spec/serveur.md § 5.7, D161 – D165, T113 – T116) : l'en-tête
 * `X-Eruditus-Version` ferme les seules routes de salon, sans rien lire ni écrire ; le solo
 * l'ignore. T113, T114 et T116 sur le serveur principal (minimum 1000), T115 sur le serveur
 * « version salons » (minimum 1001).
 */
class VersionSalonsTest {
    private val serveur = Serveur.principal

    private fun cles(element: JsonElement?): Set<String> = when (element) {
        is JsonObject -> element.keys + element.values.flatMap { cles(it) }
        is JsonArray -> element.flatMap { cles(it) }.toSet()
        else -> emptySet()
    }

    private fun etatMembre(s: Serveur, salon: String, compte: Compte): String =
        s.lister("eruditus_salon_membres", "salon = '$salon' && joueur = '${compte.id}'").single().str("etat")

    private fun codeEssais(s: Serveur, compte: Compte): JsonElement? = s.fiche("eruditus_joueurs", compte.id)["code_essais"]

    // --- T113 ---------------------------------------------------------------------------------------

    @Test
    fun `T113 app trop ancienne, chaque route de salon refusee sans rien lire ni ecrire`() {
        val api = serveur.api
        val s = serveur.salonDeDeux(demarrer = false)
        val autre = Compte.creer(serveur)
        val essais = codeEssais(serveur, autre)
        val code = buildJsonObject { put("code", "ZZZZZZ") }
        val numero = buildJsonObject { put("numero", 1) }
        val choix = buildJsonObject { put("numero", 1); put("choix", 0) }
        val refus = mutableListOf<Reponse>()

        // Salon en attente : créer (l'hôte fermerait son salon), rejoindre, actuel, état, démarrer, quitter.
        refus += api.post(SALONS, jeton = s.hote.jeton, version = "999")
        refus += api.post("$SALONS/rejoindre", code, jeton = autre.jeton, version = "999")
        refus += api.get("$SALONS/actuel", s.invite.jeton, version = "999")
        refus += api.get("$SALONS/${s.id}", s.invite.jeton, version = "999")
        refus += api.post("$SALONS/${s.id}/demarrer", jeton = s.hote.jeton, version = "999")
        refus += api.post("$SALONS/${s.id}/quitter", jeton = s.invite.jeton, version = "999")
        assertEquals("attente", serveur.fiche("eruditus_salons", s.id).str("etat"))
        assertEquals(1, serveur.compter("eruditus_salons", "hote = '${s.hote.id}'"))
        assertEquals(0, serveur.compter("eruditus_salon_membres", "joueur = '${autre.id}'"))
        assertEquals(essais, codeEssais(serveur, autre))
        assertEquals("membre", etatMembre(serveur, s.id, s.invite))

        // Salon démarré, à l'étape question : question, réponse, correction.
        s.demarrer()
        attendreJusqua(s.horaire.debut + 30)
        refus += api.post("$SALONS/${s.id}/question", jeton = s.invite.jeton, version = "999")
        refus += api.post("$SALONS/${s.id}/reponse", choix, jeton = s.invite.jeton, version = "999")
        refus += api.post("$SALONS/${s.id}/correction", numero, jeton = s.invite.jeton, version = "999")
        assertEquals(0, serveur.compter("eruditus_vues_salon", "joueur = '${s.invite.id}'"))
        assertEquals(0, serveur.compter("eruditus_salon_reponses", "salon = '${s.id}'"))
        assertEquals("membre", etatMembre(serveur, s.id, s.invite))

        refus.forEach { it.doitEtreErreur(403, "version_trop_ancienne") }
        assertEquals("Corps différents : $refus", 1, refus.map { it.corps }.toSet().size)

        // Sans jeton : le jeton passe d'abord.
        val sansJeton = listOf(
            api.post(SALONS, jeton = null, version = "999"),
            api.post("$SALONS/rejoindre", code, jeton = null, version = "999"),
            api.get("$SALONS/actuel", null, version = "999"),
            api.get("$SALONS/${s.id}", null, version = "999"),
            api.post("$SALONS/${s.id}/demarrer", jeton = null, version = "999"),
            api.post("$SALONS/${s.id}/quitter", jeton = null, version = "999"),
            api.post("$SALONS/${s.id}/question", jeton = null, version = "999"),
            api.post("$SALONS/${s.id}/reponse", choix, jeton = null, version = "999"),
            api.post("$SALONS/${s.id}/correction", numero, jeton = null, version = "999"),
        )
        sansJeton.forEach { assertEquals("$it", 401, it.status) }
    }

    // --- T114 ---------------------------------------------------------------------------------------

    @Test
    fun `T114 en-tete illisible sur une route de salon`() {
        val api = serveur.api
        val compte = Compte.creer(serveur)
        val essais = codeEssais(serveur, compte)
        val code = buildJsonObject { put("code", "ZZZZZZ") }
        for (valeur in listOf("abc", "-1", "+1001", "1 001", "1e3", "1.5", "0x3E8", "1234567890")) {
            api.post(SALONS, jeton = compte.jeton, version = valeur).doitEtreErreur(400, "requete_invalide")
            api.post("$SALONS/rejoindre", code, jeton = compte.jeton, version = valeur).doitEtreErreur(400, "requete_invalide")
            api.get("$SALONS/actuel", compte.jeton, version = valeur).doitEtreErreur(400, "requete_invalide")
        }
        assertEquals(0, serveur.compter("eruditus_salons", "hote = '${compte.id}'"))
        assertEquals(0, serveur.compter("eruditus_salon_membres", "joueur = '${compte.id}'"))
        assertEquals(essais, codeEssais(serveur, compte))
    }

    // --- T115 ---------------------------------------------------------------------------------------

    @Test
    fun `T115 minimum remonte a 1001, salons fermes, solo ouvert`() {
        val haut = Serveur.versionSalons
        val compte = Compte.creer(haut)
        for (valeur in listOf(null, "1000")) {
            haut.api.post(SALONS, jeton = compte.jeton, version = valeur).doitEtreErreur(403, "version_trop_ancienne")
        }
        assertEquals(0, haut.compter("eruditus_salons", "hote = '${compte.id}'"))
        assertEquals(0, haut.compter("eruditus_salon_membres", "joueur = '${compte.id}'"))
        assertEquals("attente", haut.api.post(SALONS, jeton = compte.jeton, version = "1001").salon().str("etat"))

        val info = haut.api.get("/api/eruditus/v1/info", null)
        assertEquals(1001, info.obj.int("versionMinimaleSalons"))
        assertEquals(1000, info.obj.int("versionMinimale"))

        // Le solo, sans en-tête : mêmes réponses que sur le serveur principal.
        fun solo(s: Serveur): List<Set<String>> {
            val c = Compte.creer(s)
            val moi = c.moi()
            assertEquals("$moi", 200, moi.status)
            return listOf(cles(moi.json)) + c.jouerAvec(3).map { cles(it) }
        }
        assertEquals(solo(serveur), solo(haut))
    }

    // --- T116 ---------------------------------------------------------------------------------------

    /** Les routes du solo jouées avec [version] : statut et noms de champ de chaque réponse. */
    private fun solo(version: String?): List<Pair<Int, Set<String>>> {
        val api = serveur.api
        val compte = api.post(
            "/api/eruditus/v1/comptes",
            buildJsonObject { put("pseudo", Compte.pseudoUnique("ver")); put("motDePasse", "mdp-version-solo") },
            version = version,
        )
        val jeton = compte.obj.str("token")
        val moi = api.get("/api/eruditus/v1/moi", jeton, version = version)
        val partie = api.post("/api/eruditus/v1/parties", jeton = jeton, version = version)
        val id = partie.obj.objet("partie").str("id")
        val reponse = api.post(
            "/api/eruditus/v1/parties/$id/reponse",
            buildJsonObject { put("numero", 1); put("choix", 0) },
            jeton = jeton,
            version = version,
        )
        val question = api.post("/api/eruditus/v1/parties/$id/question", jeton = jeton, version = version)
        val elo = api.get("/api/eruditus/v1/classement/elo", jeton, version = version)
        val historique = api.get("/api/eruditus/v1/historique", jeton, version = version)
        return listOf(compte, moi, partie, reponse, question, elo, historique).map { it.status to cles(it.json) }
    }

    @Test
    fun `T116 solo jamais bloque, quel que soit l'en-tete`() {
        val infos = listOf("999", "abc", null).map { serveur.api.get("/api/eruditus/v1/info", null, version = it) }
        infos.forEach { assertEquals("$it", 200, it.status) }
        assertEquals(1, infos.map { it.corps }.toSet().size)
        val info = infos.first().obj
        assertEquals(setOf("versionMinimale", "versionMinimaleSalons"), info.keys)
        assertEquals(1000, info.int("versionMinimale"))
        assertEquals(1000, info.int("versionMinimaleSalons"))

        val sans = solo(null)
        sans.forEach { (status, _) -> assertEquals(200, status) }
        assertEquals(sans, solo("999"))
        assertEquals(sans, solo("abc"))
    }
}
