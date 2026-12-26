package com.eruditus.android.geo

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * Un pays du mode Géographie (D167, D171, D176, spec/regles.md § 12.1). [capitale] et [precision]
 * ne sont jamais `null` ensemble ; [precisionDrapeau], rare, est montrée sous la capitale à la
 * correction. [nonRectangulaire] (Népal) : drapeau sans contour (D182).
 */
data class Pays(
    val code: String,
    val nom: String,
    val capitale: String?,
    val precision: String?,
    val region: String,
    val precisionDrapeau: String?,
    val nonRectangulaire: Boolean = false,
)

/**
 * Les pays de `assets/geo/pays.json`, fichier embarqué que l'app n'écrit jamais et que les tests
 * d'intégrité vérifient : lu en arbre (D52), `precisionDrapeau` et `nonRectangulaire` absents pour la plupart des pays.
 */
fun lirePays(texte: String): List<Pays> =
    Json.parseToJsonElement(texte).jsonObject.getValue("pays").jsonArray.map { element ->
        val objet = element.jsonObject
        fun texte(cle: String) = (objet[cle] as? JsonPrimitive)?.takeIf { it.isString }?.content
        Pays(
            code = requireNotNull(texte("code")),
            nom = requireNotNull(texte("nom")),
            capitale = texte("capitale"),
            precision = texte("precision"),
            region = requireNotNull(texte("region")),
            precisionDrapeau = texte("precisionDrapeau"),
            nonRectangulaire = (objet["nonRectangulaire"] as? JsonPrimitive)?.takeUnless { it.isString }?.content == "true",
        )
    }
