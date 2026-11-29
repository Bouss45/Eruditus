package com.eruditus.android.salon

import com.eruditus.android.compte.TexteErreur
import com.eruditus.android.donnees.api.ClientApi
import com.eruditus.android.donnees.api.EtapeSalon
import com.eruditus.android.donnees.api.HoraireSalon
import com.eruditus.android.donnees.api.NomEtape
import com.eruditus.android.donnees.api.ReponseHttp
import com.eruditus.android.donnees.api.Route
import com.eruditus.android.donnees.api.TransportEchoue
import com.eruditus.android.donnees.api.TransportFactice
import com.eruditus.android.donnees.api.TransportFactice.Companion.erreur
import com.eruditus.android.salon.SalonsFactices.DEMARRE_LE
import com.eruditus.android.salon.SalonsFactices.enveloppe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Le déroulement d'un salon dans l'app (spec/ecrans.md § 18, D140, D141), en temps virtuel contre
 * un serveur factice dont l'heure avance avec le test : à t = 0 il est 1 s avant le démarrage du
 * salon. Annonce 3 s, question 20 s, marge 2 s, correction 10 s, 1 question (premier sujet).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DeroulementSalonTest {

    private val transport = TransportFactice()
    private val api = ClientApi(transport) { "jeton" }
    private val sorties = mutableListOf<Pair<Long, SortieSalon>>()
    private val appels = mutableListOf<Pair<Long, Route>>()
    private val horaire = HoraireSalon(DEMARRE_LE, 3_000, 20_000, 2_000, 10_000)

    /** L'heure du serveur au temps virtuel [t] : 1 s avant le démarrage à t = 0. */
    private fun serveur(t: Long) = DEMARRE_LE - 1_000 + t

    private val TestScope.maintenant: Long get() = testScheduler.currentTime

    private fun json(e: EtapeSalon) = SalonsFactices.etape(e.nom.code, e.numero, e.debut, e.fin)

    /** Le salon démarré tel que le serveur le voit à l'instant du test. */
    private fun TestScope.vue(classement: List<String> = emptyList()): String {
        val now = serveur(maintenant)
        val e = ReglesSalon.etape(horaire, 1, now)
        return SalonsFactices.salon(
            if (e.nom == NomEtape.Fin) "fini" else "demarre", code = null, demarreLe = DEMARRE_LE,
            etape = json(e), maintenant = now, classement = classement,
        )
    }

    private fun TestScope.journal(route: Route, reponse: () -> ReponseHttp) = transport.repondreAvec(route) {
        appels += maintenant to route
        reponse()
    }

    /** Un serveur qui suit l'horaire : le salon, la question, la réponse, la correction. */
    private fun TestScope.serveurDemarre() {
        journal(Route.SalonActuel) { ReponseHttp(200, enveloppe(vue())) }
        journal(Route.SalonEtat) { ReponseHttp(200, enveloppe(vue())) }
        journal(Route.SalonQuestion) { ReponseHttp(200, SalonsFactices.question(maintenant = serveur(maintenant))) }
        journal(Route.SalonReponse) { ReponseHttp(200, "{}") }
        journal(Route.SalonCorrection) { ReponseHttp(200, SalonsFactices.correction(salon = vue(listOf(SalonsFactices.place(1, "Hibou_42", 3, moi = true))))) }
        journal(Route.SalonQuitter) { ReponseHttp(204, "") }
    }

    private fun TestScope.deroulement(graine: Int = 7, versionApp: Int = 1015, minimum: Int = 1000) = DeroulementSalon(
        api = api,
        versionApp = versionApp,
        versionMinimaleSalons = { minimum },
        effacerSession = {},
        horloge = { testScheduler.currentTime },
        portee = backgroundScope,
        aleatoire = Random(graine),
        sortir = { sorties += testScheduler.currentTime to it },
    )

    private fun requetes(route: Route) = appels.filter { it.second == route }.map { it.first }

    /** Les deux décalages que tire le déroulement de graine 7 : la question, puis la correction. */
    private val decalages: Pair<Long, Long> = Random(7).let { ReglesSalon.decalage(it) to ReglesSalon.decalage(it) }

    private suspend fun TestScope.avancer(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    @Test
    fun `la question est demandee au debut de son etape, decalee de 0 a 250 ms`() = runTest {
        serveurDemarre()
        val d = deroulement()
        d.ouvrirJouer()
        avancer(10_000)
        assertEquals(SortieSalon.Direct, sorties.single().second)
        // La question 1 commence 3 s après le démarrage, soit à t = 4 000 : jamais avant.
        assertEquals(listOf(4_000 + decalages.first), requetes(Route.SalonQuestion))
        assertTrue(decalages.first in 0..250)
        val e = d.etat.value!!
        assertEquals(1, e.question?.numero)
        // Le chrono part de la fin annoncée (3 s + 20 s après le démarrage), en horloge monotone.
        assertEquals(24_000L, e.finQuestionMs)
    }

    @Test
    fun `l'etat du salon est demande toutes les 2 s pendant la question et sa marge, puis plus`() = runTest {
        serveurDemarre()
        val d = deroulement()
        d.ouvrirJouer()
        avancer(30_000)
        val depart = 4_000 + decalages.first
        val sondages = requetes(Route.SalonEtat)
        assertEquals((1..10).map { depart + 2_000L * it }.filter { it < 26_000 }, sondages.filter { it < 26_000 })
        assertTrue("rien dans la correction", sondages.none { it in 26_000..29_999 })
        assertEquals("question d'abord, jamais redemandée", 1, requetes(Route.SalonQuestion).size)
    }

    @Test
    fun `la correction est demandee a la fin de la marge, decalee, puis le classement final`() = runTest {
        serveurDemarre()
        val d = deroulement()
        d.ouvrirJouer()
        avancer(30_000)
        // Fin de la marge : 25 s après le démarrage, soit t = 26 000.
        assertEquals(listOf(26_000 + decalages.second), requetes(Route.SalonCorrection))
        val e = d.etat.value!!
        assertEquals(1, e.correction?.numero)
        assertEquals(1, e.salon.classement.size)
        assertEquals(1, sorties.size)
        // La correction dure 10 s : après, la fin du salon, l'état final est lu et le Classement final s'ouvre.
        avancer(10_000)
        assertEquals(SortieSalon.Final, sorties.last().second)
        assertEquals(36_000L, sorties.last().first)
        assertEquals(36_000L, requetes(Route.SalonEtat).last())
    }

    @Test
    fun `retour en pleine question - la question est demandee aussitot, le chrono part de sa fin`() = runTest {
        serveurDemarre()
        avancer(10_000) // t = 10 000 : 7 s après le début de la question
        val d = deroulement()
        d.ouvrirJouer()
        runCurrent()
        assertEquals(listOf(10_000L), requetes(Route.SalonQuestion))
        val e = d.etat.value!!
        assertEquals(24_000L, e.finQuestionMs)
        assertEquals(14_000L, e.finQuestionMs!! - maintenant)
    }

    @Test
    fun `retour en pleine correction - la correction est demandee aussitot`() = runTest {
        serveurDemarre()
        avancer(30_000)
        val d = deroulement()
        d.ouvrirJouer()
        runCurrent()
        assertTrue(requetes(Route.SalonQuestion).isEmpty())
        assertEquals(listOf(30_000L), requetes(Route.SalonCorrection))
        assertNull(d.etat.value!!.question) // la question n'est plus servie : seule la correction s'affiche
        assertEquals(1, d.etat.value!!.correction?.numero)
    }

    @Test
    fun `un choix part une fois, tant que le chrono tourne, et jamais a 0`() = runTest {
        serveurDemarre()
        val d = deroulement()
        d.ouvrirJouer()
        avancer(8_000)
        d.choisir(2)
        d.choisir(1)
        runCurrent()
        val corps = Json.parseToJsonElement(transport.requetesVers(Route.SalonReponse).single().corps!!).jsonObject
        assertEquals(1, corps["numero"]!!.jsonPrimitive.int)
        assertEquals(2, corps["choix"]!!.jsonPrimitive.int)
        assertEquals(ReponseSalon.Envoyee, d.etat.value!!.reponse)

        // Une autre question : à 0, rien ne part.
        val autre = deroulement(8)
        autre.ouvrirJouer()
        avancer(30_000)
        val avant = transport.requetesVers(Route.SalonReponse).size
        autre.choisir(0)
        runCurrent()
        assertEquals(avant, transport.requetesVers(Route.SalonReponse).size)
    }

    @Test
    fun `reponse refusee trop tard - la question compte sans reponse`() = runTest {
        serveurDemarre()
        journal(Route.SalonReponse) { ReponseHttp(409, erreur("reponse_fermee", 409)) }
        val d = deroulement()
        d.ouvrirJouer()
        avancer(8_000)
        d.choisir(1)
        runCurrent()
        assertEquals(ReponseSalon.Perdue, d.etat.value!!.reponse)
    }

    /** Le réseau tombe : plus aucune route du salon ne répond ; la question est journalisée. */
    private fun TestScope.toutEchoue(echec: () -> Nothing) {
        for (route in listOf(Route.SalonEtat, Route.SalonQuestion, Route.SalonCorrection, Route.SalonReponse, Route.SalonDemarrer)) {
            transport.repondreAvec(route) {
                appels += maintenant to route
                echec()
            }
        }
    }

    @Test
    fun `echecs successifs - un nouvel essai toutes les 2 s, puis Pas de connexion apres 30 s`() = runTest {
        serveurDemarre()
        toutEchoue { throw TransportEchoue(connexionEtablie = false) }
        val d = deroulement()
        d.ouvrirJouer()
        val premier = 4_000 + decalages.first
        avancer(premier + 1_000)
        assertTrue("« Connexion perdue. Reconnexion… »", d.etat.value!!.perdue)
        avancer(40_000)
        // La question n'est plus demandée une fois son étape passée (à t = 24 000) : le reste, ce sont
        // l'état du salon et la correction, toujours toutes les 2 s, sans la moindre pause plus longue.
        val tous = appels.filter { it.second != Route.SalonActuel }.map { it.first }
        assertEquals((0..15).map { premier + 2_000L * it }, tous)
        assertEquals((0..9).map { premier + 2_000L * it }, requetes(Route.SalonQuestion))
        assertEquals(SortieSalon.PasDeConnexion(serveur = false), sorties.last().second)
        assertEquals(premier + 30_000, sorties.last().first)
        assertNull(d.etat.value)
    }

    @Test
    fun `une reponse qui n'est pas le JSON attendu compte comme le serveur qui ne repond pas`() = runTest {
        serveurDemarre()
        toutEchoue { throw IllegalStateException() }
        for (route in listOf(Route.SalonEtat, Route.SalonQuestion, Route.SalonCorrection)) {
            journal(route) { ReponseHttp(200, """{"question":{"numero":1}}""") }
        }
        val d = deroulement()
        d.ouvrirJouer()
        avancer(60_000)
        assertEquals(SortieSalon.PasDeConnexion(serveur = true), sorties.last().second)
    }

    @Test
    fun `un succes remet les echecs a zero - 20 s d'echecs, le reseau revient, 30 s de nouveau avant Pas de connexion`() = runTest {
        serveurDemarre()
        journal(Route.SalonEtat) {
            // Le réseau tombe de 6 s à 26 s, revient (la correction réussit), puis retombe pour de bon à 36 s.
            if (maintenant in 6_000..25_999 || maintenant >= 36_000) throw TransportEchoue(false) else ReponseHttp(200, enveloppe(vue()))
        }
        val d = deroulement()
        d.ouvrirJouer()
        avancer(29_000)
        assertFalse(d.etat.value!!.perdue)
        assertTrue(sorties.none { it.second is SortieSalon.PasDeConnexion })
        avancer(36_999) // t = 65 999 : 20 s d'échecs, puis 29,999 s d'échecs : jamais 30 s de suite
        assertTrue(sorties.none { it.second is SortieSalon.PasDeConnexion })
        avancer(1_000)
        assertEquals(SortieSalon.PasDeConnexion(serveur = false), sorties.last().second)
        assertEquals(66_000L, sorties.last().first)
    }

    @Test
    fun `en arriere-plan, aucune requete , au retour, l'etat du salon, puis l'etape en cours`() = runTest {
        serveurDemarre()
        val d = deroulement()
        d.ouvrirJouer()
        avancer(8_000)
        val avant = appels.size
        d.enArrierePlan()
        avancer(10_000)
        assertEquals(avant, appels.size)
        d.auPremierPlan()
        runCurrent()
        assertEquals(Route.SalonEtat, appels.last().second)
        assertEquals(18_000L, appels.last().first)
        assertEquals("la question déjà reçue n'est pas redemandée", 1, requetes(Route.SalonQuestion).size)
        assertEquals(24_000L, d.etat.value!!.finQuestionMs)
    }

    @Test
    fun `l'etat est lu avant l'etape - ferme - l'Accueil, et plus aucune requete`() = runTest {
        transport.repondreAvec(Route.SalonActuel) {
            ReponseHttp(200, enveloppe(SalonsFactices.salon("ferme", code = null, maintenant = serveur(maintenant))))
        }
        val d = deroulement()
        d.ouvrirJouer()
        avancer(60_000)
        assertEquals(listOf(SortieSalon.Accueil(TexteErreur.SalonFerme)), sorties.map { it.second })
        assertEquals(1, transport.requetes.size)
        assertNull(d.etat.value)
    }

    @Test
    fun `salon introuvable pendant la partie - l'Accueil avec son message`() = runTest {
        serveurDemarre()
        transport.repondreAvec(Route.SalonEtat) { ReponseHttp(404, erreur("salon_introuvable", 404)) }
        val d = deroulement()
        d.ouvrirJouer()
        avancer(10_000)
        assertEquals(SortieSalon.Accueil(TexteErreur.SalonIntrouvable), sorties.last().second)
    }

    @Test
    fun `session expiree pendant la partie - Bienvenue`() = runTest {
        serveurDemarre()
        transport.repondreAvec(Route.SalonQuestion) { ReponseHttp(401, "") }
        val d = deroulement()
        d.ouvrirJouer()
        avancer(10_000)
        assertEquals(SortieSalon.SessionExpiree, sorties.last().second)
    }

    // Jouer à plusieurs et la salle d'attente ------------------------------------------------------

    private fun TestScope.attente(joueurs: List<String> = SalonsFactices.JOUEURS, estHote: Boolean = true) =
        SalonsFactices.salon("attente", estHote = estHote, joueurs = joueurs, maintenant = serveur(maintenant))

    @Test
    fun `Jouer a plusieurs - rien a reprendre, le code se normalise, Rejoindre n'est actif qu'a 6 caracteres`() = runTest {
        transport.repondre(Route.SalonActuel, 200, """{"salon":null}""")
        val d = deroulement()
        d.ouvrirJouer()
        assertTrue(d.jouer.value.ouverture)
        runCurrent()
        assertFalse(d.jouer.value.ouverture)
        d.saisirCode("k7m 4q")
        assertEquals("K7M4Q", d.jouer.value.code)
        assertFalse(d.jouer.value.rejoindreActif)
        d.saisirCode("k7m-4qxzz")
        assertEquals("K7M4QX", d.jouer.value.code)
        assertTrue(d.jouer.value.rejoindreActif)
        assertTrue(sorties.isEmpty())
    }

    @Test
    fun `un salon vivant ramene a sa salle d'attente (D158)`() = runTest {
        transport.repondreAvec(Route.SalonActuel) { ReponseHttp(200, enveloppe(attente())) }
        transport.repondreAvec(Route.SalonEtat) { appels += maintenant to Route.SalonEtat; ReponseHttp(200, enveloppe(attente())) }
        val d = deroulement()
        d.ouvrirJouer()
        runCurrent()
        assertEquals(listOf(SortieSalon.Attente), sorties.map { it.second })
        assertEquals("K7M4QX", d.etat.value!!.salon.code)
    }

    @Test
    fun `creer un salon - la salle d'attente, qui interroge le salon toutes les 2 s, puis le direct des qu'il demarre`() = runTest {
        transport.repondre(Route.SalonActuel, 200, """{"salon":null}""")
        transport.repondreAvec(Route.SalonCreer) { ReponseHttp(200, enveloppe(attente(joueurs = listOf(SalonsFactices.joueur("Hibou_42", true, true))))) }
        var demarre = false
        transport.repondreAvec(Route.SalonEtat) {
            appels += maintenant to Route.SalonEtat
            ReponseHttp(200, enveloppe(if (demarre) vue() else attente()))
        }
        transport.repondre(Route.SalonQuestion, 200, SalonsFactices.question())
        val d = deroulement()
        d.ouvrirJouer()
        runCurrent()
        d.creer()
        assertTrue(d.jouer.value.creation)
        runCurrent()
        assertEquals(listOf(SortieSalon.Attente), sorties.map { it.second })
        avancer(6_500)
        assertEquals(listOf(2_000L, 4_000L, 6_000L), requetes(Route.SalonEtat))
        demarre = true
        avancer(2_000)
        assertEquals(listOf(SortieSalon.Attente, SortieSalon.Direct), sorties.map { it.second })
        assertEquals(8_000L, sorties.last().first)
    }

    @Test
    fun `rejoindre - un code refuse reste sous le champ, la saisie est gardee`() = runTest {
        transport.repondre(Route.SalonActuel, 200, """{"salon":null}""")
        transport.repondre(Route.SalonRejoindre, 400, erreur("code_invalide"))
        val d = deroulement()
        d.ouvrirJouer()
        runCurrent()
        d.saisirCode("K7M4QX")
        d.rejoindre()
        assertTrue(d.jouer.value.rejoint)
        runCurrent()
        assertEquals(TexteErreur.CodeInvalide, d.jouer.value.erreur)
        assertEquals("K7M4QX", d.jouer.value.code)
        assertFalse(d.jouer.value.envoi)
        transport.repondre(Route.SalonRejoindre, 409, erreur("code_essais_trop_nombreux", 409))
        d.rejoindre()
        runCurrent()
        assertEquals(TexteErreur.CodeEssais, d.jouer.value.erreur)
        transport.repondre(Route.SalonRejoindre, 409, erreur("salon_complet", 409))
        d.rejoindre()
        runCurrent()
        assertEquals(TexteErreur.SalonComplet, d.jouer.value.erreur)
        transport.repondre(Route.SalonRejoindre, 429, "")
        d.rejoindre()
        runCurrent()
        assertEquals(TexteErreur.TropDeTentatives, d.jouer.value.message)
        assertNull(d.jouer.value.erreur)
        assertTrue(sorties.isEmpty())
    }

    @Test
    fun `Jouer a plusieurs - reseau et 5xx, Pas de connexion , 401, Bienvenue`() = runTest {
        transport.echouer(Route.SalonActuel, connexionEtablie = false)
        val d = deroulement()
        d.ouvrirJouer()
        runCurrent()
        assertEquals(SortieSalon.PasDeConnexion(serveur = false), sorties.last().second)
        transport.repondre(Route.SalonActuel, 401, "")
        d.ouvrirJouer()
        runCurrent()
        assertEquals(SortieSalon.SessionExpiree, sorties.last().second)
    }

    @Test
    fun `Demarrer - un seul joueur, la raison , l'hote demarre, le direct suit sans attendre 2 s`() = runTest {
        transport.repondre(Route.SalonActuel, 200, enveloppe(attente(joueurs = listOf(SalonsFactices.joueur("Hibou_42", true, true)))))
        transport.repondre(Route.SalonEtat, 200, enveloppe(attente(joueurs = listOf(SalonsFactices.joueur("Hibou_42", true, true)))))
        transport.repondre(Route.SalonDemarrer, 409, erreur("joueurs_insuffisants", 409))
        val d = deroulement()
        d.ouvrirJouer()
        runCurrent()
        d.demarrer()
        runCurrent()
        assertEquals(TexteErreur.SalonJoueurs, d.etat.value!!.erreur)
        assertFalse(d.etat.value!!.demarrage)
        transport.repondre(Route.SalonDemarrer, 503, erreur("banque_insuffisante", 503))
        d.demarrer()
        runCurrent()
        assertEquals(TexteErreur.SalonBanque, d.etat.value!!.erreur)
        journal(Route.SalonQuestion) { ReponseHttp(200, SalonsFactices.question()) }
        journal(Route.SalonDemarrer) { ReponseHttp(200, enveloppe(vue())) }
        d.demarrer()
        runCurrent()
        assertEquals(SortieSalon.Direct, sorties.last().second)
        assertEquals(0L, sorties.last().first)
    }

    @Test
    fun `quitter - l'Accueil aussitot, le serveur prevenu, plus rien ensuite`() = runTest {
        serveurDemarre()
        val d = deroulement()
        d.ouvrirJouer()
        avancer(8_000)
        d.quitter()
        runCurrent()
        assertEquals(SortieSalon.Accueil(null), sorties.last().second)
        assertEquals(listOf(8_000L), requetes(Route.SalonQuitter))
        val avant = appels.size
        avancer(30_000)
        assertEquals(avant, appels.size)
        assertNull(d.etat.value)
    }

    // Version minimale des salons (D161 – D163) ---------------------------------------------------

    private fun refuserVersion(route: Route) = transport.repondreAvec(route) { ReponseHttp(403, erreur("version_trop_ancienne", 403)) }

    @Test
    fun `sous le minimum, Jouer a plusieurs montre Mets a jour sans aucune requete`() = runTest {
        val d = deroulement(versionApp = 1014, minimum = 1015)
        d.ouvrirJouer()
        avancer(10_000)
        assertTrue(d.jouer.value.misAJour)
        assertFalse(d.jouer.value.ouverture)
        d.saisirCode("K7M4QX")
        d.creer()
        d.rejoindre()
        avancer(10_000)
        assertTrue(transport.requetes.isEmpty())
        assertTrue(sorties.isEmpty())
    }

    @Test
    fun `a jour, Jouer a plusieurs demande le salon comme avant`() = runTest {
        serveurDemarre()
        val d = deroulement(versionApp = 1015, minimum = 1015)
        d.ouvrirJouer()
        runCurrent()
        assertFalse(d.jouer.value.misAJour)
        assertEquals(1, transport.requetesVers(Route.SalonActuel).size)
    }

    @Test
    fun `version_trop_ancienne a l'ouverture - Mets a jour, sans message`() = runTest {
        refuserVersion(Route.SalonActuel)
        val d = deroulement()
        d.ouvrirJouer()
        runCurrent()
        assertTrue(d.jouer.value.misAJour)
        assertNull(d.jouer.value.message)
    }

    @Test
    fun `version_trop_ancienne en creant ou en rejoignant - Mets a jour`() = runTest {
        transport.repondre(Route.SalonActuel, 200, """{"salon":null}""")
        refuserVersion(Route.SalonCreer)
        refuserVersion(Route.SalonRejoindre)
        val d = deroulement()
        d.ouvrirJouer()
        runCurrent()
        d.creer()
        runCurrent()
        assertTrue(d.jouer.value.misAJour)
        assertNull(d.jouer.value.erreur)
        d.fermerJouer()
        d.ouvrirJouer()
        runCurrent()
        d.saisirCode("K7M4QX")
        d.rejoindre()
        runCurrent()
        assertTrue(d.jouer.value.misAJour)
        assertNull(d.jouer.value.erreur)
    }

    @Test
    fun `version_trop_ancienne pendant le salon - plus aucune interrogation, pas de Quitter`() = runTest {
        serveurDemarre()
        refuserVersion(Route.SalonQuestion)
        val d = deroulement()
        d.ouvrirJouer()
        avancer(10_000)
        assertEquals(SortieSalon.MiseAJour, sorties.last().second)
        assertNull(d.etat.value)
        assertTrue(d.jouer.value.misAJour)
        val avant = transport.requetes.size
        d.quitter()
        avancer(60_000)
        assertEquals(avant, transport.requetes.size)
        assertTrue(transport.requetesVers(Route.SalonQuitter).isEmpty())
    }

    @Test
    fun `version_trop_ancienne sur l'etat du salon ou la reponse - meme chose`() = runTest {
        serveurDemarre()
        refuserVersion(Route.SalonReponse)
        val d = deroulement()
        d.ouvrirJouer()
        avancer(5_000)
        d.choisir(1)
        avancer(1_000)
        assertEquals(SortieSalon.MiseAJour, sorties.last().second)
        assertNull(d.etat.value)
        val avant = transport.requetes.size
        avancer(60_000)
        assertEquals(avant, transport.requetes.size)
    }
}
