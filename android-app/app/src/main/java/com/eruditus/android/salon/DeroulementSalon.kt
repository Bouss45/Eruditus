package com.eruditus.android.salon

import com.eruditus.android.compte.Affichage
import com.eruditus.android.compte.EcranErreur
import com.eruditus.android.compte.TexteErreur
import com.eruditus.android.compte.affichage
import com.eruditus.android.donnees.api.ClientApi
import com.eruditus.android.donnees.api.CorrectionSalon
import com.eruditus.android.donnees.api.ErreurApi
import com.eruditus.android.donnees.api.EtapeSalon
import com.eruditus.android.donnees.api.NomEtape
import com.eruditus.android.donnees.api.QuestionSalon
import com.eruditus.android.donnees.api.Resultat
import com.eruditus.android.donnees.api.Salon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

/** Le choix du joueur à la question en cours. */
sealed interface ReponseSalon {
    data object Aucune : ReponseSalon

    /** [choix] est parti : état Envoi du choix, les autres verrouillés. */
    data class Envoi(val choix: Int) : ReponseSalon

    /** « Réponse envoyée. » : tous les choix verrouillés. */
    data object Envoyee : ReponseSalon

    /** Trop tard : le serveur n'a rien reçu ; la question compte sans réponse. */
    data object Perdue : ReponseSalon
}

/**
 * Le salon en cours, en mémoire seulement (D158). Les instants `…Ms` sont ceux de l'horloge
 * monotone (D141) : [finEtapeMs] la fin de l'étape [etape], [finQuestionMs] celle du chrono de
 * [question]. [correction] est celle de [question] ; [perdue] : « Connexion perdue. Reconnexion… ».
 */
data class SalonEnCours(
    val salon: Salon,
    val etape: EtapeSalon,
    val finEtapeMs: Long? = null,
    val question: QuestionSalon? = null,
    val finQuestionMs: Long? = null,
    val reponse: ReponseSalon = ReponseSalon.Aucune,
    val correction: CorrectionSalon? = null,
    val perdue: Boolean = false,
    val demarrage: Boolean = false,
    val erreur: TexteErreur? = null,
)

/**
 * Jouer à plusieurs : [ouverture] cherche un salon vivant ; [erreur] sous le champ, [message] en haut ;
 * [misAJour] : l'app est sous le minimum des salons, état « Mets à jour » (D163).
 */
data class EtatJouer(
    val code: String = "",
    val ouverture: Boolean = true,
    val creation: Boolean = false,
    val rejoint: Boolean = false,
    val misAJour: Boolean = false,
    val erreur: TexteErreur? = null,
    val message: TexteErreur? = null,
) {
    val envoi: Boolean get() = creation || rejoint
    val rejoindreActif: Boolean get() = !ouverture && !misAJour && !envoi && code.length == ReglesSalon.CODE

    /** Le code est secret : jamais dans `toString`. */
    override fun toString() = "EtatJouer(ouverture=$ouverture, creation=$creation, rejoint=$rejoint)"
}

/** Ce que le salon demande à l'app hors de son écran (spec/ecrans.md § 18). */
sealed interface SortieSalon {
    /** La Salle d'attente remplace l'écran du sommet. */
    data object Attente : SortieSalon

    /** Le Salon en direct remplace la Salle d'attente. */
    data object Direct : SortieSalon

    /** Le Classement final remplace le Salon. */
    data object Final : SortieSalon

    /** Retour à l'Accueil, avec ce message info en haut ou sans. */
    data class Accueil(val message: TexteErreur?) : SortieSalon
    data class PasDeConnexion(val serveur: Boolean) : SortieSalon
    data object SessionExpiree : SortieSalon

    /** `version_trop_ancienne` : Jouer à plusieurs, état « Mets à jour » (D163). */
    data object MiseAJour : SortieSalon
}

/**
 * Déroulement d'un salon dans l'app (spec/ecrans.md § 18, D140, D141), en temps réel du serveur :
 * le serveur fixe l'horaire au démarrage, l'app l'interroge (D140) ; elle demande la question à son
 * début et la correction à la fin de sa marge, chaque fois après un décalage de 0 à 250 ms, et
 * l'état du salon toutes les 2 s en attente et pendant la question. Rien n'est envoyé au serveur
 * que des choix. Rien n'est stocké (D158). Requête en échec : « Connexion perdue. Reconnexion… »,
 * nouvel essai toutes les 2 s, « Pas de connexion » après 30 s ; en arrière-plan : aucune requête.
 *
 * Sous [versionMinimaleSalons], ou à la première route de salon qui répond `version_trop_ancienne`,
 * plus aucune requête ne part : état « Mets à jour » (D163).
 *
 * [horloge] : horloge monotone en ms (`elapsedRealtime`) ; [aleatoire] : le décalage des demandes ;
 * [portee] : celle du modèle de l'app ; [sortir] : la navigation. Vérifié par `DeroulementSalonTest`.
 */
class DeroulementSalon(
    private val api: ClientApi,
    private val versionApp: Int,
    private val versionMinimaleSalons: () -> Int,
    private val effacerSession: suspend () -> Unit,
    private val horloge: () -> Long,
    private val portee: CoroutineScope,
    private val aleatoire: Random,
    private val sortir: (SortieSalon) -> Unit,
) {
    private val _etat = MutableStateFlow<SalonEnCours?>(null)
    val etat: StateFlow<SalonEnCours?> = _etat.asStateFlow()

    private val _jouer = MutableStateFlow(EtatJouer())
    val jouer: StateFlow<EtatJouer> = _jouer.asStateFlow()

    private val calage = CalageHorloge()
    private val suivi = SuiviConnexion()
    private var travaux = SupervisorJob(portee.coroutineContext[Job])
    private var boucle: Job? = null
    private var premierPlan = true
    private var destination: OuSalon? = null
    private var decalageTire: Triple<NomEtape, Int, Long>? = null
    private var dernierSondage = 0L

    // Jouer à plusieurs -------------------------------------------------------------------------

    /** L'ouverture de Jouer à plusieurs : un salon vivant ramène à sa salle d'attente ou à son direct (D158). */
    fun ouvrirJouer() {
        fermer()
        if (versionApp < versionMinimaleSalons()) {
            _jouer.value = EtatJouer(ouverture = false, misAJour = true)
            return
        }
        _jouer.value = EtatJouer()
        lancer {
            val envoi = horloge()
            val r = api.salonActuel()
            if (r is Resultat.Ok) {
                val salon = r.valeur
                if (salon == null) _jouer.update { it.copy(ouverture = false) } else adopterJouer(salon, envoi)
            } else {
                echecJouer((r as Resultat.Echec).erreur) { it.copy(ouverture = false) }
            }
        }
    }

    fun saisirCode(saisie: String) = _jouer.update { if (it.envoi) it else it.copy(code = ReglesSalon.normaliserCode(saisie), erreur = null) }

    fun creer() {
        if (_jouer.value.ouverture || _jouer.value.envoi || _jouer.value.misAJour) return
        _jouer.update { it.copy(creation = true, erreur = null, message = null) }
        lancer {
            val envoi = horloge()
            when (val r = api.creerSalon()) {
                is Resultat.Ok -> adopterJouer(r.valeur, envoi)
                is Resultat.Echec -> echecJouer(r.erreur) { it.copy(creation = false) }
            }
        }
    }

    fun rejoindre() {
        val j = _jouer.value
        if (!j.rejoindreActif) return
        _jouer.value = j.copy(rejoint = true, erreur = null, message = null)
        lancer {
            val envoi = horloge()
            when (val r = api.rejoindreSalon(j.code)) {
                is Resultat.Ok -> adopterJouer(r.valeur, envoi)
                is Resultat.Echec -> echecJouer(r.erreur) { it.copy(rejoint = false) }
            }
        }
    }

    /** Quitte Jouer à plusieurs : la saisie est oubliée. */
    fun fermerJouer() {
        fermer()
        _jouer.value = EtatJouer()
    }

    private fun adopterJouer(salon: Salon, envoi: Long) {
        calage.mesurer(envoi, horloge(), salon.maintenant)
        _jouer.value = EtatJouer(ouverture = false)
        if (ouvrir(salon)) demarrerBoucle(avecEtat = false)
    }

    private suspend fun echecJouer(erreur: ErreurApi, apres: (EtatJouer) -> EtatJouer) {
        if (versionTropAncienne(erreur)) return misAJour()
        when (val a = affichage(erreur, EcranErreur.Salon)) {
            Affichage.SessionExpiree -> {
                effacerSession()
                sortir(SortieSalon.SessionExpiree)
            }
            is Affichage.PasDeConnexion -> sortir(SortieSalon.PasDeConnexion(a.serveur))
            is Affichage.SousCode -> _jouer.update { apres(it).copy(erreur = a.texte) }
            is Affichage.EnHaut -> _jouer.update { apres(it).copy(message = a.texte) }
            is Affichage.VersAccueilSalon -> _jouer.update { apres(it).copy(message = a.texte) }
            else -> _jouer.update { apres(it).copy(message = TexteErreur.Generique) }
        }
    }

    private fun versionTropAncienne(erreur: ErreurApi) = erreur is ErreurApi.Refus && erreur.code == "version_trop_ancienne"

    /** D163 : le salon n'est plus interrogé, rien n'est envoyé (« Quitter » serait refusé). */
    private fun misAJour() {
        fermer()
        _jouer.value = EtatJouer(ouverture = false, misAJour = true)
        sortir(SortieSalon.MiseAJour)
    }

    // Salle d'attente et salon en direct ---------------------------------------------------------

    /** « Démarrer » (l'hôte) : le serveur tire les questions et fixe l'horaire. */
    fun demarrer() {
        val e = _etat.value ?: return
        if (!e.salon.estHote || e.demarrage || e.salon.horaire.demarreLe != null) return
        _etat.value = e.copy(demarrage = true, erreur = null)
        lancer {
            val r = appel({ it.maintenant }) { api.demarrerSalon(e.salon.id) }
            _etat.update { it?.copy(demarrage = false) }
            when (r) {
                is Issue.Ok -> {
                    adopter(r.valeur)
                    if (_etat.value != null) demarrerBoucle(avecEtat = false) // l'horaire est fixé : la boucle n'attend pas ses 2 s
                }
                is Issue.Refus -> when (r.code) {
                    "joueurs_insuffisants" -> _etat.update { it?.copy(erreur = TexteErreur.SalonJoueurs) }
                    "banque_insuffisante" -> _etat.update { it?.copy(erreur = TexteErreur.SalonBanque) }
                    else -> rafraichir() // salon_demarre, pas_hote : l'état du salon dit où l'on en est
                }
                Issue.Reessayer, Issue.Arret -> Unit
            }
        }
    }

    /** Toucher un choix : un seul envoi par question, tant que le chrono tourne ; rien n'est envoyé à 0. */
    fun choisir(index: Int) {
        val e = _etat.value ?: return
        val q = e.question ?: return
        val fin = e.finQuestionMs ?: return
        if (e.reponse != ReponseSalon.Aucune || e.correction != null || index !in 0..3 || horloge() >= fin) return
        _etat.value = e.copy(reponse = ReponseSalon.Envoi(index))
        lancer { envoyerReponse(e.salon, q, index) }
    }

    /** « Quitter » : retour à l'Accueil aussitôt ; le serveur est prévenu si le réseau le permet. */
    fun quitter() {
        val id = _etat.value?.salon?.id
        fermer()
        sortir(SortieSalon.Accueil(null))
        if (id != null) portee.launch { api.quitterSalon(id) }
    }

    /** Fin du Classement final : le salon n'est plus jamais rouvert. */
    fun terminer() = fermer()

    /** L'app passe en arrière-plan : plus aucune requête (§ 18.4). */
    fun enArrierePlan() {
        premierPlan = false
        travaux.cancel()
        travaux = SupervisorJob(portee.coroutineContext[Job])
        boucle = null
        _etat.update { e -> e?.copy(reponse = if (e.reponse is ReponseSalon.Envoi) ReponseSalon.Aucune else e.reponse, demarrage = false) }
    }

    /** Retour au premier plan : l'état du salon est redemandé, puis l'étape en cours reprend (§ 18.4). */
    fun auPremierPlan() {
        premierPlan = true
        if (_etat.value != null && boucle == null && destination != null) demarrerBoucle(avecEtat = true)
    }

    // ------------------------------------------------------------------------------------------

    /** Prend [salon] pour le salon en cours ; faux si l'état renvoie à l'Accueil. */
    private fun ouvrir(salon: Salon): Boolean {
        _etat.value = SalonEnCours(salon, salon.etape)
        dernierSondage = horloge()
        return aiguiller(salon)
    }

    private fun adopter(salon: Salon) {
        _etat.update { it?.copy(salon = salon) }
        aiguiller(salon)
    }

    /** L'état d'abord (spec/ecrans.md § 18.2) : fermé ou expiré, l'Accueil ; sinon l'écran qui convient. */
    private fun aiguiller(salon: Salon): Boolean {
        val ou = AiguillageSalon.ou(salon)
        if (ou is OuSalon.Accueil) {
            fermer()
            sortir(SortieSalon.Accueil(ou.texte))
            return false
        }
        if (ou != destination) {
            destination = ou
            sortir(if (ou == OuSalon.Direct) SortieSalon.Direct else SortieSalon.Attente)
        }
        return true
    }

    /** [avecEtat] : demander d'abord l'état du salon (retour au premier plan) ; sinon on vient de le recevoir. */
    private fun demarrerBoucle(avecEtat: Boolean) {
        boucle?.cancel()
        boucle = lancer { suivre(avecEtat) }
    }

    /** La boucle du salon : attend la prochaine heure de l'horaire, fait la demande qui s'y rattache. */
    private suspend fun suivre(avecEtat: Boolean) {
        while (avecEtat && !rafraichir()) {
            if (_etat.value == null) return // « Connexion perdue. » : rafraichir attend 2 s avant de réessayer
        }
        while (true) {
            val e = _etat.value ?: return
            val h = e.salon.horaire
            val etape = ReglesSalon.etape(h, e.salon.nombreQuestions, calage.heureServeur(horloge()))
            publier(etape)
            val k = etape.numero
            when (etape.nom) {
                NomEtape.Attente -> {
                    delay(ReglesSalon.RELANCE_MS)
                    if (!rafraichir() && _etat.value == null) return
                }
                NomEtape.Annonce -> dormirJusqua(instant(etape.fin))
                NomEtape.Question, NomEtape.Marge -> when {
                    etape.nom == NomEtape.Question && e.question?.numero != k -> {
                        dormirJusqua(instant(etape.debut) + decalage(NomEtape.Question, k!!))
                        demanderQuestion()
                    }
                    else -> sonder(instant(etape.fin))
                }
                NomEtape.Correction ->
                    if (e.correction?.numero != k) {
                        dormirJusqua(instant(etape.debut) + decalage(NomEtape.Correction, k!!))
                        demanderCorrection(k!!)
                    } else {
                        dormirJusqua(instant(etape.fin))
                    }
                NomEtape.Fin -> {
                    if (rafraichir()) {
                        sortir(SortieSalon.Final)
                        return
                    }
                    if (_etat.value == null) return
                }
            }
        }
    }

    /** Dort jusqu'à [fin], mais se réveille toutes les 2 s pour demander l'état du salon (« 7 sur 12 ont répondu »). */
    private suspend fun sonder(fin: Long) {
        val prochain = dernierSondage + ReglesSalon.RELANCE_MS
        val reveil = minOf(prochain, fin)
        dormirJusqua(reveil)
        if (horloge() >= prochain) rafraichir()
    }

    private fun instant(heureServeur: Long?): Long = calage.instant(heureServeur ?: 0)

    private suspend fun dormirJusqua(instantMs: Long) = delay((instantMs - horloge()).coerceAtLeast(0))

    /** Le décalage de la demande d'une étape : tiré une fois, gardé tant que l'on y reste. */
    private fun decalage(nom: NomEtape, numero: Int): Long {
        decalageTire?.takeIf { it.first == nom && it.second == numero }?.let { return it.third }
        return ReglesSalon.decalage(aleatoire).also { decalageTire = Triple(nom, numero, it) }
    }

    private fun publier(etape: EtapeSalon) {
        val fin = etape.fin?.let(calage::instant)
        _etat.update { e -> e?.takeIf { it.etape != etape || it.finEtapeMs != fin }?.copy(etape = etape, finEtapeMs = fin) ?: e }
    }

    /** `GET /salons/{id}` : met à jour les joueurs, le classement et le calage. Faux si rien n'a été lu. */
    private suspend fun rafraichir(): Boolean {
        val id = _etat.value?.salon?.id ?: return false
        return when (val r = appel({ it.maintenant }) { api.salon(id) }) {
            is Issue.Ok -> {
                dernierSondage = horloge()
                adopter(r.valeur)
                _etat.value != null
            }
            is Issue.Refus -> {
                echec(serveur = true)
                false
            }
            Issue.Reessayer, Issue.Arret -> false
        }
    }

    private suspend fun demanderQuestion() {
        val s = _etat.value?.salon ?: return
        when (val r = appel({ it.maintenant }) { api.questionSalon(s.id) }) {
            is Issue.Ok -> {
                val q = r.valeur
                dernierSondage = horloge()
                _etat.update {
                    it?.copy(question = q, finQuestionMs = calage.instant(q.fin), reponse = ReponseSalon.Aucune, correction = null)
                }
            }
            // etape_invalide, numero_invalide… : pas de texte, l'état du salon dit où l'on en est (§ 15).
            is Issue.Refus -> reprendreApresRefus()
            Issue.Reessayer, Issue.Arret -> Unit
        }
    }

    /** Refus d'étape : l'état du salon dit où l'on en est, puis un court répit avant de demander à nouveau. */
    private suspend fun reprendreApresRefus() {
        rafraichir()
        delay(REPRISE_REFUS_MS)
    }

    private suspend fun demanderCorrection(numero: Int) {
        val s = _etat.value?.salon ?: return
        when (val r = appel({ it.salon.maintenant }) { api.correctionSalon(s.id, numero) }) {
            is Issue.Ok -> {
                _etat.update { it?.copy(correction = r.valeur.correction) }
                adopter(r.valeur.salon)
            }
            is Issue.Refus -> reprendreApresRefus()
            Issue.Reessayer, Issue.Arret -> Unit
        }
    }

    /** Envoie le choix, avec de nouveaux essais toutes les 2 s tant que la marge de la question n'est pas finie. */
    private suspend fun envoyerReponse(salon: Salon, q: QuestionSalon, choix: Int) {
        val limite = calage.instant(q.fin + salon.horaire.margeMs)
        while (true) {
            when (val r = appel(null) { api.repondreSalon(salon.id, q.numero, choix) }) {
                is Issue.Ok -> return reponse(q, ReponseSalon.Envoyee)
                is Issue.Refus -> return reponse(q, if (r.code == "deja_repondu") ReponseSalon.Envoyee else ReponseSalon.Perdue)
                Issue.Arret -> return
                Issue.Reessayer -> if (horloge() >= limite) return reponse(q, ReponseSalon.Perdue)
            }
        }
    }

    private fun reponse(q: QuestionSalon, valeur: ReponseSalon) =
        _etat.update { if (it?.question?.numero == q.numero) it.copy(reponse = valeur) else it }

    // Les requêtes -----------------------------------------------------------------------------

    private sealed interface Issue<out T> {
        data class Ok<T>(val valeur: T) : Issue<T>

        /** Refus du serveur qui n'arrête pas le salon : [code] de `data.code`, ou nul. */
        data class Refus(val code: String?) : Issue<Nothing>

        /** Échec de réseau : « Connexion perdue. » affichée, 2 s attendues ; à l'appelant de réessayer. */
        data object Reessayer : Issue<Nothing>

        /** Salon quitté, session expirée ou pas de connexion : tout est dit, plus rien à faire. */
        data object Arret : Issue<Nothing>
    }

    /**
     * Une requête du salon. Réseau, 5xx et 429 : « Connexion perdue. » et deux secondes d'attente,
     * puis [Issue.Reessayer] ; trente secondes sans succès : « Pas de connexion ». 401 : session
     * expirée ; `salon_introuvable` : l'Accueil, avec son message ; les autres refus reviennent à
     * l'appelant. [maintenant] : l'heure du serveur que porte la réponse, pour caler l'horloge.
     */
    private suspend fun <T> appel(maintenant: ((T) -> Long)?, bloc: suspend () -> Resultat<T>): Issue<T> {
        val envoi = horloge()
        return when (val r = bloc()) {
            is Resultat.Ok -> {
                suivi.succes()
                _etat.update { it?.takeIf { e -> e.perdue }?.copy(perdue = false) ?: it }
                if (maintenant != null) calage.mesurer(envoi, horloge(), maintenant(r.valeur))
                Issue.Ok(r.valeur)
            }
            is Resultat.Echec -> when (val erreur = r.erreur) {
                ErreurApi.NonAutorise -> {
                    effacerSession()
                    fermer()
                    sortir(SortieSalon.SessionExpiree)
                    Issue.Arret
                }
                is ErreurApi.Refus ->
                    if (versionTropAncienne(erreur)) {
                        misAJour()
                        Issue.Arret
                    } else if (erreur.code == "salon_introuvable") {
                        fermer()
                        sortir(SortieSalon.Accueil(TexteErreur.SalonIntrouvable))
                        Issue.Arret
                    } else {
                        Issue.Refus(erreur.code)
                    }
                else -> echec(serveur = erreur != ErreurApi.Reseau)
            }
        }
    }

    /** Un échec de connexion : on réessaie dans 2 s, ou c'est « Pas de connexion » après 30 s. */
    private suspend fun echec(serveur: Boolean): Issue<Nothing> {
        if (suivi.echec(horloge()) == SuiteEchec.Abandonner) {
            fermer()
            sortir(SortieSalon.PasDeConnexion(serveur))
            return Issue.Arret
        }
        _etat.update { it?.copy(perdue = true) }
        delay(ReglesSalon.RELANCE_MS)
        return Issue.Reessayer
    }

    private fun lancer(bloc: suspend CoroutineScope.() -> Unit): Job = portee.launch(travaux, block = bloc)

    private fun fermer() {
        travaux.cancel()
        travaux = SupervisorJob(portee.coroutineContext[Job])
        boucle = null
        destination = null
        decalageTire = null
        suivi.succes()
        _etat.value = null
    }

    private companion object {
        /** Répit après un refus d'étape (horloge en avance de quelques ms) : pas de rafale de requêtes. */
        const val REPRISE_REFUS_MS = 100L
    }
}
