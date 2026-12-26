package com.eruditus.android.geo

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Intégrité des données embarquées du mode Géographie (D176, D177, D180, spec/regles.md § 12.1) :
 * `assets/geo/pays.json`, généré par `geo/drapeaux.py`, et un WebP sans perte par pays.
 */
class DonneesGeoTest {

    private val depot = File(requireNotNull(System.getProperty("eruditus.depot")))
    private val assets = File(depot, "android-app/app/src/main/assets")
    private val drapeaux = File(assets, "geo/drapeaux")

    private val racine: JsonObject by lazy {
        val fichier = File(assets, "geo/pays.json")
        assertTrue("$fichier absent : lancer geo/drapeaux.py", fichier.isFile)
        Json.parseToJsonElement(fichier.readText()).jsonObject
    }
    private val pays: List<JsonObject> by lazy { racine.getValue("pays").jsonArray.map { it.jsonObject } }
    private val parCode: Map<String, JsonObject> by lazy { pays.associateBy { texte(it, "code")!! } }

    /** Les 195 codes de référence de `geo/onu.txt` (premier mot de chaque ligne hors `#`). */
    private val onu: Set<String> by lazy {
        File(depot, "geo/onu.txt").readLines().map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { it.split(Regex("\\s+")).first() }.toSet()
    }

    private fun texte(p: JsonObject, cle: String): String? =
        p[cle]?.let { if (it is JsonNull) null else it.jsonPrimitive.contentOrNull }

    @Test
    fun `version 1 et date d'extraction`() {
        assertEquals(1, racine.getValue("version").jsonPrimitive.int)
        assertTrue(Regex("""\d{4}-\d{2}-\d{2}""").matches(racine.getValue("extraitLe").jsonPrimitive.content))
    }

    @Test
    fun `195 pays, codes uniques, ceux de la liste de l'ONU`() {
        assertEquals(195, pays.size)
        assertEquals(195, onu.size)
        val codes = pays.map { texte(it, "code") }
        assertEquals("codes en double", codes.size, codes.toSet().size)
        assertTrue(codes.all { it != null && Regex("[A-Z]{2}").matches(it) })
        assertEquals(onu, codes.toSet())
    }

    @Test
    fun `chaque pays a un nom`() {
        for (p in pays) {
            val nom = texte(p, "nom")
            assertTrue("nom de ${texte(p, "code")}", !nom.isNullOrBlank() && nom == nom.trim())
        }
    }

    @Test
    fun `5 regions M49, au moins 4 pays chacune`() {
        val regions = pays.groupingBy { texte(it, "region") }.eachCount()
        assertEquals(setOf("afrique", "ameriques", "asie", "europe", "oceanie"), regions.keys)
        regions.forEach { (region, n) -> assertTrue("$region : $n pays", n >= 4) }
    }

    @Test
    fun `une capitale ou une precision, jamais les deux absentes, jamais vides`() {
        for (p in pays) {
            val code = texte(p, "code")
            val capitale = texte(p, "capitale")
            val precision = texte(p, "precision")
            assertTrue("$code : ni capitale ni précision", capitale != null || precision != null)
            for (t in listOfNotNull(capitale, precision)) assertTrue("$code : « $t »", t.isNotBlank() && t == t.trim())
            // Sans capitale : statut contesté, ou aucune capitale officielle (§ 12.1).
            if (capitale == null) {
                assertTrue("$code sans capitale : « $precision »", precision == "statut contesté" || precision!!.startsWith("aucune officielle"))
            }
        }
    }

    @Test
    fun `les cas du paragraphe 12 1`() {
        fun cas(code: String, capitale: String?, precision: String?) {
            val p = requireNotNull(parCode[code]) { "$code absent" }
            assertEquals("capitale de $code", capitale, texte(p, "capitale"))
            assertEquals("précision de $code", precision, texte(p, "precision"))
        }
        cas("MX", "Mexico", null)
        cas("CH", "Berne", "ville fédérale")
        cas("IL", null, "statut contesté")
        cas("PS", null, "statut contesté")
        cas("NR", null, "aucune officielle (siège du gouvernement : Yaren)")
        cas("ZA", "Pretoria", "administrative ; législative : Le Cap ; judiciaire : Bloemfontein")
        cas("GQ", "Ciudad de la Paz", "ancienne capitale : Malabo")
    }

    @Test
    fun `precision du drapeau, pour l'Afghanistan seul`() {
        val avecPrecision = pays.filter { it.containsKey("precisionDrapeau") }.associate { texte(it, "code") to texte(it, "precisionDrapeau") }
        assertEquals(mapOf("AF" to "Drapeau des talibans, au pouvoir depuis 2021"), avecPrecision)
    }

    @Test
    fun `drapeau non rectangulaire, pour le Nepal seul, repere par le script`() {
        val nonRectangulaires = pays.filter { it.containsKey("nonRectangulaire") }.associate { texte(it, "code") to it.getValue("nonRectangulaire").jsonPrimitive.content }
        assertEquals(mapOf("NP" to "true"), nonRectangulaires)
    }

    @Test
    fun `un WebP sans perte par pays, inscrit dans 960 x 640, aucun en trop`() {
        val attendus = pays.map { "${texte(it, "code")!!.lowercase()}.webp" }.toSet()
        val presents = drapeaux.list()?.toSet() ?: emptySet()
        assertEquals(attendus, presents)
        for (nom in attendus) {
            val (l, h) = tailleWebpSansPerte(File(drapeaux, nom))
            assertTrue("$nom : $l × $h", l <= 960 && h <= 640 && (l == 960 || h == 640))
        }
    }

    /** Largeur et hauteur d'un WebP au format sans perte simple (en-tête VP8L) ; échoue sinon. */
    private fun tailleWebpSansPerte(f: File): Pair<Int, Int> {
        val b = f.readBytes()
        fun ascii(debut: Int) = String(b, debut, 4, Charsets.US_ASCII)
        assertTrue("${f.name} : pas un WebP", b.size > 25 && ascii(0) == "RIFF" && ascii(8) == "WEBP")
        assertEquals("${f.name} : pas sans perte simple", "VP8L", ascii(12))
        assertEquals("${f.name} : signature VP8L", 0x2f, b[20].toInt() and 0xff)
        val bits = (0..3).fold(0L) { acc, i -> acc or ((b[21 + i].toLong() and 0xff) shl (8 * i)) }
        return ((bits and 0x3fff) + 1).toInt() to (((bits shr 14) and 0x3fff) + 1).toInt()
    }
}
