package com.eruditus.android.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * La progression du mode Géographie (D175, D180, spec/donnees.md § 1) : `geo-drapeaux.json`, en
 * clair, écrit de façon atomique ; code inconnu ou entrée mal typée ignorés ; illisible ou d'une
 * autre version : effacé, rien de vu.
 */
class FichierGeoDrapeauxTest {

    @get:Rule
    val dossier = TemporaryFolder()

    private val fichier by lazy { File(dossier.root, "geo-drapeaux.json") }
    private val codes = setOf("FR", "MX", "JP")
    private val progression by lazy { FichierGeoDrapeaux(fichier, codes) }

    @Test
    fun `absent, rien de vu, aucun fichier cree`() {
        assertEquals(emptyMap<String, Progres>(), progression.lire())
        assertFalse(fichier.exists())
    }

    @Test
    fun `ecrit puis relu, par un autre lecteur aussi`() {
        val ecrite = mapOf("MX" to Progres(1, 2, 1_765_000_000_000), "FR" to Progres(3, 3, 1_765_000_100_000))
        progression.ecrire(ecrite)
        assertEquals(ecrite, progression.lire())
        assertEquals(ecrite, FichierGeoDrapeaux(fichier, codes).lire())
    }

    @Test
    fun `format du fichier, version 1, en clair, ecriture atomique`() {
        progression.ecrire(mapOf("MX" to Progres(1, 2, 1_765_000_000_000)))
        assertEquals("""{"version":1,"drapeaux":{"MX":{"serie":1,"vues":2,"vuLe":1765000000000}}}""", fichier.readText())
        progression.ecrire(mapOf("MX" to Progres(0, 3, 1_765_000_000_001)))
        assertEquals("""{"version":1,"drapeaux":{"MX":{"serie":0,"vues":3,"vuLe":1765000000001}}}""", fichier.readText())
        assertEquals(listOf("geo-drapeaux.json"), dossier.root.list()!!.toList())
    }

    @Test
    fun `code inconnu ou entree mal typee, ignores, fichier garde, oublies a l'ecriture suivante`() {
        val bonne = """"MX":{"serie":1,"vues":2,"vuLe":5}"""
        for (entree in listOf(
            """"XX":{"serie":1,"vues":1,"vuLe":1}""",
            """"FR":{"serie":"1","vues":1,"vuLe":1}""",
            """"FR":{"serie":1,"vues":1}""",
            """"FR":{"serie":1.5,"vues":1,"vuLe":1}""",
            """"FR":{"serie":1,"vues":1,"vuLe":null}""",
            """"FR":3""",
            """"FR":[1,1,1]""",
        )) {
            fichier.writeText("""{"version":1,"drapeaux":{$bonne,$entree}}""")
            val lue = progression.lire()
            assertEquals(entree, mapOf("MX" to Progres(1, 2, 5)), lue)
            assertTrue(entree, fichier.exists())
            progression.ecrire(lue)
            assertEquals(entree, """{"version":1,"drapeaux":{$bonne}}""", fichier.readText())
        }
    }

    @Test
    fun `champ en plus dans une entree, entree gardee`() {
        fichier.writeText("""{"version":1,"drapeaux":{"JP":{"serie":4,"vues":6,"vuLe":9,"futur":true}}}""")
        assertEquals(mapOf("JP" to Progres(4, 6, 9)), progression.lire())
    }

    @Test
    fun `fichier illisible ou d'une autre version, efface, rien de vu`() {
        for (contenu in listOf(
            "", "pas du json", "[]",
            """{"drapeaux":{}}""",
            """{"version":2,"drapeaux":{}}""",
            """{"version":"1","drapeaux":{}}""",
            """{"version":1}""",
            """{"version":1,"drapeaux":[]}""",
        )) {
            fichier.writeText(contenu)
            assertEquals(contenu, emptyMap<String, Progres>(), progression.lire())
            assertFalse(contenu, fichier.exists())
        }
    }
}
