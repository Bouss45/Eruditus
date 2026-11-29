package com.eruditus.android.salon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Calage de l'horloge (D141, spec/ecrans.md § 18.4) : l'écart entre l'heure du serveur et l'horloge
 * monotone du téléphone se mesure sur l'aller-retour le plus court ; les heures de l'horaire
 * deviennent des instants de l'horloge monotone. L'heure du téléphone n'est jamais lue : la classe
 * n'a aucune horloge, tout lui est donné.
 */
class CalageHorlogeTest {

    private val calage = CalageHorloge()

    @Test
    fun `pas calee tant qu'aucune reponse n'est arrivee`() {
        assertFalse(calage.calee)
    }

    @Test
    fun `l'ecart se mesure au milieu de l'aller-retour`() {
        // Parti à 1000, revenu à 1200 : le serveur a répondu vers 1100 ; il dit alors 5 000 000.
        calage.mesurer(envoyeMs = 1_000, recuMs = 1_200, maintenantServeur = 5_000_000)
        assertTrue(calage.calee)
        assertEquals(1_100L, calage.instant(5_000_000))
        assertEquals(5_000_000L, calage.heureServeur(1_100))
    }

    @Test
    fun `les heures de l'horaire deviennent des instants monotones`() {
        calage.mesurer(0, 100, 5_000_050) // serveur = monotone + 5 000 000
        assertEquals(10_000L, calage.instant(5_010_000))
        assertEquals(10_000L + 3_000, calage.instant(5_013_000))
    }

    @Test
    fun `on garde l'ecart de l'aller-retour le plus court`() {
        calage.mesurer(0, 400, 5_000_200) // écart 5 000 000, aller-retour 400
        assertEquals(1_000L, calage.instant(5_001_000))
        calage.mesurer(1_000, 1_100, 5_001_550) // aller-retour 100, plus court : écart 5 000 500
        assertEquals(500L, calage.instant(5_001_000))
        calage.mesurer(2_000, 2_900, 5_002_000) // aller-retour 900, plus long : ignoré
        assertEquals(500L, calage.instant(5_001_000))
    }

    @Test
    fun `a aller-retour egal, la mesure plus ancienne reste`() {
        calage.mesurer(0, 200, 5_000_100)
        calage.mesurer(10_000, 10_200, 5_010_150)
        assertEquals(1_000L, calage.instant(5_001_000))
    }

    @Test
    fun `un aller-retour negatif ou absurde est ecarte`() {
        calage.mesurer(500, 400, 5_000_000)
        assertFalse(calage.calee)
    }
}
