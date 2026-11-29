package com.eruditus.android.salon

import com.eruditus.android.donnees.api.CorrectionSalon
import com.eruditus.android.donnees.api.NomEtape
import com.eruditus.android.donnees.api.QuestionSalon
import com.eruditus.android.partie.LectureCorrection
import com.eruditus.android.partie.ReglesPartie
import com.eruditus.android.partie.Verdict

/** Ce qui tient la place du verdict (`verdict` 400) tant que la correction n'est pas là (spec/ecrans.md § 18.3). */
enum class AttenteSalon { ReponseEnvoyee, TempsEcoule, Correction }

/**
 * Ce que montre le salon en direct à un instant [maintenant] de l'horloge monotone : le verdict et
 * les états des choix d'une correction, le texte d'attente. Vérifié par `LectureSalonTest`.
 */
object LectureSalon {

    /** Bonne réponse, mauvaise réponse, ou sans réponse (`choix` nul) ; la lettre du détail pour les deux dernières. */
    fun correction(c: CorrectionSalon): LectureCorrection {
        val verdict = when {
            c.correcte -> Verdict.Bonne
            c.choix == null -> Verdict.TempsEcoule
            else -> Verdict.Fausse
        }
        val lettre = ReglesPartie.LETTRES[c.bonneReponse].takeIf { verdict != Verdict.Bonne }
        return LectureCorrection(verdict, lettre, ReglesPartie.etats(c.choix, c.bonneReponse, c.correcte))
    }

    /** L'énoncé et les 4 choix à montrer. */
    data class TexteQuestion(val enonce: String, val choix: List<String>)

    /**
     * À la correction, ceux de la correction (D149) ; un ancien serveur n'en envoie pas (D22) : on se
     * rabat sur la [question] déjà reçue, sinon rien. Sans [correction], la question.
     */
    fun texte(correction: CorrectionSalon?, question: QuestionSalon?): TexteQuestion? {
        val enonce = correction?.enonce
        val choix = correction?.choixTextes
        if (enonce != null && choix != null) return TexteQuestion(enonce, choix)
        return question?.let { TexteQuestion(it.enonce, it.choix) }
    }

    /**
     * « Réponse envoyée. » pendant le chrono d'un choix parti ; « Temps écoulé. » quand le chrono
     * est à 0 sans que la marge ait commencé ; « Correction… » pendant la marge et jusqu'à la
     * correction ; rien sinon (question ouverte, correction affichée).
     */
    fun attente(e: SalonEnCours, maintenant: Long): AttenteSalon? {
        val q = e.question ?: return null
        if (e.correction?.numero == q.numero) return null
        val restant = (e.finQuestionMs ?: return null) - maintenant
        val nom = e.etape.nom
        return when {
            nom == NomEtape.Marge || nom == NomEtape.Correction || (nom == NomEtape.Fin) -> AttenteSalon.Correction
            e.etape.numero != q.numero && nom == NomEtape.Question -> AttenteSalon.Correction // la question suivante n'est pas encore là
            restant <= 0 -> AttenteSalon.TempsEcoule
            e.reponse == ReponseSalon.Envoyee -> AttenteSalon.ReponseEnvoyee
            else -> null
        }
    }

    /** Les secondes de la correction avant la suite : au moins 1, jamais « dans 0 s ». */
    fun secondesAvantLaSuite(e: SalonEnCours, maintenant: Long): Int {
        val fin = e.finEtapeMs.takeIf { e.etape.nom == NomEtape.Correction } ?: return 1
        return ReglesSalon.secondes(fin - maintenant).coerceAtLeast(1)
    }

    /** Les cinq premiers du classement, et ma ligne dessous si je n'y suis pas (§ 18.3). */
    fun extraitDuClassement(places: List<com.eruditus.android.donnees.api.PlaceSalon>): Pair<List<com.eruditus.android.donnees.api.PlaceSalon>, com.eruditus.android.donnees.api.PlaceSalon?> {
        val top = places.take(TOP)
        return top to places.firstOrNull { it.moi }?.takeIf { it !in top }
    }

    const val TOP = 5
}
