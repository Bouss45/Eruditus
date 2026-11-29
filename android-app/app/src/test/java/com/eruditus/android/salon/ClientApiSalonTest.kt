package com.eruditus.android.salon

import com.eruditus.android.donnees.api.ClientApi
import com.eruditus.android.donnees.api.ErreurApi
import com.eruditus.android.donnees.api.EtapeSalon
import com.eruditus.android.donnees.api.EtatSalon
import com.eruditus.android.donnees.api.HoraireSalon
import com.eruditus.android.donnees.api.JoueurSalon
import com.eruditus.android.donnees.api.NomEtape
import com.eruditus.android.donnees.api.PlaceSalon
import com.eruditus.android.donnees.api.Resultat
import com.eruditus.android.donnees.api.Route
import com.eruditus.android.donnees.api.TransportFactice
import com.eruditus.android.donnees.api.TransportFactice.Companion.erreur
import com.eruditus.android.salon.SalonsFactices.DEMARRE_LE
import com.eruditus.android.salon.SalonsFactices.ID
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Routes des salons (spec/serveur.md § 5.7) et lecture tolérante (D22, D53) : les champs en plus
 * sont ignorés ; un champ obligatoire absent ou du mauvais type rend la réponse illisible, donc
 * « le serveur ne répond pas ». Un `etat` ou une étape inconnus aussi : l'app ne sait pas où aller.
 */
class ClientApiSalonTest {

    private val transport = TransportFactice()
    private val api = ClientApi(transport) { "jeton" }

    private fun salonOk(corps: String = SalonsFactices.salon()) = runBlocking {
        transport.repondre(Route.SalonEtat, 200, SalonsFactices.enveloppe(corps))
        api.salon(ID)
    }

    /** Le JSON du salon, modifié au [chemin] : [valeur] nulle = la clé disparaît. */
    private fun modifie(chemin: List<String>, valeur: JsonElement?, corps: String = SalonsFactices.salon()): String {
        fun aller(o: JsonObject, reste: List<String>): JsonObject = buildJsonObject {
            for ((k, v) in o) {
                when {
                    k != reste.first() -> put(k, v)
                    reste.size == 1 -> if (valeur != null) put(k, valeur)
                    else -> put(k, aller(v.jsonObject, reste.drop(1)))
                }
            }
        }
        return aller(Json.parseToJsonElement(corps).jsonObject, chemin).toString()
    }

    @Test
    fun `routes des salons, a jeton, l'identifiant dans le chemin`() = runBlocking {
        transport.repondre(Route.SalonCreer, 200, SalonsFactices.enveloppe(SalonsFactices.salon()))
        transport.repondre(Route.SalonRejoindre, 200, SalonsFactices.enveloppe(SalonsFactices.salon(estHote = false)))
        transport.repondre(Route.SalonActuel, 200, """{"salon":null}""")
        transport.repondre(Route.SalonEtat, 200, SalonsFactices.enveloppe(SalonsFactices.salon()))
        transport.repondre(Route.SalonDemarrer, 200, SalonsFactices.enveloppe(SalonsFactices.salon()))
        transport.repondre(Route.SalonQuitter, 204)
        transport.repondre(Route.SalonQuestion, 200, SalonsFactices.question())
        transport.repondre(Route.SalonReponse, 200, "{}")
        transport.repondre(Route.SalonCorrection, 200, SalonsFactices.correction())
        api.creerSalon()
        api.rejoindreSalon("K7M4QX")
        api.salonActuel()
        api.salon(ID)
        api.demarrerSalon(ID)
        api.quitterSalon(ID)
        api.questionSalon(ID)
        api.repondreSalon(ID, 1, 2)
        api.correctionSalon(ID, 1)
        assertEquals(
            listOf(
                "POST /api/eruditus/v1/salons",
                "POST /api/eruditus/v1/salons/rejoindre",
                "GET /api/eruditus/v1/salons/actuel",
                "GET /api/eruditus/v1/salons/$ID",
                "POST /api/eruditus/v1/salons/$ID/demarrer",
                "POST /api/eruditus/v1/salons/$ID/quitter",
                "POST /api/eruditus/v1/salons/$ID/question",
                "POST /api/eruditus/v1/salons/$ID/reponse",
                "POST /api/eruditus/v1/salons/$ID/correction",
            ),
            transport.requetes.map { "${it.methode} ${it.chemin}" },
        )
        assertTrue(transport.requetes.all { it.jeton == "jeton" })
        fun corps(route: Route) = Json.parseToJsonElement(transport.requetesVers(route).single().corps!!).jsonObject.mapValues { it.value.toString() }
        assertEquals(mapOf("code" to "\"K7M4QX\""), corps(Route.SalonRejoindre))
        assertEquals(mapOf("numero" to "1", "choix" to "2"), corps(Route.SalonReponse))
        assertEquals(mapOf("numero" to "1"), corps(Route.SalonCorrection))
    }

    @Test
    fun `un identifiant de salon qui n'est pas fait de lettres et de chiffres n'est jamais envoye`() = runBlocking {
        assertEquals(Resultat.Echec(ErreurApi.Serveur), api.salon("../x"))
        assertEquals(Resultat.Echec(ErreurApi.Serveur), api.salon(""))
        assertTrue(transport.requetes.isEmpty())
    }

    @Test
    fun `salon en attente lu en entier`() {
        val s = (salonOk() as Resultat.Ok).valeur
        assertEquals(ID, s.id)
        assertEquals(EtatSalon.Attente, s.etat)
        assertEquals("K7M4QX", s.code)
        assertEquals("Hibou_42", s.hote)
        assertTrue(s.estHote)
        assertEquals(2, s.joueursMax)
        assertEquals(1, s.nombreQuestions)
        assertEquals(HoraireSalon(null, 3_000, 20_000, 2_000, 10_000), s.horaire)
        assertEquals(EtapeSalon(NomEtape.Attente, null, 1_799_999_999_000, 1_800_001_800_000), s.etape)
        assertEquals(DEMARRE_LE - 1_000, s.maintenant)
        assertEquals(listOf(JoueurSalon("Hibou_42", hote = true, moi = true, parti = false, repondu = null), JoueurSalon("Hypatie", false, false, false, null)), s.joueurs)
        assertTrue(s.classement.isEmpty())
    }

    @Test
    fun `salon demarre - code nul, heures en ms depuis l'epoch (plus grandes qu'un Int), repondu et classement`() {
        val corps = SalonsFactices.demarre(
            DEMARRE_LE + 5_000,
            SalonsFactices.etape("question", 1, DEMARRE_LE + 3_000, DEMARRE_LE + 23_000),
            classement = listOf(SalonsFactices.place(1, "Hypatie", 3), SalonsFactices.place(2, "Hibou_42", 0, moi = true, parti = true)),
            joueurs = listOf(SalonsFactices.joueur("Hibou_42", true, true, repondu = false), SalonsFactices.joueur("Hypatie", repondu = true)),
        )
        val s = (salonOk(corps) as Resultat.Ok).valeur
        assertEquals(EtatSalon.Demarre, s.etat)
        assertNull(s.code)
        assertEquals(DEMARRE_LE, s.horaire.demarreLe)
        assertEquals(EtapeSalon(NomEtape.Question, 1, DEMARRE_LE + 3_000, DEMARRE_LE + 23_000), s.etape)
        assertEquals(listOf(false, true), s.joueurs.map { it.repondu })
        assertEquals(PlaceSalon(2, "Hibou_42", 0, 0, moi = true, parti = true), s.classement[1])
    }

    @Test
    fun `chaque etat et chaque etape du serveur sont connus`() {
        for (etat in listOf("attente", "demarre", "fini", "expire", "ferme")) {
            assertTrue(etat, salonOk(SalonsFactices.salon(etat)) is Resultat.Ok)
        }
        for (nom in listOf("attente", "annonce", "question", "marge", "correction", "fin")) {
            val corps = SalonsFactices.salon(etape = SalonsFactices.etape(nom, null, null, null))
            assertTrue(nom, salonOk(corps) is Resultat.Ok)
        }
    }

    @Test
    fun `champs en plus ignores, a chaque niveau (D22)`() {
        val corps = SalonsFactices.salon(
            extra = ""","reglages":{"nombre":10},"nouveau":[1,2]""",
            etape = """{"nom":"attente","numero":null,"debut":1,"fin":2,"prochaine":"x"}""",
            joueurs = listOf("""{"pseudo":"Hibou_42","hote":true,"moi":true,"parti":false,"repondu":null,"elo":1500}"""),
            classement = listOf("""{"rang":1,"pseudo":"Hibou_42","points":0,"bonnes":0,"moi":true,"parti":false,"temps":12}"""),
        )
        assertTrue(salonOk(corps) is Resultat.Ok)
    }

    @Test
    fun `champ obligatoire absent - reponse illisible, donc le serveur ne repond pas (D53)`() {
        val chemins = listOf(
            listOf("id"), listOf("etat"), listOf("hote"), listOf("estHote"), listOf("joueursMax"), listOf("nombreQuestions"),
            listOf("horaire"), listOf("horaire", "demarreLe"), listOf("horaire", "annonceMs"), listOf("horaire", "questionMs"),
            listOf("horaire", "margeMs"), listOf("horaire", "correctionMs"),
            listOf("etape"), listOf("etape", "nom"), listOf("etape", "numero"), listOf("etape", "debut"), listOf("etape", "fin"),
            listOf("maintenant"), listOf("joueurs"), listOf("classement"),
        )
        for (chemin in chemins) {
            assertEquals(chemin.toString(), Resultat.Echec(ErreurApi.Serveur), salonOk(modifie(chemin, null)))
        }
    }

    @Test
    fun `champ obligatoire du mauvais type - reponse illisible`() {
        val cas = listOf(
            listOf("etat") to JsonPrimitive("archive"),
            listOf("etat") to JsonPrimitive(3),
            listOf("estHote") to JsonPrimitive("oui"),
            listOf("joueursMax") to JsonPrimitive("2"),
            listOf("nombreQuestions") to JsonPrimitive(0),
            listOf("horaire", "questionMs") to JsonPrimitive("20000"),
            listOf("horaire", "demarreLe") to JsonPrimitive("hier"),
            listOf("etape", "nom") to JsonPrimitive("pause"),
            listOf("etape", "numero") to JsonPrimitive("1"),
            listOf("maintenant") to JsonPrimitive("12:00"),
            listOf("maintenant") to JsonNull,
            listOf("joueurs") to JsonPrimitive("Hibou_42"),
            listOf("classement") to JsonNull,
            listOf("hote") to JsonPrimitive(""),
            listOf("id") to JsonPrimitive("../x"),
        )
        for ((chemin, valeur) in cas) {
            assertEquals("$chemin = $valeur", Resultat.Echec(ErreurApi.Serveur), salonOk(modifie(chemin, valeur)))
        }
    }

    @Test
    fun `un joueur ou une place mal formes rendent la reponse illisible`() {
        val joueurSansPseudo = """{"hote":true,"moi":true,"parti":false,"repondu":null}"""
        val joueurRepondu = """{"pseudo":"A","hote":true,"moi":true,"parti":false,"repondu":"oui"}"""
        val placeSansRang = """{"pseudo":"A","points":1,"bonnes":1,"moi":true,"parti":false}"""
        assertEquals(Resultat.Echec(ErreurApi.Serveur), salonOk(SalonsFactices.salon(joueurs = listOf(joueurSansPseudo))))
        assertEquals(Resultat.Echec(ErreurApi.Serveur), salonOk(SalonsFactices.salon(joueurs = listOf(joueurRepondu))))
        assertEquals(Resultat.Echec(ErreurApi.Serveur), salonOk(SalonsFactices.salon(classement = listOf(placeSansRang))))
    }

    @Test
    fun `code absent ou nul - pas de code, sans erreur`() {
        assertNull((salonOk(SalonsFactices.salon(code = null)) as Resultat.Ok).valeur.code)
        assertNull((salonOk(modifie(listOf("code"), null)) as Resultat.Ok).valeur.code)
    }

    @Test
    fun `actuel - un salon vivant, ou aucun (D158)`() = runBlocking {
        transport.repondre(Route.SalonActuel, 200, """{"salon":null}""")
        assertEquals(Resultat.Ok(null), api.salonActuel())
        transport.repondre(Route.SalonActuel, 200, SalonsFactices.enveloppe(SalonsFactices.salon()))
        assertEquals(ID, ((api.salonActuel() as Resultat.Ok).valeur)!!.id)
        transport.repondre(Route.SalonActuel, 200, "{}")
        assertEquals(Resultat.Echec(ErreurApi.Serveur), api.salonActuel())
    }

    @Test
    fun `question lue - jamais la bonne reponse, l'heure du serveur avec elle`() = runBlocking {
        transport.repondre(Route.SalonQuestion, 200, SalonsFactices.question(extra = ""","explication":"x","bonneReponse":0,"difficulte":4"""))
        val q = (api.questionSalon(ID) as Resultat.Ok).valeur
        assertEquals(1, q.numero)
        assertEquals(1, q.total)
        assertEquals("Qui a peint La Joconde ?", q.enonce)
        assertEquals(listOf("Léonard", "Michel-Ange", "Raphaël", "Botticelli"), q.choix)
        assertEquals(3, q.points)
        assertEquals(DEMARRE_LE + 3_000, q.debut)
        assertEquals(DEMARRE_LE + 23_000, q.fin)
        assertEquals(DEMARRE_LE + 3_100, q.maintenant)
    }

    @Test
    fun `question illisible - pas 4 choix, numero hors du total, champ absent`() = runBlocking {
        val bonne = SalonsFactices.question()
        val cas = listOf(
            bonne.replace(""""choix":["Léonard","Michel-Ange","Raphaël","Botticelli"]""", """"choix":["A","B","C"]"""),
            bonne.replace(""""numero":1""", """"numero":2"""),
            bonne.replace(""""points":3,""", ""),
            bonne.replace(""""enonce":"Qui a peint La Joconde ?",""", ""),
            bonne.replace(""""fin":""", """"finale":"""),
            bonne.replace(""""maintenant":""", """"mnt":"""),
        )
        for (corps in cas) {
            transport.repondre(Route.SalonQuestion, 200, corps)
            assertEquals(corps, Resultat.Echec(ErreurApi.Serveur), api.questionSalon(ID))
        }
    }

    @Test
    fun `correction lue avec le salon et son classement`() = runBlocking {
        val salon = SalonsFactices.demarre(
            DEMARRE_LE + 26_000,
            SalonsFactices.etape("correction", 1, DEMARRE_LE + 25_000, DEMARRE_LE + 35_000),
            classement = listOf(SalonsFactices.place(1, "Hibou_42", 3, moi = true)),
        )
        transport.repondre(Route.SalonCorrection, 200, SalonsFactices.correction(salon = salon))
        val c = (api.correctionSalon(ID, 1) as Resultat.Ok).valeur
        assertEquals(1, c.correction.numero)
        assertEquals(0, c.correction.choix)
        assertTrue(c.correction.correcte)
        assertEquals(3, c.correction.points)
        assertEquals(0, c.correction.bonneReponse)
        assertEquals("Léonard de Vinci, vers 1503.", c.correction.explication)
        assertNull(c.correction.source)
        assertEquals(1, c.salon.classement.size)
    }

    @Test
    fun `correction sans reponse - choix nul , bonneReponse hors 0 a 3 - illisible`() = runBlocking {
        transport.repondre(Route.SalonCorrection, 200, SalonsFactices.correction(choix = null, correcte = false, points = 0, bonne = 2))
        val c = (api.correctionSalon(ID, 1) as Resultat.Ok).valeur.correction
        assertNull(c.choix)
        assertEquals(2, c.bonneReponse)
        transport.repondre(Route.SalonCorrection, 200, SalonsFactices.correction(bonne = 4))
        assertEquals(Resultat.Echec(ErreurApi.Serveur), api.correctionSalon(ID, 1))
    }

    @Test
    fun `correction - enonce et 4 textes lus, comme ceux de la question servie`() = runBlocking {
        transport.repondre(Route.SalonCorrection, 200, SalonsFactices.correction())
        val c = (api.correctionSalon(ID, 1) as Resultat.Ok).valeur.correction
        assertEquals("Qui a peint La Joconde ?", c.enonce)
        assertEquals(listOf("Léonard", "Michel-Ange", "Raphaël", "Botticelli"), c.choixTextes)
    }

    @Test
    fun `correction d'un ancien serveur - sans enonce ni textes, lisible (D22)`() = runBlocking {
        transport.repondre(Route.SalonCorrection, 200, SalonsFactices.correction(textes = ""))
        val c = (api.correctionSalon(ID, 1) as Resultat.Ok).valeur.correction
        assertNull(c.enonce)
        assertNull(c.choixTextes)
        assertEquals(0, c.bonneReponse)
    }

    @Test
    fun `correction - choixTextes qui n'a pas 4 textes est traite comme absent`() = runBlocking {
        for (mauvais in listOf("""["A","B","C"]""", """["A","B","C","D","E"]""", """["A","B","C",""]""", """["A","B","C",4]""", """"texte"""", "null")) {
            val textes = """"enonce":"Q ?","choixTextes":$mauvais,"""
            transport.repondre(Route.SalonCorrection, 200, SalonsFactices.correction(textes = textes))
            val c = (api.correctionSalon(ID, 1) as Resultat.Ok).valeur.correction
            assertNull(mauvais, c.choixTextes)
            assertEquals("Q ?", c.enonce)
        }
    }

    @Test
    fun `refus du serveur - le code est rendu, 429 et 401 par leur statut`() = runBlocking {
        transport.repondre(Route.SalonRejoindre, 409, erreur("salon_complet", 409))
        assertEquals(Resultat.Echec(ErreurApi.Refus(409, "salon_complet")), api.rejoindreSalon("K7M4QX"))
        transport.repondre(Route.SalonRejoindre, 400, erreur("code_invalide"))
        assertEquals(Resultat.Echec(ErreurApi.Refus(400, "code_invalide")), api.rejoindreSalon("K7M4QX"))
        transport.repondre(Route.SalonEtat, 404, erreur("salon_introuvable", 404))
        assertEquals(Resultat.Echec(ErreurApi.Refus(404, "salon_introuvable")), api.salon(ID))
        transport.repondre(Route.SalonEtat, 429, "")
        assertEquals(Resultat.Echec(ErreurApi.TropDeTentatives), api.salon(ID))
        transport.repondre(Route.SalonEtat, 401, "")
        assertEquals(Resultat.Echec(ErreurApi.NonAutorise), api.salon(ID))
        transport.repondre(Route.SalonEtat, 502, "<html>")
        assertEquals(Resultat.Echec(ErreurApi.Serveur), api.salon(ID))
    }

    @Test
    fun `les corps vides de la reponse et du quitter sont acceptes`() = runBlocking {
        transport.repondre(Route.SalonReponse, 200, "{}")
        assertEquals(Resultat.Ok(Unit), api.repondreSalon(ID, 1, 0))
        transport.repondre(Route.SalonQuitter, 204)
        assertEquals(Resultat.Ok(Unit), api.quitterSalon(ID))
        // la réponse du serveur à `reponse` ne porte pas de choix : l'app envoie 0 à 3, jamais autre chose
        assertEquals("0", Json.parseToJsonElement(transport.requetesVers(Route.SalonReponse).single().corps!!).jsonObject["choix"]!!.jsonPrimitive.content)
    }
}
