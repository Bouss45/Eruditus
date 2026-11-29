package com.eruditus.android.salon

import com.eruditus.android.R
import com.eruditus.android.classement.TextesClassement
import com.eruditus.android.donnees.api.JoueurSalon
import com.eruditus.android.donnees.api.PlaceSalon
import com.eruditus.android.ui.ecrans.Textes

/**
 * Une ligne du classement d'un salon, prête à afficher : [rang] tel que le serveur le donne
 * (ex æquo : 1er, 2e, 2e, 4e), [nombre] et [unite] (« 24 » et « points »), [description] : la
 * phrase que TalkBack lit d'un seul bloc.
 */
data class LigneSalon(val rang: String, val pseudo: String, val nombre: String, val unite: String, val moi: Boolean, val parti: Boolean, val description: String)

/**
 * Les textes des salons (spec/ecrans.md § 18) : « 7 sur 12 ont répondu », les points au singulier
 * et au pluriel, les rangs, les phrases de TalkBack. Vérifiés sur `strings.xml` par
 * `TextesSalonTest`. Jamais un niveau de difficulté : le serveur ne le donne pas (D149).
 */
object TextesSalon {

    fun ontRepondu(t: Textes, repondu: Int, total: Int): String = t.pluriel(R.plurals.salon_repondu, repondu, repondu, total)

    /**
     * « 7 sur 12 ont répondu » : les joueurs encore là, ceux qui ont répondu parmi eux ; nul hors de
     * la question (`repondu` nul chez tous, D149).
     */
    fun reponses(t: Textes, joueurs: List<JoueurSalon>): String? {
        val restants = joueurs.filter { !it.parti }
        if (restants.isEmpty() || restants.all { it.repondu == null }) return null
        return ontRepondu(t, restants.count { it.repondu == true }, restants.size)
    }

    /** « 3 points », « 1 point », « 0 point ». */
    fun points(t: Textes, n: Int): String = t.pluriel(R.plurals.salon_points, n, n)

    /** « +3 points » : le détail de « Bonne réponse ! » (D147). */
    fun gain(t: Textes, n: Int): String = t.pluriel(R.plurals.salon_gain, n, n)

    /** Ce qui remplace la ligne d'enjeu (D129) : les points de la question, sans niveau (D149). */
    fun enjeu(t: Textes, points: Int): String = points(t, points)

    /** « Question 3 sur 10, 3 points », lu au début de chaque question. */
    fun questionLue(t: Textes, numero: Int, total: Int, points: Int): String = t.texte(R.string.salon_question_lue, numero, total, points(t, points))

    fun ligne(t: Textes, p: PlaceSalon): LigneSalon {
        val rang = TextesClassement.rang(t, p.rang)
        val lue = listOfNotNull(
            t.texte(R.string.salon_ligne_lue, rang, p.pseudo, points(t, p.points)),
            t.texte(R.string.salon_lu_toi).takeIf { p.moi },
            t.texte(R.string.salon_lu_parti).takeIf { p.parti },
        ).joinToString(", ")
        return LigneSalon(rang, p.pseudo, p.points.toString(), t.pluriel(R.plurals.salon_unite_points, p.points), p.moi, p.parti, lue)
    }

    /** « Tu es 3e sur 12, 7 points », lu après la correction. */
    fun monRang(t: Textes, rang: Int, joueurs: Int, points: Int): String =
        t.texte(R.string.salon_mon_rang, TextesClassement.rang(t, rang), joueurs, points(t, points))

    /** « Question suivante dans 8 s », ou « Classement final dans 8 s » après la dernière. */
    fun suite(t: Textes, secondes: Int, derniere: Boolean): String =
        t.texte(if (derniere) R.string.salon_suite_finale else R.string.salon_suite_question, secondes)

    fun joueurs(t: Textes, n: Int, max: Int): String = t.texte(R.string.salon_joueurs, n, max)

    /** « 10 questions · 20 s par question » : les réglages, en texte. */
    fun reglages(t: Textes, questions: Int, questionMs: Long): String =
        t.texte(R.string.salon_reglages, t.pluriel(R.plurals.salon_questions, questions, questions), (questionMs / 1_000).toInt())

    /** « 10 questions · 12 joueurs » : le pied du classement final. */
    fun pied(t: Textes, questions: Int, joueurs: Int): String =
        t.texte(R.string.salon_pied, t.pluriel(R.plurals.salon_questions, questions, questions), t.pluriel(R.plurals.salon_joueurs_nombre, joueurs, joueurs))
}
