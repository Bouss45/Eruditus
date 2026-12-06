package com.eruditus.android.geo

import kotlin.random.Random

/**
 * Où en est le joueur sur un drapeau (D172, D175) : [serie] de bonnes réponses d'affilée, [vues]
 * (réponses données), [vuLe] (date de la dernière, en millisecondes depuis 1970).
 */
data class Progres(val serie: Int, val vues: Int, val vuLe: Long) {
    val maitrise: Boolean get() = serie >= SERIE_MAITRISE

    companion object {
        const val SERIE_MAITRISE = 3
    }
}

/** Une question de session (D170) : le drapeau de [pays] et 4 noms, dans l'ordre montré. */
data class QuestionDrapeau(val pays: Pays, val choix: List<Pays>)

/**
 * Règles du mode Géographie, appliquées par l'app (spec/regles.md § 12.2, § 12.3) : maîtrise,
 * compteurs, tirage d'une session. Ni horloge ni hasard propres : l'heure et le [Random] sont
 * donnés, pour que les tests les fixent.
 */
object ReglesDrapeaux {
    const val TAILLE_SESSION = 10
    private const val LEURRES = 3

    /** Le progrès après une réponse donnée à [le] : série + 1 ou à 0, une vue de plus (D172). */
    fun repondre(progres: Progres?, bonne: Boolean, le: Long): Progres =
        Progres(if (bonne) (progres?.serie ?: 0) + 1 else 0, (progres?.vues ?: 0) + 1, le)

    /** Les drapeaux maîtrisés parmi [pays] : un continent pour son compteur, tous pour le total. */
    fun maitrises(pays: List<Pays>, progression: Map<String, Progres>): Int =
        pays.count { progression[it.code]?.maitrise == true }

    /**
     * Les 10 drapeaux d'une session de [continent] (D173), dans l'ordre où ils sont montrés : une
     * place au maîtrisé vu il y a le plus longtemps s'il y a aussi des non maîtrisés ; puis les
     * ratés (vus le plus récemment d'abord), les jamais vus, les non maîtrisés ; des maîtrisés
     * complètent. Tout maîtrisé : révision, le moins de vues puis vus il y a le plus longtemps.
     */
    fun drapeaux(continent: List<Pays>, progression: Map<String, Progres>, hasard: Random): List<Pays> {
        // Mélangés d'abord : les tris qui suivent sont stables, les égalités restent au hasard.
        val melanges = continent.shuffled(hasard)
        fun p(pays: Pays) = progression[pays.code]
        val (maitrises, autres) = melanges.partition { p(it)?.maitrise == true }
        val retenus = if (autres.isEmpty()) {
            maitrises.sortedWith(compareBy({ p(it)!!.vues }, { p(it)!!.vuLe })).take(TAILLE_SESSION)
        } else {
            val parAnciennete = maitrises.sortedBy { p(it)!!.vuLe }
            val jamaisVus = autres.filter { (p(it)?.vues ?: 0) <= 0 }
            val (rates, nonMaitrises) = (autres - jamaisVus.toSet()).partition { p(it)!!.serie == 0 }
            val reserve = parAnciennete.take(1)
            reserve + (rates.sortedByDescending { p(it)!!.vuLe } + jamaisVus + nonMaitrises + parAnciennete.drop(1))
                .take(TAILLE_SESSION - reserve.size)
        }
        return retenus.shuffled(hasard)
    }

    /**
     * Les drapeaux de [session] passés à « maîtrisé » (D174), dans l'ordre de [session] : non
     * maîtrisés [avant], maîtrisés [apres]. Un maîtrisé raté pendant la session n'y est pas.
     */
    fun nouveauxMaitrises(session: List<Pays>, avant: Map<String, Progres>, apres: Map<String, Progres>): List<Pays> =
        session.filter { avant[it.code]?.maitrise != true && apres[it.code]?.maitrise == true }

    /** Une session de [region] (D170) : 10 drapeaux, chacun avec 3 leurres du même continent. */
    fun session(pays: List<Pays>, region: String, progression: Map<String, Progres>, hasard: Random): List<QuestionDrapeau> {
        val continent = pays.filter { it.region == region }
        return drapeaux(continent, progression, hasard).map { bon ->
            val leurres = (continent - bon).shuffled(hasard).take(LEURRES)
            QuestionDrapeau(bon, (leurres + bon).shuffled(hasard))
        }
    }
}
