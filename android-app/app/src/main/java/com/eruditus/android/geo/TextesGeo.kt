package com.eruditus.android.geo

import com.eruditus.android.R
import com.eruditus.android.ui.designsystem.components.GenreResultat
import com.eruditus.android.ui.designsystem.components.Resultat
import com.eruditus.android.ui.ecrans.Textes

/**
 * Les textes du mode Géographie (spec/ecrans.md § 19, D169 – D174, D178) : compteurs et leur
 * lecture, au singulier à 0 et à 1 ; barre, question, description du drapeau ; correction
 * « Mexique · Capitale : Mexico » ; Fin de session. Vérifiés sur `strings.xml` par `TextesGeoTest`.
 */
object TextesGeo {

    fun continent(t: Textes, region: String): String = t.texte(
        when (region) {
            "afrique" -> R.string.geo_afrique
            "ameriques" -> R.string.geo_ameriques
            "asie" -> R.string.geo_asie
            "europe" -> R.string.geo_europe
            else -> R.string.geo_oceanie
        },
    )

    /** « 120/195 », « 32/44 ». */
    fun fraction(t: Textes, n: Int, total: Int): String = t.texte(R.string.geo_fraction, n, total)

    /** « Drapeaux maîtrisés : 120 sur 195 ». */
    fun totalLu(t: Textes, n: Int, total: Int): String = t.texte(R.string.geo_maitrises_lu, n, total)

    /** « Europe, 32 drapeaux maîtrisés sur 44 », « Afrique, 0 drapeau maîtrisé sur 54 ». */
    fun continentLu(t: Textes, c: CompteContinent): String =
        t.pluriel(R.plurals.geo_continent_lu, c.maitrises, continent(t, c.region), c.maitrises, c.total)

    /** « Drapeau 3/10 ». */
    fun compteur(t: Textes, numero: Int, total: Int): String = t.texte(R.string.geo_compteur, numero, total)

    fun question(t: Textes): String = t.texte(R.string.geo_question)

    /** « Drapeau à identifier », jamais le nom avant la réponse ; puis « Drapeau : Mexique » (D178). */
    fun drapeauLu(t: Textes, pays: Pays, corrige: Boolean): String =
        if (corrige) t.texte(R.string.geo_drapeau_corrige, pays.nom) else t.texte(R.string.geo_drapeau_question)

    fun bouton(t: Textes, derniere: Boolean): String = t.texte(if (derniere) R.string.geo_bilan else R.string.geo_suivant)

    /** « Capitale : Mexico », « Capitale : Berne (ville fédérale) » ; sans capitale, la précision telle quelle (D171). */
    fun capitale(t: Textes, pays: Pays): String = when {
        pays.capitale == null -> t.texte(R.string.geo_capitale, pays.precision.orEmpty())
        pays.precision == null -> t.texte(R.string.geo_capitale, pays.capitale)
        else -> t.texte(R.string.geo_capitale_precisee, pays.capitale, pays.precision)
    }

    /**
     * La correction (§ 19.2) : verdict, puis « Mexique · Capitale : Mexico », et la précision du
     * drapeau sur sa propre ligne s'il en a une ; TalkBack lit le tout, la précision en dernier.
     */
    fun resultat(t: Textes, pays: Pays, juste: Boolean): Resultat {
        val verdict = t.texte(if (juste) R.string.partie_bonne_reponse else R.string.partie_fausse)
        val detail = t.texte(R.string.geo_detail, pays.nom, capitale(t, pays))
        val precision = pays.precisionDrapeau
        return Resultat(
            if (juste) GenreResultat.Bonne else GenreResultat.Fausse,
            verdict,
            detail = if (precision == null) detail else "$detail\n$precision",
            annonce = if (precision == null) "$verdict $detail" else "$verdict $detail. $precision",
        )
    }

    /** Les deux corrections possibles de ce drapeau : la plus longue fixe la place réservée (DESIGN.md § 8). */
    fun resultatsPossibles(t: Textes, pays: Pays): List<Resultat> = listOf(resultat(t, pays, true), resultat(t, pays, false))

    /** « 7 bonnes réponses sur 10 », « 1 bonne réponse sur 10 ». */
    fun titreFin(t: Textes, fin: FinSessionDrapeaux): String = t.pluriel(R.plurals.resultat_bonnes, fin.bonnes, fin.bonnes, fin.total)

    /** « Nouveaux drapeaux maîtrisés : Espagne, Portugal. », dans l'ordre de la session ; null s'il n'y en a aucun. */
    fun nouveaux(t: Textes, fin: FinSessionDrapeaux): String? =
        fin.nouveaux.takeIf { it.isNotEmpty() }?.let { t.pluriel(R.plurals.geo_nouveaux, it.size, it.joinToString(", ") { p -> p.nom }) }

    /** « Europe : 33/44 drapeaux maîtrisés. ». */
    fun compteurFin(t: Textes, fin: FinSessionDrapeaux): String =
        t.texte(R.string.geo_fin_compteur, continent(t, fin.region), fin.maitrises, fin.totalContinent)

    /** « Europe : 33 drapeaux maîtrisés sur 44 ». */
    fun compteurFinLu(t: Textes, fin: FinSessionDrapeaux): String =
        t.pluriel(R.plurals.geo_fin_compteur_lu, fin.maitrises, continent(t, fin.region), fin.maitrises, fin.totalContinent)
}
