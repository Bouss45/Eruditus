package com.eruditus.android.ui.ecrans

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import com.eruditus.android.R
import com.eruditus.android.geo.EtatGeographie
import com.eruditus.android.geo.EtatSessionDrapeaux
import com.eruditus.android.geo.FinSessionDrapeaux
import com.eruditus.android.geo.TextesGeo
import com.eruditus.android.partie.ReglesPartie
import com.eruditus.android.ui.designsystem.components.BoutonPrincipal
import com.eruditus.android.ui.designsystem.components.BoutonSecondaire
import com.eruditus.android.ui.designsystem.components.Drapeau
import com.eruditus.android.ui.designsystem.components.LigneAction
import com.eruditus.android.ui.designsystem.components.ListeGroupee
import com.eruditus.android.ui.designsystem.components.Statistique
import com.eruditus.android.ui.designsystem.components.Statistiques
import com.eruditus.android.ui.designsystem.templates.ChoixPartie
import com.eruditus.android.ui.designsystem.templates.GabaritInformation
import com.eruditus.android.ui.designsystem.templates.GabaritListe
import com.eruditus.android.ui.designsystem.templates.GabaritPartie
import com.eruditus.android.ui.designsystem.templates.QuestionPartie
import com.eruditus.android.ui.designsystem.theme.Eruditus

/*
 * Écrans du mode Géographie (spec/ecrans.md § 19) : Géographie, Session de drapeaux, Fin de
 * session. Sans serveur : rien ne charge, rien n'échoue, aucun message en haut.
 */

/** § 19.1 Géographie (D169) : « Drapeaux maîtrisés » sur 195, puis une ligne par continent, qui lance sa session. */
@Composable
fun EcranGeographie(etat: EtatGeographie, onRetour: () -> Unit, onContinent: (region: String) -> Unit) {
    val t = textes()
    val e = Eruditus.espacements
    GabaritListe(titre = stringResource(R.string.geo_titre), onRetour = onRetour) {
        Statistiques(
            listOf(
                Statistique(
                    TextesGeo.fraction(t, etat.maitrises, etat.total),
                    stringResource(R.string.geo_maitrises),
                    lecture = TextesGeo.totalLu(t, etat.maitrises, etat.total),
                ),
            ),
            Modifier.padding(top = e.icone),
        )
        ListeGroupee(Modifier.padding(top = e.section - e.blocs), enTete = stringResource(R.string.geo_par_continent)) {
            etat.continents.forEachIndexed { i, c ->
                LigneAction(
                    TextesGeo.continent(t, c.region),
                    onClick = { onContinent(c.region) },
                    separateur = i > 0,
                    valeur = TextesGeo.fraction(t, c.maitrises, c.total),
                    description = TextesGeo.continentLu(t, c),
                )
            }
        }
    }
}

/**
 * § 19.2 Session de drapeaux (D170, D171, D178, D183) : gabarit Partie sans chrono ; le `Drapeau`
 * fixe en haut, « Quel est ce pays ? », 4 noms ; la correction avec la capitale ; « Drapeau
 * suivant », ou « Voir le bilan » au 10e.
 */
@Composable
fun EcranSessionDrapeaux(etat: EtatSessionDrapeaux, onChoix: (Int) -> Unit, onBouton: () -> Unit, onFermer: () -> Unit) {
    val t = textes()
    val q = etat.question
    val etats = etat.etatsChoix
    val description = TextesGeo.drapeauLu(t, q.pays, etat.corrigee)
    GabaritPartie(
        compteur = TextesGeo.compteur(t, etat.numero, etat.total),
        restantMs = 0,
        totalMs = 1,
        chronoEnCours = false,
        chrono = false,
        question = QuestionPartie(
            numero = etat.numero,
            enonce = TextesGeo.question(t),
            choix = q.choix.mapIndexed { i, pays -> ChoixPartie(ReglesPartie.LETTRES[i].toString(), pays.nom, etats[i]) },
            resultat = if (etat.corrigee) TextesGeo.resultat(t, q.pays, etat.juste) else null,
            resultatsPossibles = TextesGeo.resultatsPossibles(t, q.pays),
            drapeau = { hauteur -> Drapeau(q.pays.code, description, hauteur = hauteur, nonRectangulaire = q.pays.nonRectangulaire) },
        ),
        onChoix = onChoix,
        bouton = TextesGeo.bouton(t, etat.derniere),
        boutonVisible = etat.corrigee,
        onBouton = onBouton,
        onFermer = onFermer,
    )
}

/** § 19.3 Fin de session (D174) : le score, les nouveaux maîtrisés s'il y en a, le compteur du continent. */
@Composable
fun EcranFinSessionDrapeaux(fin: FinSessionDrapeaux, onRejouer: () -> Unit, onContinents: () -> Unit) {
    val t = textes()
    GabaritInformation(
        titre = TextesGeo.titreFin(t, fin),
        secondaire = { BoutonSecondaire(stringResource(R.string.geo_continents), onContinents) },
        principal = { BoutonPrincipal(stringResource(R.string.resultat_rejouer), onRejouer) },
    ) {
        TextesGeo.nouveaux(t, fin)?.let { Text(it, style = Eruditus.typo.corps, color = Eruditus.couleurs.texte) }
        val lu = TextesGeo.compteurFinLu(t, fin)
        Text(
            TextesGeo.compteurFin(t, fin),
            modifier = Modifier.clearAndSetSemantics { contentDescription = lu },
            style = Eruditus.typo.corps,
            color = Eruditus.couleurs.texte,
        )
    }
}
