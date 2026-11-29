package com.eruditus.servertests

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals

/** Outils des tests de salon (spec/serveur.md § 5.7, D139 – D160). */
const val SALONS = "/api/eruditus/v1/salons"

fun Compte.creerSalon(ip: String? = Ips.nouvelle()): Reponse = api.post(SALONS, jeton = jeton, ip = ip)

fun Compte.rejoindre(code: String, ip: String? = Ips.nouvelle()): Reponse =
    api.post("$SALONS/rejoindre", buildJsonObject { put("code", code) }, jeton = jeton, ip = ip)

fun Compte.salonActuel(): Reponse = api.get("$SALONS/actuel", jeton)

fun Compte.etatSalon(id: String, ip: String? = Ips.nouvelle()): Reponse = api.get("$SALONS/$id", jeton, ip)

fun Compte.demarrer(id: String): Reponse = api.post("$SALONS/$id/demarrer", jeton = jeton)

fun Compte.quitterSalon(id: String): Reponse = api.post("$SALONS/$id/quitter", jeton = jeton)

fun Compte.questionSalon(id: String): Reponse = api.post("$SALONS/$id/question", jeton = jeton)

fun Compte.repondreSalon(id: String, numero: Int, choix: Int): Reponse =
    api.post("$SALONS/$id/reponse", buildJsonObject { put("numero", numero); put("choix", choix) }, jeton = jeton)

fun Compte.repondreSalonBrut(id: String, corps: JsonElement): Reponse = api.post("$SALONS/$id/reponse", corps, jeton = jeton)

fun Compte.correctionSalon(id: String, numero: Int = 1): Reponse =
    api.post("$SALONS/$id/correction", buildJsonObject { put("numero", numero) }, jeton = jeton)

fun Reponse.salon(): JsonObject {
    assertEquals("$this", 200, status)
    return obj.objet("salon")
}

/** L'horaire d'un salon démarré d'une question (D141), en ms depuis l'epoch. */
class Horaire(salon: JsonObject) {
    private val h = salon.objet("horaire")
    val demarreLe: Long = h.long("demarreLe")
    val debut: Long = demarreLe + h.long("annonceMs")
    val finQuestion: Long = debut + h.long("questionMs")
    val finMarge: Long = finQuestion + h.long("margeMs")
    val fin: Long = finMarge + h.long("correctionMs")
}

/** Le serveur et les tests tournent sur la même machine : même horloge. */
fun attendreJusqua(instant: Long) {
    val reste = instant - System.currentTimeMillis()
    if (reste > 0) Thread.sleep(reste)
}

/** Un salon de deux comptes : l'hôte l'a créé, l'invité l'a rejoint ; démarré si demandé. */
class SalonDeDeux(val serveur: Serveur, val hote: Compte, val invite: Compte, val id: String, val code: String) {
    lateinit var horaire: Horaire

    fun demarrer(): SalonDeDeux {
        horaire = Horaire(hote.demarrer(id).salon())
        return this
    }

    /** Question servie du salon (lue par le superutilisateur) et sa bonne réponse, 0 – 3. */
    val questionId: String get() = serveur.fiche("eruditus_salons", id).tableau("questions").first().jsonPrimitive.content
    val bonne: Int get() = serveur.fiche("eruditus_questions", questionId).int("bonne_reponse") - 1
}

fun Serveur.salonDeDeux(
    hote: Compte = Compte.creer(this),
    invite: Compte = Compte.creer(this),
    demarrer: Boolean = true,
): SalonDeDeux {
    val salon = hote.creerSalon().salon()
    val code = salon.str("code")
    assertEquals(200, invite.rejoindre(code).status)
    val s = SalonDeDeux(this, hote, invite, salon.str("id"), code)
    return if (demarrer) s.demarrer() else s
}

/**
 * Un salon joué à côté des tests du solo (T101) : deux comptes à eux, la question vue et une
 * réponse donnée ; l'horaire continue seul.
 */
fun Serveur.salonACote(): Serveur {
    val s = salonDeDeux()
    attendreJusqua(s.horaire.debut + 30)
    assertEquals(200, s.hote.questionSalon(s.id).status)
    assertEquals(200, s.invite.questionSalon(s.id).status)
    assertEquals(200, s.hote.repondreSalon(s.id, 1, 0).status)
    return this
}

/** Seules ces questions sont actives pendant [bloc] ; les autres retrouvent ensuite leur état. */
fun <T> Serveur.seulementActives(ids: Set<String>, bloc: () -> T): T {
    val actives = lister("eruditus_questions", "active = true").map { it.str("id") }.filter { it !in ids }
    actives.forEach { regler("eruditus_questions", it, "active" to false) }
    try {
        return bloc()
    } finally {
        actives.forEach { regler("eruditus_questions", it, "active" to true) }
    }
}

/** Lance la purge des salons (D142) : la commande des hooks, qui ne fait qu'appeler `purgerSalons`. */
fun Serveur.purger() {
    val r = commande("eruditus-salons-purge")
    assertEquals(r.sortie, 0, r.code)
}

/** Une vue en salon écrite par le superutilisateur (T102). */
fun Serveur.ecrireVue(joueur: Compte, question: String, vueLe: String) {
    val r = su.post(
        "/api/collections/eruditus_vues_salon/records",
        buildJsonObject { put("joueur", joueur.id); put("question", question); put("vue_le", vueLe) },
    )
    assertEquals("$r", 200, r.status)
}

/** Banque du serveur « salon court » : 6 questions, niveaux 1 à 5 puis 3. */
object BanqueSalon {
    val questions: List<JsonObject> = (0 until 6).map { i ->
        buildJsonObject {
            put("ref", "sal-%03d".format(i))
            put("enonce", "Question de salon numéro $i ?")
            put("choix", buildJsonArray { "ABCD".forEach { add(JsonPrimitive("Choix $it $i")) } })
            put("bonneReponse", i % 4)
            put("active", true)
            put("explication", "Explication de salon $i.")
            put("source", "Source de salon")
            put("niveau", listOf(1, 2, 3, 4, 5, 3)[i])
        }
    }

    fun bonne(enonce: String): Int = questions.first { it.str("enonce") == enonce }.int("bonneReponse")
}

/** Partie du solo jouée en entier : chaque question servie (avec son enjeu) et sa réponse. */
fun Compte.jouerPartie(bonne: (String) -> Int): Pair<String, List<Pair<JsonObject, JsonObject>>> {
    val (id, premiere) = commencer()
    var question = premiere
    val tours = mutableListOf<Pair<JsonObject, JsonObject>>()
    for (numero in 1..5) {
        val r = repondre(id, numero, bonne(question.str("enonce")))
        assertEquals("$r", 200, r.status)
        tours += question to r.obj
        if (numero < 5) question = question(id).obj.objet("question")
    }
    return id to tours
}
