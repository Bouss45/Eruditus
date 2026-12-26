package com.eruditus.android.geo

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * `geo-drapeaux.json` (D175, spec/donnees.md § 1) : `{ version: 1, drapeaux: { "MX": { serie,
 * vues, vuLe } } }`, en clair, écrit de façon atomique après chaque réponse. Entrée d'un code
 * absent de [codes] ou mal typée : ignorée, donc oubliée à l'écriture suivante ; fichier illisible
 * ou d'une autre version : effacé, rien de vu. Lié à aucun compte.
 */
class FichierGeoDrapeaux(private val fichier: File, private val codes: Set<String>) {

    fun lire(): Map<String, Progres> {
        if (!fichier.exists()) return emptyMap()
        val lue = try {
            decoder(fichier.readText())
        } catch (e: IOException) {
            null
        }
        if (lue == null) fichier.delete()
        return lue ?: emptyMap()
    }

    fun ecrire(progression: Map<String, Progres>) {
        val temporaire = File(fichier.parentFile, "${fichier.name}.tmp")
        try {
            temporaire.writeText(buildJsonObject {
                put("version", VERSION)
                putJsonObject("drapeaux") {
                    for ((code, p) in progression) putJsonObject(code) {
                        put("serie", p.serie)
                        put("vues", p.vues)
                        put("vuLe", p.vuLe)
                    }
                }
            }.toString())
            Files.move(temporaire.toPath(), fichier.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: IOException) {
            temporaire.delete()
        }
    }

    /** null : illisible ou d'une autre version. */
    private fun decoder(texte: String): Map<String, Progres>? {
        val objet = try {
            Json.parseToJsonElement(texte) as? JsonObject
        } catch (e: IllegalArgumentException) {
            null
        } ?: return null
        if (entier(objet["version"]) != VERSION.toLong()) return null
        val drapeaux = objet["drapeaux"] as? JsonObject ?: return null
        return drapeaux.mapNotNull { (code, valeur) ->
            val entree = valeur as? JsonObject ?: return@mapNotNull null
            val serie = entier(entree["serie"])?.toInt() ?: return@mapNotNull null
            val vues = entier(entree["vues"])?.toInt() ?: return@mapNotNull null
            val vuLe = entier(entree["vuLe"]) ?: return@mapNotNull null
            if (code in codes) code to Progres(serie, vues, vuLe) else null
        }.toMap()
    }

    /** Un entier JSON (ni texte ni décimal), sinon null. */
    private fun entier(element: Any?): Long? =
        (element as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull

    companion object {
        /** Le fichier, dans `noBackupFilesDir` (D175). */
        const val NOM = "geo-drapeaux.json"
        private const val VERSION = 1
    }
}
