package com.eruditus.android.ui.ecrans

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.eruditus.android.R
import com.eruditus.android.compte.TexteErreur
import com.eruditus.android.donnees.api.CorrectionSalon
import com.eruditus.android.donnees.api.NomEtape
import com.eruditus.android.donnees.api.PlaceSalon
import com.eruditus.android.donnees.api.QuestionSalon
import com.eruditus.android.elo.LigneEnjeu
import com.eruditus.android.partie.ReglesPartie
import com.eruditus.android.partie.Verdict
import com.eruditus.android.salon.AttenteSalon
import com.eruditus.android.salon.EtatJouer
import com.eruditus.android.salon.LectureSalon
import com.eruditus.android.salon.ReglesSalon
import com.eruditus.android.salon.ReponseSalon
import com.eruditus.android.salon.SalonEnCours
import com.eruditus.android.salon.TextesSalon
import com.eruditus.android.ui.designsystem.components.Boite
import com.eruditus.android.ui.designsystem.components.BoutonDestructeur
import com.eruditus.android.ui.designsystem.components.BoutonPrincipal
import com.eruditus.android.ui.designsystem.components.BoutonSecondaire
import com.eruditus.android.ui.designsystem.components.ChargementEcran
import com.eruditus.android.ui.designsystem.components.Champ
import com.eruditus.android.ui.designsystem.components.CodeRecuperation
import com.eruditus.android.ui.designsystem.components.EtatChoix
import com.eruditus.android.ui.designsystem.components.GenreMessage
import com.eruditus.android.ui.designsystem.components.GenreResultat
import com.eruditus.android.ui.designsystem.components.Indicateur
import com.eruditus.android.ui.designsystem.components.LigneClassement
import com.eruditus.android.ui.designsystem.components.LigneInfo
import com.eruditus.android.ui.designsystem.components.ListeGroupee
import com.eruditus.android.ui.designsystem.components.Message
import com.eruditus.android.ui.designsystem.components.Resultat
import com.eruditus.android.ui.designsystem.components.SeparateurPoints
import com.eruditus.android.ui.designsystem.templates.AnnoncePartie
import com.eruditus.android.ui.designsystem.templates.ChoixPartie
import com.eruditus.android.ui.designsystem.templates.GabaritFormulaire
import com.eruditus.android.ui.designsystem.templates.GabaritListe
import com.eruditus.android.ui.designsystem.templates.GabaritPartie
import com.eruditus.android.ui.designsystem.templates.QuestionPartie
import com.eruditus.android.ui.designsystem.theme.Eruditus
import com.eruditus.android.ui.designsystem.theme.Icones

/*
 * Écrans des salons en direct (spec/ecrans.md § 18, D139 – D158) : Jouer à plusieurs, Salle
 * d'attente, Salon en direct, Classement final. Des gabarits et des composants du design system,
 * rien d'autre ; le serveur décide de tout, ces écrans n'affichent que l'état tenu par
 * `DeroulementSalon`.
 */

private val clavierCode = KeyboardOptions(
    capitalization = KeyboardCapitalization.Characters,
    autoCorrectEnabled = false,
    keyboardType = KeyboardType.Ascii,
    imeAction = ImeAction.Done,
)

/** La connexion perdue : un message info en haut, sous la barre (§ 18.4). */
@Composable
private fun SalonEnCours.messageConnexion(): Message? =
    Message(stringResource(R.string.salon_connexion_perdue), GenreMessage.Info).takeIf { perdue }

/**
 * § 18.1 Jouer à plusieurs : le code d'un ami, « Rejoindre » dessous, « Créer un salon » dans la zone
 * du bas. [EtatJouer.ouverture] : un salon vivant est cherché, indicateur centré.
 */
@Composable
fun EcranJouerAPlusieurs(
    etat: EtatJouer,
    onCode: (String) -> Unit,
    onRejoindre: () -> Unit,
    onCreer: () -> Unit,
    onMettreAJour: () -> Unit,
    onRetour: () -> Unit,
) {
    GabaritFormulaire(
        titre = stringResource(R.string.salon_jouer_titre),
        onRetour = onRetour,
        message = etat.message.enMessage(),
        action = {
            if (etat.misAJour) {
                BoutonPrincipal(stringResource(R.string.mise_a_jour_action), onMettreAJour)
            } else if (!etat.ouverture) {
                BoutonPrincipal(stringResource(R.string.salon_creer), onCreer, chargement = etat.creation, actif = !etat.rejoint)
            }
        },
    ) {
        if (etat.misAJour) {
            Text(stringResource(R.string.salon_mise_a_jour), style = Eruditus.typo.corps, color = Eruditus.couleurs.texteSecondaire)
        } else if (etat.ouverture) {
            ChargementEcran(Modifier.weight(1f))
        } else {
            Text(stringResource(R.string.salon_jouer_texte), style = Eruditus.typo.corps, color = Eruditus.couleurs.texteSecondaire)
            Champ(
                valeur = etat.code,
                onValeurChange = onCode,
                libelle = stringResource(R.string.salon_champ_code),
                modifier = Modifier.padding(top = Eruditus.espacements.icone),
                erreur = etat.erreur?.texte(),
                actif = !etat.envoi,
                optionsClavier = clavierCode,
                actionsClavier = envoiAuClavier(etat.rejoindreActif, onRejoindre),
            )
            BoutonSecondaire(stringResource(R.string.salon_rejoindre), onRejoindre, chargement = etat.rejoint, actif = etat.rejoindreActif || etat.rejoint)
            Spacer(Modifier.weight(1f))
        }
    }
}

/**
 * § 18.2 Salle d'attente : le code du salon et « Copier », la liste des joueurs, les réglages ; zone du
 * bas : « Démarrer » (l'hôte) ou l'attente du lancement. [quitter] : la boîte « Quitter le salon ? » ;
 * [copie] : « Code copié. » (Android 12 et moins).
 */
@Composable
fun EcranSalleAttente(
    e: SalonEnCours,
    quitter: Boolean,
    copie: Boolean,
    onCopier: () -> Unit,
    onDemarrer: () -> Unit,
    onFermer: () -> Unit,
    onRester: () -> Unit,
    onQuitter: () -> Unit,
) {
    val t = textes()
    val s = e.salon
    val joueurs = s.joueurs.filter { !it.parti }
    GabaritListe(
        titre = stringResource(R.string.salon_attente_titre),
        onRetour = onFermer,
        fermer = true,
        message = if (copie) Message(stringResource(R.string.code_copie)) else e.messageConnexion(),
        bas = {
            if (s.estHote) {
                val seul = joueurs.size < 2
                val note = e.erreur ?: TexteErreur.SalonJoueurs.takeIf { seul }
                note?.let { Text(it.texte(), style = Eruditus.typo.corps, color = Eruditus.couleurs.texteSecondaire) }
                BoutonPrincipal(stringResource(R.string.salon_demarrer), onDemarrer, chargement = e.demarrage, actif = !seul || e.demarrage)
            } else {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = Eruditus.tailles.bouton),
                    horizontalArrangement = Arrangement.spacedBy(Eruditus.espacements.blocs, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Indicateur(Eruditus.couleurs.texteSecondaire)
                    Text(stringResource(R.string.salon_attente_hote, s.hote), style = Eruditus.typo.corps, color = Eruditus.couleurs.texteSecondaire)
                }
            }
        },
    ) {
        s.code?.let { code ->
            CodeRecuperation(code, Modifier.padding(top = Eruditus.espacements.icone), salon = true)
            BoutonSecondaire(stringResource(R.string.code_copier), onCopier, petit = true, icone = Icones.Copier)
        }
        Text(stringResource(R.string.salon_partage), style = Eruditus.typo.corps, color = Eruditus.couleurs.texte)
        ListeGroupee(Modifier.padding(top = Eruditus.espacements.groupe + Eruditus.espacements.decalage), enTete = TextesSalon.joueurs(t, joueurs.size, s.joueursMax)) {
            joueurs.forEachIndexed { i, j ->
                val valeur = listOfNotNull(
                    stringResource(R.string.salon_hote).takeIf { j.hote },
                    stringResource(R.string.salon_toi).takeIf { j.moi },
                ).joinToString(" · ")
                LigneInfo(j.pseudo, valeur, separateur = i > 0)
            }
        }
        Text(
            TextesSalon.reglages(t, s.nombreQuestions, s.horaire.questionMs),
            style = Eruditus.typo.corps,
            color = Eruditus.couleurs.texteSecondaire,
        )
        Spacer(Modifier.weight(1f))
    }
    Boite(
        visible = quitter,
        onFermer = onRester,
        titre = stringResource(R.string.salon_quitter_titre),
        texte = stringResource(if (s.estHote) R.string.salon_quitter_hote else R.string.salon_quitter_invite),
        actions = {
            BoutonSecondaire(stringResource(R.string.salon_rester), onRester)
            BoutonDestructeur(stringResource(R.string.salon_quitter), onQuitter)
        },
    )
}

/**
 * § 18.3 Salon en direct, gabarit Partie : l'annonce, la question et son chrono commun, la marge, la
 * correction avec le classement du salon. [maintenant] : l'horloge monotone à chaque image, d'où
 * viennent le chrono et les secondes avant la suite (D141). La zone du bas n'a jamais de bouton.
 */
@Composable
fun EcranSalonDirect(
    e: SalonEnCours,
    maintenant: Long,
    quitter: Boolean,
    onChoix: (Int) -> Unit,
    onFermer: () -> Unit,
    onRester: () -> Unit,
    onQuitter: () -> Unit,
) {
    val t = textes()
    val s = e.salon
    val q = e.question
    val c = e.correction
    val total = s.nombreQuestions
    val numero = q?.numero ?: c?.numero ?: e.etape.numero ?: 1
    val delai = q?.let { it.fin - it.debut } ?: s.horaire.questionMs
    val restant = when {
        c != null -> 0L
        q == null -> delai
        else -> ((e.finQuestionMs ?: 0L) - maintenant).coerceIn(0L, delai)
    }
    val ouverte = q != null && c == null && restant > 0 && e.etape.nom == NomEtape.Question && e.etape.numero == q.numero
    val lecture = c?.let(LectureSalon::correction)
    val texte = LectureSalon.texte(c, q)
    val etats: List<EtatChoix> = when {
        lecture != null -> lecture.etats
        e.reponse is ReponseSalon.Envoi -> List(4) { if (it == e.reponse.choix) EtatChoix.Envoi else EtatChoix.Verrouille }
        e.reponse == ReponseSalon.Aucune && ouverte -> List(4) { EtatChoix.Neutre }
        else -> List(4) { EtatChoix.Verrouille }
    }
    val attente = LectureSalon.attente(e, maintenant)?.let {
        stringResource(
            when (it) {
                AttenteSalon.ReponseEnvoyee -> R.string.salon_reponse_envoyee
                AttenteSalon.TempsEcoule -> R.string.partie_temps_ecoule
                AttenteSalon.Correction -> R.string.salon_correction_en_cours
            },
        )
    }
    val points = q?.points ?: 0
    GabaritPartie(
        compteur = stringResource(R.string.partie_compteur, numero, total),
        restantMs = restant,
        totalMs = delai,
        chronoEnCours = q != null && c == null && restant > 0,
        question = QuestionPartie(
            numero = numero,
            enonce = texte?.enonce.orEmpty(),
            choix = texte?.choix?.mapIndexed { i, libelle -> ChoixPartie(ReglesPartie.LETTRES[i].toString(), libelle, etats[i]) }.orEmpty(),
            resultat = if (c != null && lecture != null) resultatSalon(t, c, lecture.verdict, lecture.lettreDetail, texte?.choix, s.classement) else null,
            resultatsPossibles = if (q != null) resultatsPossibles(t, q) else emptyList(),
            explication = c?.explication,
            source = c?.source?.let { stringResource(R.string.partie_source, it) },
            attente = attente,
            suite = if (c != null) ({ ClassementDuSalon(t, s.classement) }) else null,
            annonce = if (q == null && c == null) annonceDuSalon(t, e, maintenant) else null,
        ),
        onChoix = onChoix,
        bouton = "",
        boutonVisible = false,
        onBouton = {},
        onFermer = onFermer,
        message = e.messageConnexion(),
        enjeu = q?.let { LigneEnjeu(TextesSalon.enjeu(t, it.points), TextesSalon.questionLue(t, it.numero, total, it.points)) },
        enjeuReserve = listOf(TextesSalon.enjeu(t, points.coerceAtLeast(3))),
        texteBas = when {
            c != null -> TextesSalon.suite(t, LectureSalon.secondesAvantLaSuite(e, maintenant), derniere = numero >= total)
            q == null -> ""
            else -> TextesSalon.reponses(t, s.joueurs).orEmpty()
        },
    )
    Boite(
        visible = quitter,
        onFermer = onRester,
        titre = stringResource(R.string.salon_partie_quitter_titre),
        texte = stringResource(R.string.salon_partie_quitter_texte),
        actions = {
            BoutonSecondaire(stringResource(R.string.salon_rester), onRester)
            BoutonDestructeur(stringResource(R.string.salon_quitter), onQuitter)
        },
    )
}

/** « La partie commence » et le compte 3, 2, 1 ; le compte s'efface quand l'annonce est finie. */
@Composable
private fun annonceDuSalon(t: Textes, e: SalonEnCours, maintenant: Long): AnnoncePartie {
    val compte = if (e.etape.nom == NomEtape.Annonce) ReglesSalon.secondes((e.finEtapeMs ?: maintenant) - maintenant).coerceAtLeast(1).toString() else ""
    val titre = stringResource(R.string.salon_annonce)
    return AnnoncePartie(titre, compte, titre)
}

/**
 * La ligne de résultat d'une correction commune : « Bonne réponse ! +3 points », « Mauvaise réponse. »
 * ou « Sans réponse. » avec « La bonne réponse était C. » ; pour TalkBack, la bonne réponse avec son
 * texte, puis mon rang (« Tu es 3e sur 12, 7 points »).
 */
private fun resultatSalon(
    t: Textes,
    c: CorrectionSalon,
    verdict: Verdict,
    lettre: Char?,
    choix: List<String>?,
    classement: List<PlaceSalon>,
): Resultat {
    val texte = t.texte(
        when (verdict) {
            Verdict.Bonne -> R.string.partie_bonne_reponse
            Verdict.Fausse -> R.string.partie_fausse
            Verdict.TempsEcoule -> R.string.salon_sans_reponse
        },
    )
    val genre = when (verdict) {
        Verdict.Bonne -> GenreResultat.Bonne
        Verdict.Fausse -> GenreResultat.Fausse
        Verdict.TempsEcoule -> GenreResultat.TempsEcoule
    }
    val detail = if (lettre == null) TextesSalon.gain(t, c.points) else t.texte(R.string.partie_detail, lettre.toString())
    val lue = if (lettre != null && choix != null) t.texte(R.string.partie_annonce, texte, lettre.toString(), choix[c.bonneReponse]) else "$texte $detail"
    val moi = classement.firstOrNull { it.moi }
    val rang = moi?.let { TextesSalon.monRang(t, it.rang, classement.size, it.points) }
    return Resultat(genre, texte, detail, annonce = listOfNotNull(lue, rang).joinToString(" "))
}

/** Toutes les lignes que peut donner la question, pour réserver la place de la plus longue (DESIGN.md § 8). */
private fun resultatsPossibles(t: Textes, q: QuestionSalon): List<Resultat> = listOf(
    Resultat(GenreResultat.Fausse, t.texte(R.string.partie_fausse), t.texte(R.string.partie_detail, "C")),
    Resultat(GenreResultat.TempsEcoule, t.texte(R.string.salon_sans_reponse), t.texte(R.string.partie_detail, "C")),
    Resultat(GenreResultat.Bonne, t.texte(R.string.partie_bonne_reponse), TextesSalon.gain(t, q.points)),
)

/** Sous la correction : « Classement », les 5 premiers, et ma ligne sous un `SeparateurPoints` si je suis plus bas. */
@Composable
private fun ColumnScope.ClassementDuSalon(t: Textes, places: List<PlaceSalon>) {
    val (top, moi) = LectureSalon.extraitDuClassement(places)
    if (top.isEmpty()) return
    ListeGroupee(Modifier.padding(top = Eruditus.espacements.groupe), enTete = stringResource(R.string.salon_classement)) {
        top.forEachIndexed { i, p -> LigneDuSalon(t, p, separateur = i > 0) }
    }
    moi?.let {
        SeparateurPoints()
        ListeGroupee(teintee = true) { LigneDuSalon(t, it) }
    }
}

@Composable
private fun LigneDuSalon(t: Textes, p: PlaceSalon, separateur: Boolean = false) {
    val l = TextesSalon.ligne(t, p)
    LigneClassement(
        rang = l.rang,
        pseudo = l.pseudo,
        nombre = l.nombre,
        description = l.description,
        unite = l.unite,
        moi = l.moi,
        separateur = separateur,
        note = stringResource(R.string.salon_lu_parti).takeIf { l.parti },
    )
}

/**
 * § 18.5 Classement final : tous les joueurs, un joueur parti garde sa ligne (« parti »), le pied
 * « 10 questions · 12 joueurs », puis « Retour à l'Accueil » dans la zone du bas.
 */
@Composable
fun EcranClassementFinal(e: SalonEnCours, onAccueil: () -> Unit) {
    val t = textes()
    val s = e.salon
    GabaritListe(
        titre = stringResource(R.string.salon_final_titre),
        onRetour = onAccueil,
        fermer = true,
        message = e.messageConnexion(),
        pied = TextesSalon.pied(t, s.nombreQuestions, s.classement.size),
        piedSousLaListe = true,
        bas = { BoutonPrincipal(stringResource(R.string.salon_final_accueil), onAccueil) },
    ) {
        ListeGroupee {
            s.classement.forEachIndexed { i, p -> LigneDuSalon(t, p, separateur = i > 0) }
        }
        Spacer(Modifier.weight(1f))
    }
}
