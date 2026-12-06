package com.eruditus.android.geo

import org.junit.Assert.assertEquals
import org.junit.Test

/** Lecture de `assets/geo/pays.json` (D176, spec/regles.md § 12.1) : `precisionDrapeau` est facultatif. */
class LecturePaysTest {

    private val texte = """
        { "version": 1, "extraitLe": "2026-12-06", "pays": [
          {"code": "AF", "nom": "Afghanistan", "capitale": "Kaboul", "precision": null, "region": "asie",
           "precisionDrapeau": "Drapeau des talibans, au pouvoir depuis 2021"},
          {"code": "CH", "nom": "Suisse", "capitale": "Berne", "precision": "ville fédérale", "region": "europe"},
          {"code": "IL", "nom": "Israël", "capitale": null, "precision": "statut contesté", "region": "asie"}
        ] }
    """.trimIndent()

    @Test
    fun `chaque pays lu, la precision du drapeau quand elle est presente`() {
        assertEquals(
            listOf(
                Pays("AF", "Afghanistan", "Kaboul", null, "asie", "Drapeau des talibans, au pouvoir depuis 2021"),
                Pays("CH", "Suisse", "Berne", "ville fédérale", "europe", null),
                Pays("IL", "Israël", null, "statut contesté", "asie", null),
            ),
            lirePays(texte),
        )
    }
}
