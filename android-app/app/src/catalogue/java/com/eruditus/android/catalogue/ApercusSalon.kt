package com.eruditus.android.catalogue

import androidx.compose.runtime.Composable
import com.eruditus.android.compte.TexteErreur
import com.eruditus.android.donnees.api.CorrectionSalon
import com.eruditus.android.donnees.api.EtapeSalon
import com.eruditus.android.donnees.api.EtatSalon
import com.eruditus.android.donnees.api.HoraireSalon
import com.eruditus.android.donnees.api.JoueurSalon
import com.eruditus.android.donnees.api.NomEtape
import com.eruditus.android.donnees.api.PlaceSalon
import com.eruditus.android.donnees.api.QuestionSalon
import com.eruditus.android.donnees.api.Salon
import com.eruditus.android.salon.EtatJouer
import com.eruditus.android.salon.ReponseSalon
import com.eruditus.android.salon.SalonEnCours
import com.eruditus.android.ui.ecrans.EcranAccueil
import com.eruditus.android.ui.ecrans.EcranClassementFinal
import com.eruditus.android.ui.ecrans.EcranJouerAPlusieurs
import com.eruditus.android.ui.ecrans.EcranSalleAttente
import com.eruditus.android.ui.ecrans.EcranSalonDirect
import com.eruditus.android.ui.ecrans.EtatAccueil
import com.eruditus.android.donnees.api.EloMoi
import com.eruditus.android.donnees.api.Moi

/*
 * Aperçus des salons en direct (spec/ecrans.md § 18), un par état des planches `Salon-Accueil`,
 * `Salon-Jouer`, `Salon-Attente`, `Salon-Direct` et `Salon-Final` ; sombre, clair et sombre à 200 %.
 * Les boîtes « Quitter le salon ? » et « Quitter la partie ? » (fenêtres à part) se voient dans le
 * catalogue et sur le téléphone. Les états viennent de classes de données : aucun réseau.
 */

private val rien: () -> Unit = {}
private val ignore: (String) -> Unit = {}

// Jouer à plusieurs ----------------------------------------------------------------------------

@ApercusGabarit
@Composable
fun ApercuSalonJouerRepos() = ApercuGabarit {
    EcranJouerAPlusieurs(EtatJouer(ouverture = false), ignore, rien, rien, rien, rien)
}

@ApercusGabarit
@Composable
fun ApercuSalonJouerCreation() = ApercuGabarit {
    EcranJouerAPlusieurs(EtatJouer(ouverture = false, creation = true), ignore, rien, rien, rien, rien)
}

@ApercusGabarit
@Composable
fun ApercuSalonJouerCodeSaisi() = ApercuGabarit {
    EcranJouerAPlusieurs(EtatJouer(code = "K7M4QX", ouverture = false), ignore, rien, rien, rien, rien)
}

@ApercusGabarit
@Composable
fun ApercuSalonJouerCodeInconnu() = ApercuGabarit {
    EcranJouerAPlusieurs(EtatJouer(code = "K7M4QZ", ouverture = false, erreur = TexteErreur.CodeInvalide), ignore, rien, rien, rien, rien)
}

@ApercusGabarit
@Composable
fun ApercuSalonJouerSalonComplet() = ApercuGabarit {
    EcranJouerAPlusieurs(EtatJouer(code = "K7M4QX", ouverture = false, erreur = TexteErreur.SalonComplet), ignore, rien, rien, rien, rien)
}

@ApercusGabarit
@Composable
fun ApercuSalonJouerTropDEssais() = ApercuGabarit {
    EcranJouerAPlusieurs(EtatJouer(code = "W9PB3T", ouverture = false, erreur = TexteErreur.CodeEssais), ignore, rien, rien, rien, rien)
}

@ApercusGabarit
@Composable
fun ApercuSalonJouerTropDeTentatives() = ApercuGabarit {
    EcranJouerAPlusieurs(EtatJouer(code = "K7M4QX", ouverture = false, message = TexteErreur.TropDeTentatives), ignore, rien, rien, rien, rien)
}

@ApercusGabarit
@Composable
fun ApercuSalonJouerOuverture() = ApercuGabarit {
    EcranJouerAPlusieurs(EtatJouer(), ignore, rien, rien, rien, rien)
}

@ApercusGabarit
@Composable
fun ApercuSalonJouerMiseAJour() = ApercuGabarit {
    EcranJouerAPlusieurs(EtatJouer(ouverture = false, misAJour = true), ignore, rien, rien, rien, rien)
}

// Accueil ----------------------------------------------------------------------------------------

@ApercusGabarit
@Composable
fun ApercuSalonAccueilFerme() = ApercuGabarit {
    EcranAccueil(
        EtatAccueil(Moi("Hibou_42", 42, EloMoi(1247, false, 0, 3, 18, false)), chargement = false, message = TexteErreur.SalonFerme),
        "Hibou_42", "1.0.12", rien, rien, rien, rien, rien,
    )
}

@ApercusGabarit
@Composable
fun ApercuSalonAccueilExpire() = ApercuGabarit {
    EcranAccueil(
        EtatAccueil(Moi("Hibou_42", 42, EloMoi(1247, false, 0, 3, 18, false)), chargement = false, message = TexteErreur.SalonExpire),
        "Hibou_42", "1.0.12", rien, rien, rien, rien, rien,
    )
}

// Salle d'attente ----------------------------------------------------------------------------------

private val PSEUDOS = listOf(
    "Hibou_42", "Hypatie", "LeBaronPerche", "MarieCurieDuDimanche", "Albatros", "tartine42", "Vercingetorix", "Zoe_L",
    "Quiz_Kid", "Penelope", "LaChouette", "Ornithorynque", "Cassiopee", "Bidule_9", "Margaux_R", "Sphinx", "Ptolemee",
    "Lulu_33", "Archimede", "Kiwi",
)

private val HORAIRE = HoraireSalon(demarreLe = null, annonceMs = 3_000, questionMs = 20_000, margeMs = 2_000, correctionMs = 10_000)
private val HORAIRE_DEMARRE = HORAIRE.copy(demarreLe = 1)

private fun joueurs(n: Int, moi: Int, repondus: Int? = null) = PSEUDOS.take(n).mapIndexed { i, p ->
    JoueurSalon(p, hote = i == 0, moi = i == moi, parti = false, repondu = repondus?.let { i < it })
}

private fun salon(
    joueurs: List<JoueurSalon>,
    etat: EtatSalon = EtatSalon.Attente,
    questions: Int = 10,
    classement: List<PlaceSalon> = emptyList(),
    etape: EtapeSalon = EtapeSalon(NomEtape.Attente, null, null, null),
) = Salon(
    id = "s4l0n00000abcde", etat = etat, code = "K7M4QX".takeIf { etat == EtatSalon.Attente }, hote = "Hibou_42",
    estHote = joueurs.any { it.hote && it.moi }, joueursMax = 20, nombreQuestions = questions,
    horaire = if (etat == EtatSalon.Attente) HORAIRE else HORAIRE_DEMARRE, etape = etape, maintenant = 0, joueurs = joueurs, classement = classement,
)

private fun attente(n: Int, moi: Int, demarrage: Boolean = false) = SalonEnCours(salon(joueurs(n, moi)), EtapeSalon(NomEtape.Attente, null, null, null), demarrage = demarrage)

@ApercusGabarit
@Composable
fun ApercuSalonAttenteHoteSeul() = ApercuGabarit {
    EcranSalleAttente(attente(1, 0), false, false, rien, rien, rien, rien, rien)
}

@ApercusGabarit
@Composable
fun ApercuSalonAttenteHote() = ApercuGabarit {
    EcranSalleAttente(attente(3, 0), false, false, rien, rien, rien, rien, rien)
}

@ApercusGabarit
@Composable
fun ApercuSalonAttenteDemarrage() = ApercuGabarit {
    EcranSalleAttente(attente(3, 0, demarrage = true), false, false, rien, rien, rien, rien, rien)
}

@ApercusGabarit
@Composable
fun ApercuSalonAttenteInvite() = ApercuGabarit {
    EcranSalleAttente(attente(3, 2), false, false, rien, rien, rien, rien, rien)
}

@ApercusGabarit
@Composable
fun ApercuSalonAttente20Joueurs() = ApercuGabarit {
    EcranSalleAttente(attente(20, 0), false, false, rien, rien, rien, rien, rien)
}

@ApercusGabarit
@Composable
fun ApercuSalonAttenteCodeCopie() = ApercuGabarit {
    EcranSalleAttente(attente(3, 0), false, true, rien, rien, rien, rien, rien)
}

@ApercusGabarit
@Composable
fun ApercuSalonAttenteQuitterHote() = ApercuGabarit {
    EcranSalleAttente(attente(3, 0), true, false, rien, rien, rien, rien, rien)
}

@ApercusGabarit
@Composable
fun ApercuSalonAttenteQuitterInvite() = ApercuGabarit {
    EcranSalleAttente(attente(3, 2), true, false, rien, rien, rien, rien, rien)
}

// Salon en direct -----------------------------------------------------------------------------------

private val CHOIX = listOf("René Magritte", "Max Ernst", "Salvador Dalí", "Joan Miró")
private const val ENONCE = "Qui a peint « La Persistance de la mémoire », le tableau aux montres molles ?"
private const val EXPLICATION = "Dalí a peint La Persistance de la mémoire en 1931. Il disait que les montres molles lui avaient été inspirées par un camembert coulant au soleil."

private fun question(numero: Int) = QuestionSalon(numero, 10, ENONCE, CHOIX, points = 3, debut = 0, fin = 20_000, maintenant = 0)

private fun place(rang: Int, pseudo: String, points: Int, moi: Boolean = false) = PlaceSalon(rang, pseudo, points, points / 3, moi, parti = false)

private val CLASSEMENT_DANS_LE_TOP = listOf(
    place(1, "Hypatie", 9), place(2, "LeBaronPerche", 7), place(3, "Hibou_42", 6, moi = true),
    place(4, "MarieCurieDuDimanche", 5), place(5, "Albatros", 4), place(6, "tartine42", 3),
)

private val CLASSEMENT_SOUS_LE_TOP = listOf(
    place(1, "Hypatie", 9), place(2, "LeBaronPerche", 7), place(3, "MarieCurieDuDimanche", 6), place(4, "Albatros", 5),
    place(5, "tartine42", 4), place(6, "Vercingetorix", 3), place(7, "Zoe_L", 2), place(8, "Hibou_42", 2, moi = true),
)

private val CLASSEMENT_FIN = listOf(
    place(1, "Hypatie", 24), place(2, "LeBaronPerche", 21), place(3, "MarieCurieDuDimanche", 19), place(4, "Albatros", 17),
    place(5, "tartine42", 16), place(6, "Vercingetorix", 14), place(7, "Hibou_42", 13, moi = true),
)

/** Une question du salon à 12 joueurs, [repondus] ont répondu ; [finMs] : le chrono, avec [maintenant] = 0. */
private fun direct(
    numero: Int = 3,
    nom: NomEtape = NomEtape.Question,
    finQuestionMs: Long = 14_000,
    finEtapeMs: Long? = null,
    repondus: Int = 7,
    reponse: ReponseSalon = ReponseSalon.Aucune,
    correction: CorrectionSalon? = null,
    classement: List<PlaceSalon> = emptyList(),
    perdue: Boolean = false,
    avecQuestion: Boolean = true,
) = SalonEnCours(
    salon = salon(joueurs(12, 0, repondus), EtatSalon.Demarre, classement = classement),
    etape = EtapeSalon(nom, numero, null, null),
    finEtapeMs = finEtapeMs,
    question = question(numero).takeIf { avecQuestion },
    finQuestionMs = finQuestionMs,
    reponse = reponse,
    correction = correction,
    perdue = perdue,
)

private fun correction(numero: Int, choix: Int?, avecExplication: Boolean = true) = CorrectionSalon(
    numero, choix, correcte = choix == 2, points = if (choix == 2) 3 else 0, bonneReponse = 2,
    explication = EXPLICATION.takeIf { avecExplication }, source = "MoMA, New York".takeIf { avecExplication },
    enonce = ENONCE, choixTextes = CHOIX,
)

@Composable
private fun Direct(e: SalonEnCours, maintenant: Long = 0) =
    EcranSalonDirect(e, maintenant, false, {}, rien, rien, rien)

@ApercusGabarit
@Composable
fun ApercuSalonDirectAnnonce() = ApercuGabarit {
    Direct(
        SalonEnCours(
            salon(joueurs(12, 0), EtatSalon.Demarre), EtapeSalon(NomEtape.Annonce, null, null, null), finEtapeMs = 3_000,
        ),
    )
}

@ApercusGabarit
@Composable
fun ApercuSalonDirectQuestion() = ApercuGabarit { Direct(direct()) }

@ApercusGabarit
@Composable
fun ApercuSalonDirectEnvoi() = ApercuGabarit { Direct(direct(finQuestionMs = 12_000, repondus = 8, reponse = ReponseSalon.Envoi(2))) }

@ApercusGabarit
@Composable
fun ApercuSalonDirectReponseEnvoyee() = ApercuGabarit { Direct(direct(finQuestionMs = 9_000, repondus = 9, reponse = ReponseSalon.Envoyee)) }

@ApercusGabarit
@Composable
fun ApercuSalonDirectTempsEcoule() = ApercuGabarit { Direct(direct(finQuestionMs = 0, repondus = 10)) }

@ApercusGabarit
@Composable
fun ApercuSalonDirectMarge() = ApercuGabarit { Direct(direct(nom = NomEtape.Marge, finQuestionMs = 0, repondus = 11)) }

@ApercusGabarit
@Composable
fun ApercuSalonDirectCorrectionJuste() = ApercuGabarit {
    Direct(direct(nom = NomEtape.Correction, finQuestionMs = 0, finEtapeMs = 8_000, correction = correction(3, 2), classement = CLASSEMENT_DANS_LE_TOP))
}

@ApercusGabarit
@Composable
fun ApercuSalonDirectCorrectionFausse() = ApercuGabarit {
    Direct(direct(nom = NomEtape.Correction, finQuestionMs = 0, finEtapeMs = 8_000, correction = correction(3, 0, avecExplication = false), classement = CLASSEMENT_SOUS_LE_TOP))
}

@ApercusGabarit
@Composable
fun ApercuSalonDirectCorrectionSansReponse() = ApercuGabarit {
    Direct(direct(numero = 10, nom = NomEtape.Correction, finQuestionMs = 0, finEtapeMs = 8_000, correction = correction(10, null), classement = CLASSEMENT_FIN))
}

/** Retour en pleine correction, aucune question reçue : l'énoncé et les 4 choix viennent de la correction (D149). */
@ApercusGabarit
@Composable
fun ApercuSalonDirectCorrectionAbsent() = ApercuGabarit {
    Direct(direct(nom = NomEtape.Correction, finQuestionMs = 0, finEtapeMs = 8_000, correction = correction(3, null), classement = CLASSEMENT_DANS_LE_TOP, avecQuestion = false))
}

@ApercusGabarit
@Composable
fun ApercuSalonDirectConnexionPerdue() = ApercuGabarit { Direct(direct(finQuestionMs = 11_000, perdue = true)) }

@ApercusGabarit
@Composable
fun ApercuSalonDirectRetourApresAbsence() = ApercuGabarit { Direct(direct(numero = 5, finQuestionMs = 6_000, repondus = 11)) }

@ApercusGabarit
@Composable
fun ApercuSalonDirectQuitter() = ApercuGabarit {
    EcranSalonDirect(direct(finQuestionMs = 12_000, repondus = 8), 0, true, {}, rien, rien, rien)
}

// Classement final ----------------------------------------------------------------------------------

private fun final(classement: List<PlaceSalon>, questions: Int = 10) =
    SalonEnCours(salon(joueurs(2, 0), EtatSalon.Fini, questions, classement), EtapeSalon(NomEtape.Fin, null, null, null))

@ApercusGabarit
@Composable
fun ApercuSalonFinalDeuxJoueurs() = ApercuGabarit {
    EcranClassementFinal(final(listOf(place(1, "Hypatie", 17), place(2, "Hibou_42", 13, moi = true))), rien)
}

@ApercusGabarit
@Composable
fun ApercuSalonFinalVingtJoueurs() = ApercuGabarit {
    val points = listOf(28, 26, 25, 23, 22, 21, 19, 18, 17, 16, 15, 14, 12, 11, 10, 9, 7, 6, 4, 2)
    EcranClassementFinal(final(PSEUDOS.mapIndexed { i, p -> place(i + 1, p, points[i], moi = p == "Hibou_42") }), rien)
}

@ApercusGabarit
@Composable
fun ApercuSalonFinalExAequo() = ApercuGabarit {
    EcranClassementFinal(
        final(
            listOf(
                place(1, "Hypatie", 24), place(2, "Hibou_42", 21, moi = true), place(2, "LeBaronPerche", 21), place(4, "MarieCurieDuDimanche", 19),
                place(5, "Albatros", 17), place(6, "tartine42", 16), place(7, "Vercingetorix", 14),
            ),
        ),
        rien,
    )
}

@ApercusGabarit
@Composable
fun ApercuSalonFinalJoueurParti() = ApercuGabarit {
    EcranClassementFinal(
        final(CLASSEMENT_FIN.map { if (it.pseudo == "Albatros") it.copy(parti = true) else it }),
        rien,
    )
}
