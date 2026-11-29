package com.eruditus.android.donnees.api

/*
 * Ce que l'app lit des salons en direct (spec/serveur.md § 5.7, D139 – D158). Les heures sont en
 * ms depuis l'epoch du serveur : l'app ne les compare jamais à l'heure du téléphone, elle les
 * convertit par `CalageHorloge`. Le serveur décide de tout ; ces objets ne portent jamais une
 * bonne réponse avant son heure (D149).
 */

/** `etat` du salon, calculé à l'heure du serveur ; lu **avant** [EtapeSalon.nom] (`AiguillageSalon`). */
enum class EtatSalon(val code: String) {
    Attente("attente"),
    Demarre("demarre"),
    Fini("fini"),
    Expire("expire"),
    Ferme("ferme"),
}

enum class NomEtape(val code: String) {
    Attente("attente"),
    Annonce("annonce"),
    Question("question"),
    Marge("marge"),
    Correction("correction"),
    Fin("fin"),
}

/** `horaire` : [demarreLe] nul en attente ; les durées en ms (D141). */
data class HoraireSalon(val demarreLe: Long?, val annonceMs: Long, val questionMs: Long, val margeMs: Long, val correctionMs: Long)

/** `etape` : [numero] nul hors question, marge et correction ; [debut] et [fin] nuls quand sans objet. */
data class EtapeSalon(val nom: NomEtape, val numero: Int?, val debut: Long?, val fin: Long?)

/** Un joueur : [repondu] nul hors de la question et de la marge en cours (D149). */
data class JoueurSalon(val pseudo: String, val hote: Boolean, val moi: Boolean, val parti: Boolean, val repondu: Boolean?)

/** Une ligne du classement du salon : [rang] donné par le serveur, ex æquo compris. */
data class PlaceSalon(val rang: Int, val pseudo: String, val points: Int, val bonnes: Int, val moi: Boolean, val parti: Boolean)

/** L'objet `salon`, même forme dans toutes les réponses ; [code] nul une fois démarré. */
data class Salon(
    val id: String,
    val etat: EtatSalon,
    val code: String?,
    val hote: String,
    val estHote: Boolean,
    val joueursMax: Int,
    val nombreQuestions: Int,
    val horaire: HoraireSalon,
    val etape: EtapeSalon,
    val maintenant: Long,
    val joueurs: List<JoueurSalon>,
    val classement: List<PlaceSalon>,
) {
    /** Le code est secret des membres : jamais dans un log. */
    override fun toString() = "Salon($id, $etat, ${etape.nom})"
}

/** `question` : [debut] et [fin] (fin du chrono, sans la marge) ; [maintenant] : l'heure du serveur à l'envoi. */
data class QuestionSalon(
    val numero: Int,
    val total: Int,
    val enonce: String,
    val choix: List<String>,
    val points: Int,
    val debut: Long,
    val fin: Long,
    val maintenant: Long,
)

/**
 * `correction` du compte : [choix] nul = sans réponse ; [explication] et [source] nulles s'il n'y en a pas (D97) ;
 * [enonce] et [choixTextes] (4 textes) : ceux de la question servie, nuls chez un ancien serveur (D22, D149).
 */
data class CorrectionSalon(
    val numero: Int,
    val choix: Int?,
    val correcte: Boolean,
    val points: Int,
    val bonneReponse: Int,
    val explication: String?,
    val source: String?,
    val enonce: String? = null,
    val choixTextes: List<String>? = null,
)

/** `POST /salons/{id}/correction` : la correction et le salon, classement compris. */
data class CorrectionLue(val correction: CorrectionSalon, val salon: Salon)
