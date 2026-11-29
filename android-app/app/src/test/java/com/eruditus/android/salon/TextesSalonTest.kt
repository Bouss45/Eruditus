package com.eruditus.android.salon

import com.eruditus.android.R
import com.eruditus.android.TextesRessources
import com.eruditus.android.donnees.api.JoueurSalon
import com.eruditus.android.donnees.api.PlaceSalon
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Textes des salons (spec/ecrans.md § 18) tels que le téléphone les affiche et les lit, lus dans
 * `strings.xml` avec les pluriels d'Android : compteur de réponses, points au singulier et au
 * pluriel, rangs du serveur (« 1er », « 2e », ex æquo), phrases lues par TalkBack.
 */
class TextesSalonTest {

    private val t = TextesRessources()
    private val nb = "\u00a0"

    private fun joueur(repondu: Boolean?, parti: Boolean = false) = JoueurSalon("J", hote = false, moi = false, parti = parti, repondu = repondu)

    @Test
    fun `7 sur 12 ont repondu`() {
        assertEquals("7 sur 12 ont répondu", TextesSalon.ontRepondu(t, 7, 12))
        assertEquals("12 sur 12 ont répondu", TextesSalon.ontRepondu(t, 12, 12))
        assertEquals("2 sur 2 ont répondu", TextesSalon.ontRepondu(t, 2, 2))
    }

    @Test
    fun `aucun ou un seul a repondu, au singulier`() {
        assertEquals("0 sur 12 a répondu", TextesSalon.ontRepondu(t, 0, 12))
        assertEquals("1 sur 12 a répondu", TextesSalon.ontRepondu(t, 1, 12))
    }

    @Test
    fun `le compteur compte les joueurs restants, jamais les partis`() {
        val joueurs = listOf(joueur(true), joueur(false), joueur(true), joueur(true, parti = true), joueur(false, parti = true))
        assertEquals("2 sur 3 ont répondu", TextesSalon.reponses(t, joueurs))
    }

    @Test
    fun `pas de compteur hors de la question (repondu nul)`() {
        assertEquals(null, TextesSalon.reponses(t, listOf(joueur(null), joueur(null))))
        assertEquals(null, TextesSalon.reponses(t, emptyList()))
    }

    @Test
    fun `points au singulier et au pluriel, 0 au singulier`() {
        assertEquals("0${nb}point", TextesSalon.points(t, 0))
        assertEquals("1${nb}point", TextesSalon.points(t, 1))
        assertEquals("2${nb}points", TextesSalon.points(t, 2))
        assertEquals("3${nb}points", TextesSalon.points(t, 3))
        assertEquals("24${nb}points", TextesSalon.points(t, 24))
    }

    @Test
    fun `gain de la correction, le signe plus`() {
        assertEquals("+1${nb}point", TextesSalon.gain(t, 1))
        assertEquals("+3${nb}points", TextesSalon.gain(t, 3))
    }

    @Test
    fun `une ligne du classement - rang du serveur, pseudo, nombre et unite`() {
        val l = TextesSalon.ligne(t, PlaceSalon(1, "Hypatie", 24, 8, moi = false, parti = false))
        assertEquals("1er", l.rang)
        assertEquals("Hypatie", l.pseudo)
        assertEquals("24", l.nombre)
        assertEquals("${nb}points", l.unite)
        assertEquals(false, l.moi)
        assertEquals("${nb}point", TextesSalon.ligne(t, PlaceSalon(9, "A", 1, 1, false, false)).unite)
    }

    @Test
    fun `ex aequo - le serveur donne 1, 2, 2, 4 et l'app l'affiche tel quel`() {
        val places = listOf(
            PlaceSalon(1, "Hypatie", 24, 8, moi = false, parti = false),
            PlaceSalon(2, "Hibou_42", 21, 7, moi = true, parti = false),
            PlaceSalon(2, "LeBaronPerche", 21, 7, moi = false, parti = false),
            PlaceSalon(4, "MarieCurie", 19, 6, moi = false, parti = false),
        )
        assertEquals(listOf("1er", "2e", "2e", "4e"), places.map { TextesSalon.ligne(t, it).rang })
    }

    @Test
    fun `TalkBack lit chaque ligne d'un bloc, avec toi et parti`() {
        assertEquals("1er, Hypatie, 24${nb}points", TextesSalon.ligne(t, PlaceSalon(1, "Hypatie", 24, 8, false, false)).description)
        assertEquals("3e, Hibou_42, 1${nb}point, toi", TextesSalon.ligne(t, PlaceSalon(3, "Hibou_42", 1, 1, true, false)).description)
        assertEquals("4e, Albatros, 17${nb}points, parti", TextesSalon.ligne(t, PlaceSalon(4, "Albatros", 17, 5, false, true)).description)
        assertEquals("2e, Hibou_42, 5${nb}points, toi, parti", TextesSalon.ligne(t, PlaceSalon(2, "Hibou_42", 5, 2, true, true)).description)
    }

    @Test
    fun `mon rang lu apres la correction`() {
        assertEquals("Tu es 3e sur 12, 7${nb}points", TextesSalon.monRang(t, 3, 12, 7))
        assertEquals("Tu es 1er sur 2, 1${nb}point", TextesSalon.monRang(t, 1, 2, 1))
    }

    @Test
    fun `la suite, en secondes`() {
        assertEquals("Question suivante dans 8${nb}s", TextesSalon.suite(t, 8, derniere = false))
        assertEquals("Classement final dans 8${nb}s", TextesSalon.suite(t, 8, derniere = true))
        assertEquals("Question suivante dans 1${nb}s", TextesSalon.suite(t, 1, derniere = false))
    }

    @Test
    fun `secondes restantes, arrondies vers le haut, jamais negatives`() {
        assertEquals(8, ReglesSalon.secondes(8_000))
        assertEquals(8, ReglesSalon.secondes(7_001))
        assertEquals(9, ReglesSalon.secondes(8_001))
        assertEquals(1, ReglesSalon.secondes(1))
        assertEquals(0, ReglesSalon.secondes(0))
        assertEquals(0, ReglesSalon.secondes(-500))
    }

    @Test
    fun `joueurs, reglages et pied`() {
        assertEquals("Joueurs (3 sur 20)", TextesSalon.joueurs(t, 3, 20))
        assertEquals("Joueurs (1 sur 2)", TextesSalon.joueurs(t, 1, 2))
        assertEquals("10 questions · 20${nb}s par question", TextesSalon.reglages(t, 10, 20_000))
        assertEquals("1 question · 20${nb}s par question", TextesSalon.reglages(t, 1, 20_000))
        assertEquals("10 questions · 12 joueurs", TextesSalon.pied(t, 10, 12))
        assertEquals("1 question · 2 joueurs", TextesSalon.pied(t, 1, 2))
    }

    @Test
    fun `l'enjeu - les points de la question, sans niveau (D149)`() {
        assertEquals("3${nb}points", TextesSalon.enjeu(t, 3))
        assertEquals("1${nb}point", TextesSalon.enjeu(t, 1))
        assertEquals("Question 3 sur 10, 3${nb}points", TextesSalon.questionLue(t, 3, 10, 3))
    }

    @Test
    fun `textes fixes de la spec`() {
        assertEquals("Jouer à plusieurs", t.texte(R.string.salon_jouer_titre))
        assertEquals("Crée un salon et partage son code, ou entre le code qu’un ami t’a donné.", t.texte(R.string.salon_jouer_texte))
        assertEquals("Créer un salon", t.texte(R.string.salon_creer))
        assertEquals("Code du salon", t.texte(R.string.salon_champ_code))
        assertEquals("Rejoindre", t.texte(R.string.salon_rejoindre))
        assertEquals("Salon", t.texte(R.string.salon_attente_titre))
        assertEquals("Partage ce code à tes amis. Il ne marche que tant que le salon n’a pas démarré.", t.texte(R.string.salon_partage))
        assertEquals("Démarrer", t.texte(R.string.salon_demarrer))
        assertEquals("Il faut au moins 2 joueurs pour démarrer.", t.texte(R.string.salon_joueurs_insuffisants))
        assertEquals("En attente du lancement par Hibou_42…", t.texte(R.string.salon_attente_hote, "Hibou_42"))
        assertEquals("Hôte", t.texte(R.string.salon_hote))
        assertEquals("Toi", t.texte(R.string.salon_toi))
        assertEquals("Hôte · Toi", t.texte(R.string.salon_hote_toi))
        assertEquals("Quitter le salon\u202f?", t.texte(R.string.salon_quitter_titre))
        assertEquals("Le salon sera fermé pour tous les joueurs.", t.texte(R.string.salon_quitter_hote))
        assertEquals("Tu pourras le rejoindre avec le code tant qu’il n’a pas démarré.", t.texte(R.string.salon_quitter_invite))
        assertEquals("Rester", t.texte(R.string.salon_rester))
        assertEquals("Quitter", t.texte(R.string.salon_quitter))
        assertEquals("La partie commence", t.texte(R.string.salon_annonce))
        assertEquals("Réponse envoyée.", t.texte(R.string.salon_reponse_envoyee))
        assertEquals("Correction…", t.texte(R.string.salon_correction_en_cours))
        assertEquals("Sans réponse.", t.texte(R.string.salon_sans_reponse))
        assertEquals("Classement", t.texte(R.string.salon_classement))
        assertEquals("Quitter la partie\u202f?", t.texte(R.string.salon_partie_quitter_titre))
        assertEquals("Tu ne pourras plus revenir dans ce salon. Tes points restent au classement.", t.texte(R.string.salon_partie_quitter_texte))
        assertEquals("Connexion perdue. Reconnexion…", t.texte(R.string.salon_connexion_perdue))
        assertEquals("Classement final", t.texte(R.string.salon_final_titre))
        assertEquals("Retour à l’Accueil", t.texte(R.string.salon_final_accueil))
        assertEquals("Jouer à plusieurs", t.texte(R.string.accueil_jouer_a_plusieurs))
    }

    @Test
    fun `messages et erreurs de la spec`() {
        assertEquals("L’hôte a fermé le salon.", t.texte(R.string.erreur_salon_ferme))
        assertEquals("Ce salon a expiré.", t.texte(R.string.erreur_salon_expire))
        assertEquals("Ce salon n’est plus disponible.", t.texte(R.string.erreur_salon_introuvable))
        assertEquals("Ce code ne mène à aucun salon ouvert.", t.texte(R.string.erreur_code_invalide))
        assertEquals("Trop de codes essayés. Réessaie dans une heure.", t.texte(R.string.erreur_code_essais))
        assertEquals("Ce salon est complet.", t.texte(R.string.erreur_salon_complet))
        assertEquals("Pas assez de questions pour ce salon.", t.texte(R.string.erreur_salon_banque))
    }
}
