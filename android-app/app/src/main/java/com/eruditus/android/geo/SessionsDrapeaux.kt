package com.eruditus.android.geo

import com.eruditus.android.partie.ReglesPartie
import com.eruditus.android.ui.designsystem.components.EtatChoix
import kotlin.random.Random

/** Un continent de l'écran Géographie (D169) : [maitrises] drapeaux sur [total]. */
data class CompteContinent(val region: String, val maitrises: Int, val total: Int)

/** L'écran Géographie (D169) : le total sur 195, puis un compte par continent, dans l'ordre de D168. */
data class EtatGeographie(val maitrises: Int, val total: Int, val continents: List<CompteContinent>)

/**
 * Une session en cours (D170, spec/ecrans.md § 19.2) : la question [courante] (0 à 9) de
 * [questions] ; [choix] : la réponse donnée à la courante, null avant ; [bonnes] jusque-là.
 * [avant] : la progression au début de la session, pour les nouveaux maîtrisés (D174) ;
 * [progression] : celle d'après la dernière réponse, déjà écrite (D175).
 */
data class EtatSessionDrapeaux(
    val region: String,
    val questions: List<QuestionDrapeau>,
    val avant: Map<String, Progres>,
    val progression: Map<String, Progres> = avant,
    val courante: Int = 0,
    val choix: Int? = null,
    val bonnes: Int = 0,
) {
    val question: QuestionDrapeau get() = questions[courante]
    val numero: Int get() = courante + 1
    val total: Int get() = questions.size
    val derniere: Boolean get() = courante == questions.lastIndex
    val corrigee: Boolean get() = choix != null

    /** L'index du bon nom parmi les 4 choix. */
    val bonneReponse: Int get() = question.choix.indexOf(question.pays)
    val juste: Boolean get() = choix == bonneReponse

    /** Les 4 choix : neutres pendant la question ; à la correction, comme la Partie (vert, rouge, verrouillés). */
    val etatsChoix: List<EtatChoix>
        get() = choix?.let { ReglesPartie.etats(it, bonneReponse, juste) } ?: List(question.choix.size) { EtatChoix.Neutre }
}

/** La Fin de session (D174) : [bonnes] sur [total], [nouveaux] maîtrisés, et le compteur du continent après. */
data class FinSessionDrapeaux(
    val region: String,
    val bonnes: Int,
    val total: Int,
    val nouveaux: List<Pays>,
    val maitrises: Int,
    val totalContinent: Int,
)

/** Après « Drapeau suivant » : la question suivante ; après « Voir le bilan » : la Fin de session. */
sealed interface SuiteSession {
    data class Question(val etat: EtatSessionDrapeaux) : SuiteSession
    data class Fin(val fin: FinSessionDrapeaux) : SuiteSession
}

/**
 * Le mode Géographie, sans serveur ni réseau (D166) : compteurs relus dans [fichier] à chaque
 * arrivée sur l'écran, sessions tirées par [ReglesDrapeaux], chaque réponse vérifiée ici et écrite
 * aussitôt (D175). L'heure et le hasard sont donnés, pour que les tests les fixent.
 */
class SessionsDrapeaux(
    private val pays: List<Pays>,
    private val fichier: FichierGeoDrapeaux,
    private val horloge: () -> Long,
    private val hasard: Random,
) {
    fun geographie(): EtatGeographie {
        val progression = fichier.lire()
        return EtatGeographie(
            maitrises = ReglesDrapeaux.maitrises(pays, progression),
            total = pays.size,
            continents = REGIONS.map { region ->
                val continent = pays.filter { it.region == region }
                CompteContinent(region, ReglesDrapeaux.maitrises(continent, progression), continent.size)
            },
        )
    }

    /** Une session de [region], tirée sur la progression du fichier (D173). */
    fun commencer(region: String): EtatSessionDrapeaux {
        val progression = fichier.lire()
        return EtatSessionDrapeaux(region, ReglesDrapeaux.session(pays, region, progression, hasard), progression)
    }

    /** Le choix [index] : vérifié ici, la progression écrite (D175). Un seul appui compte par drapeau. */
    fun repondre(etat: EtatSessionDrapeaux, index: Int): EtatSessionDrapeaux {
        if (etat.corrigee || index !in etat.question.choix.indices) return etat
        val juste = index == etat.bonneReponse
        val code = etat.question.pays.code
        val progression = etat.progression + (code to ReglesDrapeaux.repondre(etat.progression[code], juste, horloge()))
        fichier.ecrire(progression)
        return etat.copy(progression = progression, choix = index, bonnes = etat.bonnes + if (juste) 1 else 0)
    }

    /** « Drapeau suivant », ou « Voir le bilan » après le dernier ; sans effet avant la réponse. */
    fun continuer(etat: EtatSessionDrapeaux): SuiteSession {
        if (!etat.corrigee) return SuiteSession.Question(etat)
        if (!etat.derniere) return SuiteSession.Question(etat.copy(courante = etat.courante + 1, choix = null))
        val continent = pays.filter { it.region == etat.region }
        return SuiteSession.Fin(
            FinSessionDrapeaux(
                region = etat.region,
                bonnes = etat.bonnes,
                total = etat.total,
                nouveaux = ReglesDrapeaux.nouveauxMaitrises(etat.questions.map { it.pays }, etat.avant, etat.progression),
                maitrises = ReglesDrapeaux.maitrises(continent, etat.progression),
                totalContinent = continent.size,
            ),
        )
    }

    companion object {
        /** Les 5 continents, dans l'ordre de l'écran (D168). */
        val REGIONS = listOf("afrique", "ameriques", "asie", "europe", "oceanie")
    }
}
