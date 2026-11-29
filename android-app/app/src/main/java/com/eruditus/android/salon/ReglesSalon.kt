package com.eruditus.android.salon

import com.eruditus.android.compte.TexteErreur
import com.eruditus.android.donnees.api.EtapeSalon
import com.eruditus.android.donnees.api.EtatSalon
import com.eruditus.android.donnees.api.HoraireSalon
import com.eruditus.android.donnees.api.NomEtape
import com.eruditus.android.donnees.api.Salon
import kotlin.random.Random

/**
 * Règles de l'app pendant un salon (spec/ecrans.md § 18, D140, D141) : l'étape se calcule à partir
 * de l'horaire du serveur, sans minuterie côté serveur ; les demandes de la question et de la
 * correction sont décalées de 0 à 250 ms pour ne pas arriver ensemble.
 */
object ReglesSalon {
    /** Décalage tiré avant de demander la question ou la correction (§ 18.4). */
    const val DECALAGE_MAX_MS = 250L

    /** Nouvel essai d'une requête en échec, et état du salon demandé en attente et pendant la question. */
    const val RELANCE_MS = 2_000L

    /** Sans succès pendant ce temps : « Pas de connexion ». */
    const val COUPURE_MS = 30_000L

    fun decalage(aleatoire: Random): Long = aleatoire.nextLong(0, DECALAGE_MAX_MS + 1)

    /**
     * L'étape à [heureServeur] (spec/serveur.md § 5.7) : t0 = `demarreLe` + annonce ; pas = D + marge
     * + correction ; avant t0, l'annonce ; sinon k = ⌊(t − t0) / pas⌋ + 1, r = (t − t0) mod pas : la
     * question k si r < D, sa marge si r < D + marge, sa correction sinon ; k > n : la fin.
     * [EtapeSalon.fin] d'une question est la fin du chrono, sans la marge.
     */
    fun etape(horaire: HoraireSalon, nombreQuestions: Int, heureServeur: Long): EtapeSalon {
        val demarre = horaire.demarreLe ?: return EtapeSalon(NomEtape.Attente, null, null, null)
        val t0 = demarre + horaire.annonceMs
        if (heureServeur < t0) return EtapeSalon(NomEtape.Annonce, null, demarre, t0)
        val pas = horaire.questionMs + horaire.margeMs + horaire.correctionMs
        val k = (heureServeur - t0) / pas + 1
        val debut = t0 + (k - 1) * pas
        if (k > nombreQuestions) return EtapeSalon(NomEtape.Fin, null, t0 + nombreQuestions * pas, null)
        val numero = k.toInt()
        val finQuestion = debut + horaire.questionMs
        val finMarge = finQuestion + horaire.margeMs
        return when {
            heureServeur < finQuestion -> EtapeSalon(NomEtape.Question, numero, debut, finQuestion)
            heureServeur < finMarge -> EtapeSalon(NomEtape.Marge, numero, finQuestion, finMarge)
            else -> EtapeSalon(NomEtape.Correction, numero, finMarge, debut + pas)
        }
    }

    /** Longueur d'un code de salon (spec/regles.md § 11.2). */
    const val CODE = 6

    /** Le code tel qu'on le saisit : majuscules, sans espace ni tiret, 6 caractères au plus. */
    fun normaliserCode(saisie: String): String = saisie.filter { it.isLetterOrDigit() }.uppercase().take(CODE)

    /** Secondes à afficher pour [restantMs] : arrondies vers le haut, jamais négatives (« dans 8 s »). */
    fun secondes(restantMs: Long): Int = if (restantMs <= 0) 0 else ((restantMs + 999) / 1_000).toInt()
}

/** Où va l'app d'après un salon (spec/ecrans.md § 18.2). */
sealed interface OuSalon {
    data object Attente : OuSalon
    data object Direct : OuSalon

    /** Retour à l'Accueil, avec ce message info en haut. */
    data class Accueil(val texte: TexteErreur) : OuSalon
}

object AiguillageSalon {
    /**
     * L'`etat` est lu **avant** `etape` : un salon fermé ou expiré garde `etape` = `attente`, et
     * seul son état dit qu'il faut retourner à l'Accueil ; démarré ou fini, le salon en direct suit
     * ensuite son étape.
     */
    fun ou(salon: Salon): OuSalon = when (salon.etat) {
        EtatSalon.Ferme -> OuSalon.Accueil(TexteErreur.SalonFerme)
        EtatSalon.Expire -> OuSalon.Accueil(TexteErreur.SalonExpire)
        EtatSalon.Attente -> OuSalon.Attente
        EtatSalon.Demarre, EtatSalon.Fini -> OuSalon.Direct
    }
}

enum class SuiteEchec { Relancer, Abandonner }

/**
 * Les échecs successifs d'une requête pendant le salon (§ 18.4) : un nouvel essai toutes les 2 s
 * sous « Connexion perdue. Reconnexion… », puis « Pas de connexion » quand [ReglesSalon.COUPURE_MS]
 * se sont écoulées depuis le premier échec sans aucun succès.
 */
class SuiviConnexion {
    private var premierEchec: Long? = null

    /** Un échec est en cours : le message « Connexion perdue. » s'affiche. */
    val perdue: Boolean get() = premierEchec != null

    fun echec(maintenantMs: Long): SuiteEchec {
        val debut = premierEchec ?: maintenantMs.also { premierEchec = it }
        return if (maintenantMs - debut >= ReglesSalon.COUPURE_MS) SuiteEchec.Abandonner else SuiteEchec.Relancer
    }

    fun succes() {
        premierEchec = null
    }
}
