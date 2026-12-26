package com.eruditus.android.ui.app

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.LifecycleStartEffect
import com.eruditus.android.BuildConfig
import com.eruditus.android.partie.EtatPartie
import com.eruditus.android.partie.Phase
import com.eruditus.android.salon.SalonEnCours
import com.eruditus.android.ui.designsystem.theme.Eruditus
import com.eruditus.android.ui.designsystem.theme.MouvementEruditus
import com.eruditus.android.ui.ecrans.EcranAccueil
import com.eruditus.android.ui.ecrans.EcranAvis
import com.eruditus.android.ui.ecrans.EcranBienvenue
import com.eruditus.android.ui.ecrans.EcranClassement
import com.eruditus.android.ui.ecrans.EcranClassementFinal
import com.eruditus.android.ui.ecrans.EcranJouerAPlusieurs
import com.eruditus.android.ui.ecrans.EcranSalleAttente
import com.eruditus.android.ui.ecrans.EcranSalonDirect
import com.eruditus.android.ui.ecrans.EcranDetailPartie
import com.eruditus.android.ui.ecrans.EcranHistorique
import com.eruditus.android.ui.ecrans.EcranCode
import com.eruditus.android.ui.ecrans.EcranChangementMotDePasse
import com.eruditus.android.ui.ecrans.EcranChangementPseudo
import com.eruditus.android.ui.ecrans.EcranParametres
import com.eruditus.android.ui.ecrans.EcranConnexion
import com.eruditus.android.ui.ecrans.EcranCreation
import com.eruditus.android.ui.ecrans.EcranMiseAJour
import com.eruditus.android.ui.ecrans.EcranPartie
import com.eruditus.android.ui.ecrans.EcranPasDeConnexion
import com.eruditus.android.ui.ecrans.EcranRecuperation
import com.eruditus.android.ui.ecrans.EcranResultat
import com.eruditus.android.ui.ecrans.EcranFinSessionDrapeaux
import com.eruditus.android.ui.ecrans.EcranGeographie
import com.eruditus.android.ui.ecrans.EcranSessionDrapeaux

/**
 * L'app : l'écran du sommet de la pile de [modele] (D56), avec la transition `duree.ecran` (fondu
 * et 30 dp, vers la gauche en avançant, vers la droite en revenant ; DESIGN.md § 6). Le retour
 * système dépile, ou quitte l'app depuis un écran racine (Bienvenue, Accueil, Pas de connexion,
 * Mise à jour) ; sur le code de récupération et sur la Partie, il ouvre la boîte de confirmation.
 *
 * Premier plan et arrière-plan de l'activité sont transmis à la partie : aucun envoi automatique en
 * arrière-plan, question redemandée au retour ou à la recréation de l'écran (D66). Le premier plan
 * recharge aussi le Classement s'il est ouvert (D73).
 */
@Composable
fun AppEruditus(modele: ModeleApp) {
    val contexte = LocalContext.current
    val mouvement = Eruditus.mouvement
    val decalage = with(LocalDensity.current) { MouvementEruditus.ECRAN_DECALAGE.roundToPx() }
    val creationPartie by modele.partie.creation.collectAsState()

    BackHandler(enabled = modele.retourIntercepte) { modele.retour() }
    LifecycleStartEffect(modele) {
        modele.partie.auPremierPlan()
        modele.classement.auPremierPlan()
        modele.salon.auPremierPlan()
        onStopOrDispose {
            modele.partie.enArrierePlan()
            modele.salon.enArrierePlan()
        }
    }

    AnimatedContent(
        targetState = modele.pile.lastOrNull() ?: Destination.Demarrage,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            val sens = if (modele.avant) 1 else -1
            (fadeIn(mouvement.ecranEntree()) + slideInHorizontally(mouvement.ecranEntree()) { sens * decalage }) togetherWith
                fadeOut(mouvement.ecranSortie())
        },
        label = "ecran",
    ) { destination ->
        when (destination) {
            // Caché par l'écran de lancement d'Android (DESIGN.md § 10) le temps de l'aiguillage.
            Destination.Demarrage -> Box(Modifier.fillMaxSize().background(Eruditus.couleurs.fond))

            is Destination.Bienvenue -> EcranBienvenue(
                arrivee = destination.arrivee,
                onCreer = modele::ouvrirCreation,
                onConnecter = modele::ouvrirConnexion,
            )

            Destination.Creation -> EcranCreation(
                etat = modele.creation,
                onPseudo = modele::saisirCreationPseudo,
                onMotDePasse = modele::saisirCreationMotDePasse,
                onEnvoyer = modele::creerCompte,
                onRetour = modele::retour,
            )

            Destination.Code -> modele.code?.let { etat ->
                EcranCode(
                    etat = etat,
                    onCopier = { modele.codeCopie(copierCode(contexte, etat.code)) },
                    onNote = modele::codeNote,
                    onFermerConfirmation = modele::fermerConfirmationCode,
                )
            }

            Destination.Connexion -> EcranConnexion(
                etat = modele.connexion,
                onPseudo = modele::saisirConnexionPseudo,
                onMotDePasse = modele::saisirConnexionMotDePasse,
                onEnvoyer = modele::connecter,
                onOubli = modele::ouvrirRecuperation,
                onRetour = modele::retour,
            )

            Destination.Recuperation -> EcranRecuperation(
                etat = modele.recuperation,
                onPseudo = modele::saisirRecuperationPseudo,
                onCode = modele::saisirRecuperationCode,
                onMotDePasse = modele::saisirRecuperationMotDePasse,
                onEnvoyer = modele::recuperer,
                onRetour = modele::retour,
            )

            Destination.Accueil -> {
                // Rechargé à chaque arrivée sur l'Accueil (spec/ecrans.md § 8).
                LaunchedEffect(Unit) { modele.chargerAccueil() }
                EcranAccueil(
                    etat = modele.accueil,
                    pseudo = modele.pseudo,
                    version = BuildConfig.VERSION_NAME,
                    onClassement = modele::ouvrirClassement,
                    onHistorique = modele::ouvrirHistorique,
                    onParametres = modele::ouvrirParametres,
                    onJouer = modele::jouer,
                    onJouerAPlusieurs = modele::jouerAPlusieurs,
                    creation = creationPartie,
                    onPlusTard = modele::plusTard,
                    onTelecharger = { ouvrirMiseAJour(contexte, modele.accueil.annonce) },
                    onGeographie = modele::ouvrirGeographie,
                )
            }

            Destination.Partie -> {
                val etat by modele.partie.etat.collectAsState()
                // La partie quittée reste affichée le temps de la transition de sortie.
                dernierNonNul(etat)?.let { partie ->
                    EcranPartie(
                        etat = partie,
                        restantMs = restantAChaqueImage(partie),
                        abandon = modele.abandon,
                        onChoix = modele.partie::choisir,
                        onBouton = modele.partie::continuer,
                        onFermer = modele::retour,
                        onContinuer = modele::continuerPartie,
                        onAbandonner = modele::abandonner,
                        onSignaler = modele.partie::ouvrirSignalement,
                        onFermerSignalement = modele.partie::fermerSignalement,
                        onMotif = modele.partie::choisirMotif,
                        onCommentaire = modele.partie::saisirCommentaire,
                        onEnvoyerSignalement = modele.partie::signaler,
                    )
                }
            }

            Destination.JouerAPlusieurs -> {
                val etat by modele.salon.jouer.collectAsState()
                EcranJouerAPlusieurs(
                    etat = etat,
                    onCode = modele.salon::saisirCode,
                    onRejoindre = modele.salon::rejoindre,
                    onCreer = modele.salon::creer,
                    onMettreAJour = { modele.ouvrirMiseAJour { ouvrirMiseAJour(contexte, it) } },
                    onRetour = modele::retour,
                )
            }

            Destination.SalleAttente -> {
                val etat by modele.salon.etat.collectAsState()
                // Le salon quitté ou démarré reste affiché le temps de la transition de sortie.
                dernierNonNul(etat)?.let { salon ->
                    EcranSalleAttente(
                        e = salon,
                        quitter = modele.quitterSalon,
                        copie = modele.salonCopie,
                        onCopier = { modele.salonCodeCopie(copierCode(contexte, salon.salon.code.orEmpty())) },
                        onDemarrer = modele.salon::demarrer,
                        onFermer = modele::retour,
                        onRester = modele::resterSalon,
                        onQuitter = modele::quitterLeSalon,
                    )
                }
            }

            Destination.SalonDirect -> {
                val etat by modele.salon.etat.collectAsState()
                dernierNonNul(etat)?.let { salon ->
                    EcranSalonDirect(
                        e = salon,
                        maintenant = horlogeDuSalon(salon),
                        quitter = modele.quitterSalon,
                        onChoix = modele.salon::choisir,
                        onFermer = modele::retour,
                        onRester = modele::resterSalon,
                        onQuitter = modele::quitterLeSalon,
                    )
                }
            }

            Destination.ClassementFinal -> {
                val etat by modele.salon.etat.collectAsState()
                dernierNonNul(etat)?.let { salon -> EcranClassementFinal(salon, onAccueil = modele::retour) }
            }

            Destination.Resultat -> dernierNonNul(modele.resultat)?.let { etat ->
                EcranResultat(etat, chargement = creationPartie, onRejouer = modele::rejouer, onAccueil = modele::retour)
            }

            Destination.Classement -> {
                val etat by modele.classement.etat.collectAsState()
                // Le Classement quitté est oublié aussitôt (D73) : il garde son contenu pendant sa sortie.
                dernierNonNul(etat.takeIf { modele.pile.lastOrNull() == Destination.Classement })?.let { classement ->
                    EcranClassement(classement, onRetour = modele::retour, onTirage = modele.classement::tirer)
                }
            }

            Destination.Historique -> {
                val etat by modele.historique.etat.collectAsState()
                // L'Historique reste en mémoire sous le détail ; quitté, il est oublié et garde son contenu pendant sa sortie.
                dernierNonNul(etat.takeIf { Destination.Historique in modele.pile })?.let { historique ->
                    EcranHistorique(
                        historique,
                        onRetour = modele::retour,
                        onTirage = modele.historique::tirer,
                        onPartie = modele::ouvrirDetail,
                        onVoirPlus = modele.historique::voirPlus,
                    )
                }
            }

            is Destination.DetailPartie -> {
                val etat by modele.detailPartie.etat.collectAsState()
                dernierNonNul(etat.takeIf { modele.pile.lastOrNull() is Destination.DetailPartie })?.let { detail ->
                    EcranDetailPartie(detail, onRetour = modele::retour, onTirage = modele.detailPartie::tirer)
                }
            }

            Destination.Parametres -> EcranParametres(
                etat = modele.parametres,
                pseudo = modele.pseudo,
                version = BuildConfig.VERSION_NAME,
                theme = modele.theme,
                onRetour = modele::retour,
                onChangerPseudo = modele::ouvrirChangementPseudo,
                onChangerMotDePasse = modele::ouvrirChangementMotDePasse,
                onTheme = modele::choisirTheme,
                onAvis = modele::ouvrirAvis,
                onOuvrir = modele::ouvrirBoite,
                onFermer = modele::fermerBoite,
                onDeconnecter = modele::deconnecter,
                onMotDePasse = modele::saisirMotDePasseSuppression,
                onSupprimer = modele::supprimer,
            )

            Destination.ChangementPseudo -> EcranChangementPseudo(
                etat = modele.changementPseudo,
                onPseudo = modele::saisirNouveauPseudo,
                onEnvoyer = modele::changerPseudo,
                onRetour = modele::retour,
            )

            Destination.ChangementMotDePasse -> EcranChangementMotDePasse(
                etat = modele.changementMotDePasse,
                onActuel = modele::saisirMotDePasseActuel,
                onNouveau = modele::saisirNouveauMotDePasse,
                onEnvoyer = modele::changerMotDePasse,
                onRetour = modele::retour,
            )

            Destination.Avis -> EcranAvis(
                etat = modele.avis,
                onTexte = modele::saisirAvis,
                onEnvoyer = modele::envoyerAvis,
                onRetour = modele::retour,
                onContinuer = modele::continuerAvis,
                onAbandonner = modele::abandonnerAvis,
            )

            is Destination.PasDeConnexion -> EcranPasDeConnexion(
                serveur = destination.serveur,
                enCours = modele.aiguillageEnCours,
                onReessayer = modele::aiguiller,
            )

            Destination.Geographie -> {
                // Relue à chaque arrivée, retour d'une session compris (spec/ecrans.md § 19.1).
                val etat = remember { modele.lireGeographie() }
                EcranGeographie(etat, onRetour = modele::retour, onContinent = modele::commencerDrapeaux)
            }

            Destination.SessionDrapeaux -> dernierNonNul(modele.sessionDrapeaux)?.let { etat ->
                EcranSessionDrapeaux(etat, onChoix = modele::repondreDrapeau, onBouton = modele::continuerDrapeaux, onFermer = modele::retour)
            }

            Destination.FinSessionDrapeaux -> dernierNonNul(modele.finDrapeaux)?.let { fin ->
                EcranFinSessionDrapeaux(fin, onRejouer = modele::rejouerDrapeaux, onContinents = modele::retour)
            }

            Destination.MiseAJour -> EcranMiseAJour(onMettreAJour = { modele.ouvrirMiseAJour { ouvrirMiseAJour(contexte, it) } })
        }
    }
}

/**
 * Temps restant du chrono, recalculé à chaque image tant qu'il décompte, sur l'horloge monotone de
 * la partie : il part du `restantMs` du serveur, jamais de 20 s fixes (D66).
 */
@Composable
private fun restantAChaqueImage(partie: EtatPartie): Long {
    val decompte = partie.phase == Phase.Attente
    val image by produceState(0L, decompte, partie.finMs) {
        if (decompte) while (true) withFrameMillis { value = it }
    }
    return image.let { partie.restantMs(SystemClock.elapsedRealtime()) }
}

/**
 * L'horloge monotone du salon en direct, relue à chaque image pendant la question (chrono) et cinq fois
 * par seconde sinon (le compte de l'annonce, « Question suivante dans 8 s ») : la question d'abord,
 * jamais l'heure du téléphone (D141).
 */
@Composable
private fun horlogeDuSalon(salon: SalonEnCours): Long {
    val chrono = salon.question != null && salon.correction == null
    val image by produceState(SystemClock.elapsedRealtime(), chrono) {
        while (true) {
            if (chrono) withFrameMillis { value = SystemClock.elapsedRealtime() } else {
                value = SystemClock.elapsedRealtime()
                delay(PAS_HORLOGE_MS)
            }
        }
    }
    return image.let { SystemClock.elapsedRealtime() }
}

private const val PAS_HORLOGE_MS = 200L

private class Dernier<T : Any>(var valeur: T? = null)

/** La dernière valeur non nulle : l'écran quitté garde son contenu pendant sa sortie. */
@Composable
private fun <T : Any> dernierNonNul(valeur: T?): T? {
    val dernier = remember { Dernier<T>() }
    if (valeur != null) dernier.valeur = valeur
    return dernier.valeur
}
