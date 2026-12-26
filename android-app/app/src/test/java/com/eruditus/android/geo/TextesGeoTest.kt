package com.eruditus.android.geo

import com.eruditus.android.TextesRessources
import com.eruditus.android.ui.designsystem.components.GenreResultat
import com.eruditus.android.ui.designsystem.components.Resultat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Les textes du mode Géographie tels que le téléphone les affiche et les lit (spec/ecrans.md § 19,
 * D169 – D174, D178) : lus dans `strings.xml`, avec les pluriels d'Android, comme `TextesHistoriqueTest`.
 */
class TextesGeoTest {

    private val t = TextesRessources()
    private val nb = "\u00a0"
    private val fn = "\u202f"

    private val mexique = Pays("MX", "Mexique", "Mexico", null, "ameriques", null)
    private val suisse = Pays("CH", "Suisse", "Berne", "ville fédérale", "europe", null)
    private val palestine = Pays("PS", "Palestine", null, "statut contesté", "asie", null)
    private val nauru = Pays("NR", "Nauru", null, "aucune officielle (siège du gouvernement : Yaren)", "oceanie", null)
    private val afghanistan = Pays("AF", "Afghanistan", "Kaboul", null, "asie", "Drapeau des talibans, au pouvoir depuis 2021")
    private val espagne = Pays("ES", "Espagne", "Madrid", null, "europe", null)
    private val portugal = Pays("PT", "Portugal", "Lisbonne", null, "europe", null)

    // Écran Géographie (§ 19.1) ----------------------------------------------------------------

    @Test
    fun `les 5 continents`() {
        assertEquals(
            listOf("Afrique", "Amériques", "Asie", "Europe", "Océanie"),
            SessionsDrapeaux.REGIONS.map { TextesGeo.continent(t, it) },
        )
    }

    @Test
    fun `drapeaux maitrises, 120 sur 195`() {
        assertEquals("120/195", TextesGeo.fraction(t, 120, 195))
        assertEquals("Drapeaux maîtrisés${nb}: 120 sur 195", TextesGeo.totalLu(t, 120, 195))
    }

    @Test
    fun `ligne d'un continent lue, au singulier a 0 et a 1`() {
        assertEquals("Europe, 32 drapeaux maîtrisés sur 44", TextesGeo.continentLu(t, CompteContinent("europe", 32, 44)))
        assertEquals("Afrique, 0 drapeau maîtrisé sur 54", TextesGeo.continentLu(t, CompteContinent("afrique", 0, 54)))
        assertEquals("Océanie, 1 drapeau maîtrisé sur 14", TextesGeo.continentLu(t, CompteContinent("oceanie", 1, 14)))
    }

    // Session (§ 19.2) -------------------------------------------------------------------------

    @Test
    fun `barre, question, drapeau lu et bouton`() {
        assertEquals("Drapeau 3/10", TextesGeo.compteur(t, 3, 10))
        assertEquals("Quel est ce pays${nb}?", TextesGeo.question(t)) // Newsreader n'a pas U+202F
        assertEquals("Drapeau à identifier", TextesGeo.drapeauLu(t, mexique, corrige = false))
        assertEquals("Drapeau${nb}: Mexique", TextesGeo.drapeauLu(t, mexique, corrige = true))
        assertEquals("Drapeau suivant", TextesGeo.bouton(t, derniere = false))
        assertEquals("Voir le bilan", TextesGeo.bouton(t, derniere = true))
    }

    @Test
    fun `capitale dans chaque cas de D171`() {
        assertEquals("Capitale${nb}: Mexico", TextesGeo.capitale(t, mexique))
        assertEquals("Capitale${nb}: Berne (ville fédérale)", TextesGeo.capitale(t, suisse))
        assertEquals("Capitale${nb}: statut contesté", TextesGeo.capitale(t, palestine))
        assertEquals("Capitale${nb}: aucune officielle (siège du gouvernement : Yaren)", TextesGeo.capitale(t, nauru))
    }

    @Test
    fun `correction, bonne ou mauvaise reponse, pays et capitale`() {
        assertEquals(
            Resultat(GenreResultat.Bonne, "Bonne réponse$fn!", "Mexique · Capitale${nb}: Mexico", "Bonne réponse$fn! Mexique · Capitale${nb}: Mexico"),
            TextesGeo.resultat(t, mexique, juste = true),
        )
        assertEquals(
            Resultat(GenreResultat.Fausse, "Mauvaise réponse.", "Palestine · Capitale${nb}: statut contesté", "Mauvaise réponse. Palestine · Capitale${nb}: statut contesté"),
            TextesGeo.resultat(t, palestine, juste = false),
        )
    }

    @Test
    fun `precision du drapeau sur sa propre ligne, lue apres le detail`() {
        assertEquals(
            Resultat(
                GenreResultat.Fausse,
                "Mauvaise réponse.",
                "Afghanistan · Capitale${nb}: Kaboul\nDrapeau des talibans, au pouvoir depuis 2021",
                "Mauvaise réponse. Afghanistan · Capitale${nb}: Kaboul. Drapeau des talibans, au pouvoir depuis 2021",
            ),
            TextesGeo.resultat(t, afghanistan, juste = false),
        )
    }

    @Test
    fun `place reservee, les deux verdicts possibles de ce drapeau`() {
        assertEquals(
            listOf(TextesGeo.resultat(t, afghanistan, juste = true), TextesGeo.resultat(t, afghanistan, juste = false)),
            TextesGeo.resultatsPossibles(t, afghanistan),
        )
    }

    // Fin de session (§ 19.3) ------------------------------------------------------------------

    private fun fin(bonnes: Int, nouveaux: List<Pays> = emptyList(), maitrises: Int = 33) =
        FinSessionDrapeaux("europe", bonnes, 10, nouveaux, maitrises, 44)

    @Test
    fun `titre, bonnes reponses sur 10`() {
        assertEquals("7 bonnes réponses sur 10", TextesGeo.titreFin(t, fin(7)))
        assertEquals("1 bonne réponse sur 10", TextesGeo.titreFin(t, fin(1)))
        assertEquals("0 bonne réponse sur 10", TextesGeo.titreFin(t, fin(0)))
    }

    @Test
    fun `nouveaux drapeaux maitrises, absents s'il n'y en a aucun`() {
        assertEquals("Nouveaux drapeaux maîtrisés${nb}: Espagne, Portugal.", TextesGeo.nouveaux(t, fin(7, listOf(espagne, portugal))))
        assertEquals("Nouveau drapeau maîtrisé${nb}: Espagne.", TextesGeo.nouveaux(t, fin(7, listOf(espagne))))
        assertNull(TextesGeo.nouveaux(t, fin(7)))
    }

    @Test
    fun `compteur du continent apres la session, et sa lecture`() {
        assertEquals("Europe${nb}: 33/44 drapeaux maîtrisés.", TextesGeo.compteurFin(t, fin(7)))
        assertEquals("Europe${nb}: 33 drapeaux maîtrisés sur 44", TextesGeo.compteurFinLu(t, fin(7)))
        assertEquals("Europe${nb}: 1 drapeau maîtrisé sur 44", TextesGeo.compteurFinLu(t, fin(1, maitrises = 1)))
    }
}
