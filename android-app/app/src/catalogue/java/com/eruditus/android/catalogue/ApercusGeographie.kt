package com.eruditus.android.catalogue

import android.content.res.Configuration
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.eruditus.android.geo.CompteContinent
import com.eruditus.android.geo.EtatGeographie
import com.eruditus.android.geo.EtatSessionDrapeaux
import com.eruditus.android.geo.FinSessionDrapeaux
import com.eruditus.android.geo.Pays
import com.eruditus.android.geo.QuestionDrapeau
import com.eruditus.android.ui.designsystem.components.Drapeau
import com.eruditus.android.ui.designsystem.components.HAUTEUR_DRAPEAU_MIN
import com.eruditus.android.ui.ecrans.EcranFinSessionDrapeaux
import com.eruditus.android.ui.ecrans.EcranGeographie
import com.eruditus.android.ui.ecrans.EcranSessionDrapeaux

/*
 * Aperçus du mode Géographie (spec/ecrans.md § 19), un par état des planches `Geo-Drapeau`,
 * `Geo-Continents`, `Geo-Session` et `Geo-Fin`. Sombre, clair, sombre à 200 %.
 */

private val rien: () -> Unit = {}

private fun pays(code: String, nom: String, region: String, capitale: String? = null, precision: String? = null, precisionDrapeau: String? = null, nonRectangulaire: Boolean = false) =
    Pays(code, nom, capitale, precision, region, precisionDrapeau, nonRectangulaire)

private val MEXIQUE = pays("MX", "Mexique", "ameriques", "Mexico")
private val AFGHANISTAN = pays("AF", "Afghanistan", "asie", "Kaboul", precisionDrapeau = "Drapeau des talibans, au pouvoir depuis 2021")
private val PALESTINE = pays("PS", "Palestine", "asie", precision = "statut contesté")
private val AFRIQUE_DU_SUD = pays("ZA", "Afrique du Sud", "afrique", "Pretoria", "administrative ; législative : Le Cap ; judiciaire : Bloemfontein")
private val JAPON = pays("JP", "Japon", "asie", "Tokyo")
private val SUISSE = pays("CH", "Suisse", "europe", "Berne", "ville fédérale")
private val QATAR = pays("QA", "Qatar", "asie", "Doha")
private val NEPAL = pays("NP", "Népal", "asie", "Katmandou", nonRectangulaire = true)
private val CONGO = pays("CD", "République démocratique du Congo", "afrique", "Kinshasa")

/**
 * La question [numero] d'une session, [bon] parmi les [noms] (à sa place dans l'ordre montré) ;
 * [choix] : la réponse donnée, null pendant la question.
 */
private fun session(bon: Pays, noms: List<String>, numero: Int, choix: Int? = null): EtatSessionDrapeaux {
    val q = QuestionDrapeau(bon, noms.map { if (it == bon.nom) bon else pays("XX", it, bon.region) })
    return EtatSessionDrapeaux(bon.region, List(10) { q }, emptyMap(), courante = numero - 1, choix = choix)
}

private val NOMS_MEXIQUE = listOf("Guatemala", "Mexique", "Pérou", "Équateur")

// --- Composant Drapeau ----------------------------------------------------------------------

/** Les états du `Drapeau`, comme sur la planche `Geo-Drapeau`, à 192 au repos. */
@Composable
fun ColumnScope.EtatsDrapeau() {
    Legende("Question (Mexique)", premiere = true)
    Drapeau("MX", "Drapeau à identifier")
    Legende("Corrigé : même image, seule la description change")
    Drapeau("MX", "Drapeau : Mexique")
    Legende("Carré (Suisse)")
    Drapeau("CH", "Drapeau à identifier")
}

/** Les formes difficiles : allongé, non rectangulaire, blanc. */
@Composable
fun ColumnScope.EtatsDrapeauFormes() {
    Legende("Allongé (Qatar)", premiere = true)
    Drapeau("QA", "Drapeau à identifier")
    Legende("Non rectangulaire (Népal), sans contour")
    Drapeau("NP", "Drapeau à identifier", nonRectangulaire = true)
    Legende("Blanc (Japon), contour sur l’image")
    Drapeau("JP", "Drapeau à identifier")
}

/** La hauteur minimale de 96 (200 %, D183) : l'image n'a plus que 62 de haut. */
@Composable
fun ColumnScope.EtatDrapeauMinimal() {
    Legende("Hauteur minimale, 96", premiere = true)
    Drapeau("MX", "Drapeau à identifier", hauteur = HAUTEUR_DRAPEAU_MIN)
}

@ApercusComposant
@Composable
fun ApercuDrapeau() = ApercuComposant { EtatsDrapeau() }

@ApercusComposant
@Composable
fun ApercuDrapeauFormes() = ApercuComposant { EtatsDrapeauFormes() }

@ApercusComposant
@Composable
fun ApercuDrapeauMinimal() = ApercuComposant { EtatDrapeauMinimal() }

// --- Géographie (§ 19.1) ---------------------------------------------------------------------

private fun geographie(vararg maitrises: Int) = EtatGeographie(
    maitrises.sum(),
    195,
    listOf("afrique" to 54, "ameriques" to 35, "asie" to 48, "europe" to 44, "oceanie" to 14)
        .mapIndexed { i, (region, total) -> CompteContinent(region, maitrises[i], total) },
)

@ApercusGabarit
@Composable
fun ApercuEcranGeographieDepart() = ApercuGabarit { EcranGeographie(geographie(0, 0, 0, 0, 0), rien) {} }

@ApercusGabarit
@ApercusGabaritClair200
@Composable
fun ApercuEcranGeographieEnCours() = ApercuGabarit { EcranGeographie(geographie(21, 30, 25, 32, 12), rien) {} }

@ApercusGabarit
@Composable
fun ApercuEcranGeographieToutMaitrise() = ApercuGabarit { EcranGeographie(geographie(54, 35, 48, 44, 14), rien) {} }

// --- Session (§ 19.2) ------------------------------------------------------------------------

@Composable
private fun Session(etat: EtatSessionDrapeaux) = ApercuGabarit { EcranSessionDrapeaux(etat, {}, rien, rien) }

@ApercusGabarit
@ApercusGabaritClair200
@Composable
fun ApercuEcranSessionQuestion() = Session(session(MEXIQUE, NOMS_MEXIQUE, 3))

@ApercusGabarit
@Composable
fun ApercuEcranSessionBonne() = Session(session(MEXIQUE, NOMS_MEXIQUE, 3, choix = 1))

@ApercusGabarit
@Composable
fun ApercuEcranSessionMauvaise() = Session(session(MEXIQUE, NOMS_MEXIQUE, 3, choix = 2))

@ApercusGabarit
@Composable
fun ApercuEcranSessionCapitalePrecisee() = Session(session(AFRIQUE_DU_SUD, listOf("Namibie", "Botswana", "Afrique du Sud", "Zimbabwe"), 5, choix = 2))

@ApercusGabarit
@Composable
fun ApercuEcranSessionPrecisionDrapeau() = Session(session(AFGHANISTAN, listOf("Pakistan", "Afghanistan", "Iran", "Ouzbékistan"), 7, choix = 0))

@ApercusGabarit
@Composable
fun ApercuEcranSessionDernier() = Session(session(PALESTINE, listOf("Jordanie", "Koweït", "Palestine", "Émirats arabes unis"), 10, choix = 2))

@ApercusGabarit
@Composable
fun ApercuEcranSessionCarre() = Session(session(SUISSE, listOf("Autriche", "Suisse", "Belgique", "Luxembourg"), 2))

@ApercusGabarit
@Composable
fun ApercuEcranSessionAllonge() = Session(session(QATAR, listOf("Bahreïn", "Oman", "Qatar", "Émirats arabes unis"), 4))

@ApercusGabarit
@Composable
fun ApercuEcranSessionNonRectangulaire() = Session(session(NEPAL, listOf("Bhoutan", "Bangladesh", "Sri Lanka", "Népal"), 6))

/** Les noms les plus longs : à 200 %, le drapeau à 96 et la zone des choix qui défile (D183). */
@ApercusGabarit
@Composable
fun ApercuEcranSessionNomsLongs() = Session(
    session(CONGO, listOf("République centrafricaine", "Sao Tomé-et-Principe", "République démocratique du Congo", "République du Congo"), 9),
)

/** Le Japon en clair : le contour sur le bord de l'image (D182), à 100 % et à 200 %. */
@Preview(name = "Clair", group = "Gabarits", locale = "fr", widthDp = 390, heightDp = HAUTEUR_ECRAN, uiMode = Configuration.UI_MODE_NIGHT_NO or Configuration.UI_MODE_TYPE_NORMAL)
@ApercusGabaritClair200
@Composable
fun ApercuEcranSessionJapon() = Session(session(JAPON, listOf("Corée du Sud", "Japon", "Chine", "Arabie saoudite"), 8))

// --- Fin de session (§ 19.3) -------------------------------------------------------------------

private val ESPAGNE = pays("ES", "Espagne", "europe", "Madrid")
private val PORTUGAL = pays("PT", "Portugal", "europe", "Lisbonne")

@ApercusGabarit
@Composable
fun ApercuEcranFinSessionNouveaux() = ApercuGabarit {
    EcranFinSessionDrapeaux(FinSessionDrapeaux("europe", 7, 10, listOf(ESPAGNE, PORTUGAL), 33, 44), rien, rien)
}

@ApercusGabarit
@Composable
fun ApercuEcranFinSessionSansNouveau() = ApercuGabarit {
    EcranFinSessionDrapeaux(FinSessionDrapeaux("europe", 1, 10, emptyList(), 32, 44), rien, rien)
}

/** Révision : l'Europe était maîtrisée, un drapeau raté ne l'est plus. */
@ApercusGabarit
@Composable
fun ApercuEcranFinSessionRevision() = ApercuGabarit {
    EcranFinSessionDrapeaux(FinSessionDrapeaux("europe", 9, 10, emptyList(), 43, 44), rien, rien)
}
