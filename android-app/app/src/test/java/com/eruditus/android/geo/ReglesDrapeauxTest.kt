package com.eruditus.android.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/**
 * Maîtrise (D172), tirage d'une session (D170, D173) et compteurs du mode Géographie
 * (D180, spec/regles.md § 12.2, § 12.3).
 */
class ReglesDrapeauxTest {

    private fun continent(n: Int, region: String = "europe", prefixe: String = "E") =
        List(n) { Pays("$prefixe$it", "Nom $prefixe$it", "Capitale", null, region, null) }

    private fun rate(vuLe: Long) = Progres(serie = 0, vues = 2, vuLe = vuLe)
    private fun enCours(vuLe: Long = 50) = Progres(serie = 1, vues = 1, vuLe = vuLe)
    private fun maitrise(vuLe: Long, vues: Int = 3) = Progres(serie = 3, vues = vues, vuLe = vuLe)

    private fun tirage(pays: List<Pays>, progression: Map<String, Progres>, graine: Int = 0) =
        ReglesDrapeaux.drapeaux(pays, progression, Random(graine)).map { it.code }

    // Maîtrise (D172)

    @Test
    fun `maitrise apres 3 bonnes reponses d'affilee`() {
        var p: Progres? = null
        for (n in 1..3) {
            assertFalse(p?.maitrise ?: false)
            p = ReglesDrapeaux.repondre(p, bonne = true, le = 1000L + n)
        }
        assertEquals(Progres(serie = 3, vues = 3, vuLe = 1003), p)
        assertTrue(p!!.maitrise)
    }

    @Test
    fun `une erreur remet la serie a 0, compte une vue, date de la reponse`() {
        assertEquals(Progres(serie = 0, vues = 3, vuLe = 77), ReglesDrapeaux.repondre(Progres(2, 2, 10), bonne = false, le = 77))
        assertEquals(Progres(serie = 0, vues = 1, vuLe = 5), ReglesDrapeaux.repondre(null, bonne = false, le = 5))
    }

    @Test
    fun `un maitrise redescend a sa premiere erreur, et le compteur baisse`() {
        val pays = continent(3)
        val avant = mapOf("E0" to Progres(5, 9, 10), "E1" to maitrise(20))
        assertEquals(2, ReglesDrapeaux.maitrises(pays, avant))
        val apres = avant + ("E0" to ReglesDrapeaux.repondre(avant["E0"], bonne = false, le = 30))
        assertFalse(apres.getValue("E0").maitrise)
        assertEquals(1, ReglesDrapeaux.maitrises(pays, apres))
    }

    @Test
    fun `compteurs par continent et total`() {
        val europe = continent(5)
        val asie = continent(4, "asie", "A")
        val tous = europe + asie
        val progression = mapOf(
            "E0" to maitrise(1), "E1" to maitrise(2), "E2" to enCours(), "E3" to rate(3),
            "A0" to maitrise(4), "A1" to Progres(2, 2, 5),
            "XX" to maitrise(6), // code d'aucun pays : ne compte nulle part
        )
        assertEquals(2, ReglesDrapeaux.maitrises(tous.filter { it.region == "europe" }, progression))
        assertEquals(1, ReglesDrapeaux.maitrises(tous.filter { it.region == "asie" }, progression))
        assertEquals(3, ReglesDrapeaux.maitrises(tous, progression))
        assertEquals(0, ReglesDrapeaux.maitrises(tous, emptyMap()))
    }

    // Tirage (D173)

    @Test
    fun `d'abord les rates, du plus recent au plus ancien`() {
        val pays = continent(17)
        val progression = (0 until 12).associate { "E$it" to rate(vuLe = 100L + it) }
        for (graine in 0 until 20) {
            assertEquals((2 until 12).map { "E$it" }.toSet(), tirage(pays, progression, graine).toSet())
        }
    }

    @Test
    fun `puis les jamais vus, puis les non maitrises`() {
        val pays = continent(14) // E0–E2 ratés, E3–E7 jamais vus, E8–E13 non maîtrisés
        val progression = (0..2).associate { "E$it" to rate(it.toLong()) } +
            (8..13).associate { "E$it" to enCours() }
        for (graine in 0 until 20) {
            val tires = tirage(pays, progression, graine).toSet()
            assertTrue(tires.containsAll((0..7).map { "E$it" }))
            assertEquals(2, tires.count { it.removePrefix("E").toInt() >= 8 })
        }
    }

    @Test
    fun `exactement une place au maitrise vu il y a le plus longtemps`() {
        val pays = continent(19) // E0–E14 jamais vus, E15–E18 maîtrisés
        val progression = mapOf("E15" to maitrise(400), "E16" to maitrise(100), "E17" to maitrise(300), "E18" to maitrise(200))
        for (graine in 0 until 50) {
            val tires = tirage(pays, progression, graine)
            assertEquals(listOf("E16"), tires.filter { it in progression })
            assertEquals(9, tires.count { it !in progression })
        }
    }

    @Test
    fun `aucun maitrise, la place reservee n'est pas perdue, 10 drapeaux sans maitrise`() {
        val pays = continent(12) // E0–E1 ratés, E2–E4 non maîtrisés, E5–E11 jamais vus
        val progression = (0..1).associate { "E$it" to rate(it.toLong()) } +
            (2..4).associate { "E$it" to enCours() }
        for (graine in 0 until 20) {
            val tires = tirage(pays, progression, graine)
            assertEquals(10, tires.toSet().size)
            assertTrue(tires.none { progression[it]?.maitrise == true })
        }
    }

    @Test
    fun `un seul non maitrise, complete par des maitrises jusqu'a 10`() {
        val pays = continent(14) // E0 raté, E1–E13 maîtrisés, E13 le plus ancien
        val progression = mapOf("E0" to rate(5)) + (1..13).associate { "E$it" to maitrise(vuLe = 1000L - it) }
        for (graine in 0 until 20) {
            assertEquals((listOf(0) + (5..13)).map { "E$it" }.toSet(), tirage(pays, progression, graine).toSet())
        }
    }

    @Test
    fun `il manque des non maitrises, des maitrises completent, vus il y a le plus longtemps d'abord`() {
        val pays = continent(15) // E0–E2 ratés, E3–E4 non maîtrisés, E5–E14 maîtrisés
        val progression = (0..2).associate { "E$it" to rate(it.toLong()) } +
            (3..4).associate { "E$it" to enCours() } +
            (5..14).associate { "E$it" to maitrise(vuLe = 1000L - it) } // E14 le plus ancien
        for (graine in 0 until 20) {
            assertEquals(((0..4) + (10..14)).map { "E$it" }.toSet(), tirage(pays, progression, graine).toSet())
        }
    }

    @Test
    fun `revision quand tout est maitrise, le moins de vues puis vus il y a le plus longtemps`() {
        val pays = continent(14) // E0–E5 : 3 vues ; E6–E13 : 4 vues, E13 le plus ancien
        val progression = (0..13).associate { "E$it" to maitrise(vuLe = 1000L - it, vues = if (it < 6) 3 else 4) }
        for (graine in 0 until 20) {
            assertEquals(((0..5) + (10..13)).map { "E$it" }.toSet(), tirage(pays, progression, graine).toSet())
        }
    }

    @Test
    fun `egalites au hasard, meme graine meme tirage`() {
        val pays = continent(30)
        assertEquals(tirage(pays, emptyMap(), 7), tirage(pays, emptyMap(), 7))
        assertTrue((0 until 20).map { tirage(pays, emptyMap(), it).toSet() }.toSet().size > 1)
    }

    @Test
    fun `les 10 retenus montres dans un ordre tire au hasard`() {
        val pays = continent(10)
        val ordres = (0 until 20).map { tirage(pays, emptyMap(), it) }
        assertTrue(ordres.all { it.toSet() == pays.map { p -> p.code }.toSet() })
        assertTrue(ordres.toSet().size > 1)
    }

    // Fin de session (D174)

    @Test
    fun `nouveaux maitrises, aucun`() {
        val session = continent(3)
        val avant = mapOf("E0" to Progres(1, 1, 1), "E1" to maitrise(1))
        val apres = mapOf("E0" to Progres(2, 2, 9), "E1" to Progres(4, 4, 9), "E2" to Progres(1, 1, 9))
        assertEquals(emptyList<Pays>(), ReglesDrapeaux.nouveauxMaitrises(session, avant, apres))
    }

    @Test
    fun `nouveaux maitrises, un ou plusieurs, dans l'ordre de la session`() {
        val session = continent(4)
        val avant = mapOf("E1" to Progres(2, 2, 1), "E3" to Progres(2, 5, 1))
        val un = avant + ("E1" to Progres(3, 3, 9))
        assertEquals(listOf(session[1]), ReglesDrapeaux.nouveauxMaitrises(session, avant, un))
        val deux = un + ("E3" to Progres(3, 6, 9))
        assertEquals(listOf(session[1], session[3]), ReglesDrapeaux.nouveauxMaitrises(session, avant, deux))
    }

    @Test
    fun `maitrise puis rate dans la session, absent`() {
        val session = continent(2)
        val avant = mapOf("E0" to Progres(5, 5, 1), "E1" to Progres(2, 2, 1))
        val apres = mapOf("E0" to Progres(0, 6, 9), "E1" to Progres(3, 3, 9))
        assertEquals(listOf(session[1]), ReglesDrapeaux.nouveauxMaitrises(session, avant, apres))
    }

    // Session (D170)

    @Test
    fun `session de 10 drapeaux sans doublon, 3 leurres du meme continent, choix melanges`() {
        val tous = continent(12) + continent(12, "asie", "A")
        val positions = mutableSetOf<Int>()
        for (graine in 0 until 50) {
            val session = ReglesDrapeaux.session(tous, "europe", emptyMap(), Random(graine))
            assertEquals(10, session.size)
            assertEquals(10, session.map { it.pays.code }.toSet().size)
            for (q in session) {
                assertEquals("europe", q.pays.region)
                assertEquals(4, q.choix.map { it.code }.toSet().size)
                assertTrue(q.pays in q.choix)
                assertTrue(q.choix.all { it.region == "europe" })
                positions += q.choix.indexOf(q.pays)
            }
        }
        assertEquals(setOf(0, 1, 2, 3), positions)
    }

    @Test
    fun `meme graine, meme session`() {
        val tous = continent(20)
        assertEquals(
            ReglesDrapeaux.session(tous, "europe", emptyMap(), Random(42)),
            ReglesDrapeaux.session(tous, "europe", emptyMap(), Random(42)),
        )
    }

    @Test
    fun `Oceanie, 14 pays, une session de 10 et 3 leurres restent possibles`() {
        val depot = File(requireNotNull(System.getProperty("eruditus.depot")))
        val tous = lirePays(File(depot, "android-app/app/src/main/assets/geo/pays.json").readText())
        val oceanie = tous.filter { it.region == "oceanie" }
        assertEquals(14, oceanie.size)
        val progressions = listOf(
            emptyMap(),
            oceanie.associate { it.code to maitrise(1) },
            oceanie.drop(5).associate { it.code to maitrise(1) },
        )
        for (progression in progressions) for (graine in 0 until 20) {
            val session = ReglesDrapeaux.session(tous, "oceanie", progression, Random(graine))
            assertEquals(10, session.map { it.pays.code }.toSet().size)
            assertTrue(session.all { q -> q.choix.toSet().size == 4 && q.choix.all { it.region == "oceanie" } })
        }
    }
}
