package com.eruditus.android.donnees.api

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.URLEncoder
import java.time.Instant
import java.time.format.DateTimeParseException

/** Ce que l'app retient d'une erreur (spec/serveur.md § 5.3, D53). */
sealed interface ErreurApi {
    /** Pas de connexion établie : « Pas de connexion », texte réseau. */
    data object Reseau : ErreurApi

    /** 5xx sans code, pas de réponse dans le délai, ou réponse qui n'est pas le JSON attendu. */
    data object Serveur : ErreurApi

    /** 401 : jeton absent, invalide ou expiré. */
    data object NonAutorise : ErreurApi

    /** 429 : limiteur (D23). */
    data object TropDeTentatives : ErreurApi

    /** Tout autre refus : [code] de `data.code`, ou null (connexion échouée, erreur standard). */
    data class Refus(val statut: Int, val code: String?) : ErreurApi
}

sealed interface Resultat<out T> {
    data class Ok<T>(val valeur: T) : Resultat<T>
    data class Echec(val erreur: ErreurApi) : Resultat<Nothing>
}

/**
 * Jeton et joueur rendus par la création, la connexion, le renouvellement ou la récupération. Des
 * routes standard de PocketBase, seuls `token` et `record.id` sont lus ([pseudo] nul,
 * spec/serveur.md § 5.1) ; [code] : le code de récupération, création et récupération seulement.
 */
data class SessionOuverte(val jeton: String, val idJoueur: String, val pseudo: String?, val code: String?) {
    override fun toString() = "SessionOuverte($idJoueur, $pseudo)"
}

/**
 * `GET /moi` : [score] : les bonnes réponses (D17) ; [elo] : l'Elo du joueur (D109). `rang` et
 * `classes` par points, toujours envoyés à l'app précédente, ne sont plus lus (D108).
 */
data class Moi(val pseudo: String, val score: Int, val elo: EloMoi)

/**
 * `elo` de `/moi` : [restantes] : réponses comptées qui manquent pour être classé ; [rang] nul
 * tant que [provisoire] ; [classes] : joueurs classés ; [revision] : toutes les questions lui ont
 * déjà été servies (D105, D109).
 */
data class EloMoi(val valeur: Int, val provisoire: Boolean, val restantes: Int, val rang: Int?, val classes: Int, val revision: Boolean)

/** Une ligne du classement : rang, pseudo, Elo, rien d'autre (spec/regles.md § 4, T30). */
data class Place(val rang: Int, val pseudo: String, val elo: Int)

/**
 * `GET /classement/elo` : [top] dans l'ordre et avec les rangs du serveur, 10 lignes au plus ;
 * [moi] nul tant que provisoire ; [classes] : nombre de joueurs classés ; [restantes] : réponses
 * qui manquent à `moi` pour être classé (D109).
 */
data class Classement(val top: List<Place>, val moi: Place?, val classes: Int, val restantes: Int = 0)

/**
 * `enjeu` d'une question servie (D128) : [niveau] de 1 à 5 (nul sans niveau ; une valeur hors plage
 * est écartée à l'affichage), [gain] et [perte] annoncés, nuls pour une question sans niveau ou déjà
 * vue. [illisible] : des chiffres mal formés, d'où une ligne sans chiffres (D22, D129).
 */
data class Enjeu(val niveau: Int?, val gain: Int?, val perte: Int?, val illisible: Boolean = false)

/** `elo` d'une correction (D128) : [variation] signée appliquée à la question, nulle si non comptée ; [illisible] : comme [Enjeu]. */
data class EloQuestion(val niveau: Int?, val variation: Int?, val illisible: Boolean = false)

/**
 * Une question servie (spec/serveur.md § 5.2), jamais avec sa bonne réponse (D16) : [numero] de 1
 * à [total], 4 [choix] dans l'ordre de la banque, [restantMs] de 0 à [delaiMs], d'où part le
 * compte à rebours de l'app (D66). [enjeu] : nul s'il est absent ou mal formé (D129).
 */
data class QuestionServie(
    val numero: Int,
    val total: Int,
    val enonce: String,
    val choix: List<String>,
    val delaiMs: Long,
    val restantMs: Long,
    val enjeu: Enjeu? = null,
)

/** `POST /parties` : l'identifiant de la partie et sa question 1. */
data class PartieCreee(val id: String, val question: QuestionServie)

/** Raison de la correction (D32) ; [Inconnue] : ajoutée par un serveur plus récent (D22, D67). */
enum class Raison(val code: String?) {
    Gagne("gagne"),
    DejaReussie("deja_reussie"),
    Fausse("fausse"),
    SansReponse("sans_reponse"),
    HorsDelai("hors_delai"),
    Inconnue(null),
}

/**
 * Correction d'une réponse : [choix] et [bonneReponse] de 0 à 3, [choix] nul = sans réponse ;
 * [explication] et [source] de la question, nulles quand elle n'en a pas (D96, D100).
 */
data class Correction(
    val numero: Int,
    val choix: Int?,
    val correcte: Boolean,
    val bonneReponse: Int,
    val horsDelai: Boolean,
    val raison: Raison,
    val explication: String? = null,
    val source: String? = null,
    val elo: EloQuestion? = null,
)

/** Bilan de la partie, après la dernière réponse : les [bonnes] réponses et l'Elo (D109). */
data class Bilan(val bonnes: Int, val elo: EloBilan)

/** `bilan.elo` : l'Elo après la partie, sa [variation], et [revision] : les 5 questions avaient déjà été servies (D105). */
data class EloBilan(val valeur: Int, val variation: Int, val revision: Boolean)

/** `POST /parties/{id}/reponse` : [bilan] nul avant la dernière question. */
data class ReponseCorrigee(val correction: Correction, val bilan: Bilan?)

/** Comment une partie de l'Historique s'est finie (D131) ; un `etat` inconnu vaut [Terminee] (D22). */
enum class FinPartie { Terminee, Abandonnee }

/**
 * `elo` d'une partie de l'Historique (D131) : [variation] : somme des écarts de ses questions
 * comptées, [valeur] : l'Elo après sa dernière question comptée ; nuls tous deux pour une partie
 * sans effet sur l'Elo.
 */
data class EloPartie(val variation: Int?, val valeur: Int?)

/** Une partie de la liste (D131) : [bonnes] sur [servies] questions servies. */
data class PartieListee(val id: String, val date: Instant, val fin: FinPartie, val bonnes: Int, val servies: Int, val elo: EloPartie)

/** `GET /historique` : 20 parties au plus, de la plus récente à la plus ancienne, et [suivant], le curseur opaque de la page d'après ou nul. */
data class PageHistorique(val parties: List<PartieListee>, val suivant: String?)

/** Un point de la courbe : l'Elo [elo] après la partie du [date] (D135). */
data class PointElo(val date: Instant, val elo: Int)

/** `GET /elo/courbe` (D135) : [depart] : l'Elo avant la plus ancienne partie tracée, nul sans point. */
data class CourbeLue(val depart: Int?, val points: List<PointElo>, val provisoire: Boolean) {
    /** Les valeurs du tracé : le départ, puis chaque partie. */
    val valeurs: List<Int> get() = listOfNotNull(depart) + points.map { it.elo }
}

/** `partie` d'un détail (D132) : comme [PartieListee], et [total] de questions de la partie. */
data class PartieDetail(val id: String, val date: Instant, val fin: FinPartie, val bonnes: Int, val servies: Int, val total: Int)

/** Ce qui est arrivé à une question servie (D132) ; `statut` inconnu : [QuestionRelue.statut] nul. */
enum class StatutQuestion(val code: String) {
    Juste("juste"),
    Fausse("fausse"),
    SansReponse("sans_reponse"),
    HorsDelai("hors_delai"),
    NonRepondue("non_repondue"),
}

/**
 * Ce que le serveur montre encore d'une question (D132) : [Complet] (`ok`) ; [Modifiee] et
 * [Retiree] : le verdict seul ; [Indisponible] : un `detail` inconnu, ou un `ok` sans énoncé ni
 * quatre choix (D22). [Complet.choixJoueur] et [Complet.bonneReponse] : 0 à 3, nuls s'ils sont
 * absents ; jamais envoyés pour une question non répondue (D134).
 */
sealed interface DetailQuestion {
    data class Complet(
        val enonce: String,
        val choix: List<String>,
        val choixJoueur: Int?,
        val bonneReponse: Int?,
        val explication: String?,
        val source: String?,
    ) : DetailQuestion

    data object Modifiee : DetailQuestion
    data object Retiree : DetailQuestion
    data object Indisponible : DetailQuestion
}

/** Une question du détail : [elo] porte `niveau` et `variation`, comme la correction (D128, D132). */
data class QuestionRelue(val numero: Int, val statut: StatutQuestion?, val elo: EloQuestion, val detail: DetailQuestion)

/** `GET /historique/{id}` (D132). */
data class DetailPartie(val partie: PartieDetail, val elo: EloPartie, val questions: List<QuestionRelue>)

/** `/info` (D21, D161) : [versionMinimale] bloque l'app, [versionMinimaleSalons] ferme les salons seulement. */
data class InfoServeur(val versionMinimale: Int, val versionMinimaleSalons: Int)

/**
 * Client de l'API Eruditus (D52), sans SDK. [jeton] donne le jeton de la session en cours ; il
 * n'est lu que pour une route à jeton, jamais pour une route publique (D30). Les champs inconnus
 * des réponses sont ignorés (D22).
 */
class ClientApi(
    private val transport: Transport,
    private val versionApp: Int = VersionDeclaree.LOCALE,
    private val jeton: () -> String?,
) {

    /** `versionMinimaleSalons` absent ou mal typé : 1000, `/info` reste lisible (D22). */
    suspend fun info(): Resultat<InfoServeur> = appeler(Route.Info) {
        val salons = (it?.get("versionMinimaleSalons") as? JsonPrimitive)?.takeUnless { p -> p.isString }?.intOrNull
        InfoServeur(entier(it, "versionMinimale"), salons ?: 1000)
    }

    suspend fun creerCompte(pseudo: String, motDePasse: String): Resultat<SessionOuverte> =
        appeler(Route.CreerCompte, buildJsonObject { put("pseudo", pseudo); put("motDePasse", motDePasse) }) {
            sessionEruditus(it)
        }

    suspend fun connexion(pseudo: String, motDePasse: String): Resultat<SessionOuverte> =
        appeler(Route.Connexion, buildJsonObject { put("identity", pseudo); put("password", motDePasse) }) {
            sessionStandard(it)
        }

    suspend fun renouveler(): Resultat<SessionOuverte> = appeler(Route.Renouvellement) { sessionStandard(it) }

    suspend fun recuperation(pseudo: String, code: String, nouveauMotDePasse: String): Resultat<SessionOuverte> =
        appeler(
            Route.Recuperation,
            buildJsonObject { put("pseudo", pseudo); put("code", code); put("nouveauMotDePasse", nouveauMotDePasse) },
        ) { sessionEruditus(it) }

    suspend fun deconnexion(): Resultat<Unit> = appeler(Route.Deconnexion) { }

    suspend fun suppression(motDePasse: String): Resultat<Unit> =
        appeler(Route.Suppression, buildJsonObject { put("motDePasse", motDePasse) }) { }

    /** Nouveau pseudo (D79) ; rend celui que le serveur a enregistré. */
    suspend fun changerPseudo(pseudo: String): Resultat<String> =
        appeler(Route.ChangementPseudo, buildJsonObject { put("pseudo", pseudo) }) { texte(objet(it, "joueur"), "pseudo") }

    /** Nouveau mot de passe (D81) ; rend le jeton neuf et le joueur, sans code (il ne change pas). */
    suspend fun changerMotDePasse(motDePasse: String, nouveauMotDePasse: String): Resultat<SessionOuverte> =
        appeler(
            Route.ChangementMotDePasse,
            buildJsonObject { put("motDePasse", motDePasse); put("nouveauMotDePasse", nouveauMotDePasse) },
        ) { reponse ->
            val joueur = objet(reponse, "joueur")
            SessionOuverte(texte(reponse, "token"), texte(joueur, "id"), texte(joueur, "pseudo"), null)
        }

    suspend fun moi(): Resultat<Moi> = appeler(Route.Moi) { reponse ->
        val joueur = objet(reponse, "joueur")
        val elo = objet(reponse, "elo")
        // `rang` est obligatoire, mais nul tant que provisoire (D112).
        val rang = elo["rang"] ?: throw ReponseIllisible()
        Moi(
            pseudo = texte(joueur, "pseudo"),
            score = entier(reponse, "score"),
            elo = EloMoi(
                valeur = entier(elo, "valeur"),
                provisoire = booleen(elo, "provisoire"),
                restantes = entier(elo, "restantes"),
                rang = if (rang is JsonNull) null else entierDe(rang),
                classes = entier(elo, "classes"),
                revision = booleen(elo, "revision"),
            ),
        )
    }

    /**
     * Le classement (D72). Seules les 10 premières lignes de `top` sont lues : un serveur plus
     * récent peut en envoyer plus (D22). Illisible seulement si un champ obligatoire manque ou a
     * le mauvais type.
     */
    suspend fun classement(): Resultat<Classement> = appeler(Route.Classement) { reponse ->
        val corps = reponse ?: throw ReponseIllisible()
        val top = corps["top"] as? JsonArray ?: throw ReponseIllisible()
        val moi = corps["moi"] ?: throw ReponseIllisible()
        Classement(
            top = top.take(TOP).map { place(it as? JsonObject ?: throw ReponseIllisible()) },
            moi = if (moi is JsonNull) null else place(moi as? JsonObject ?: throw ReponseIllisible()),
            classes = entier(corps, "classes"),
            restantes = entier(corps, "restantes"),
        )
    }

    /** Crée une partie (abandonne la précédente) et sert sa question 1. */
    suspend fun creerPartie(): Resultat<PartieCreee> = appeler(Route.CreerPartie) { reponse ->
        val partie = objet(reponse, "partie")
        val id = texte(partie, "id").takeIf { ID_PARTIE.matches(it) } ?: throw ReponseIllisible()
        PartieCreee(id, question(objet(reponse, "question")))
    }

    /** La question servie pas encore répondue, avec son temps restant, sinon la suivante. */
    suspend fun question(partie: String): Resultat<QuestionServie> =
        appeler(Route.Question, id = partie) { question(objet(it, "question")) }

    /** Envoie le choix (0 à 3) ou « sans réponse » ([choix] nul) pour la question [numero]. */
    suspend fun repondre(partie: String, numero: Int, choix: Int?): Resultat<ReponseCorrigee> =
        appeler(Route.Reponse, buildJsonObject { put("numero", numero); put("choix", choix) }, id = partie) { reponse ->
            val c = objet(reponse, "correction")
            val choisi = c["choix"]
            val bilan = reponse?.get("bilan")
            ReponseCorrigee(
                Correction(
                    numero = entier(c, "numero"),
                    choix = if (choisi == null || choisi is JsonNull) null else lettre(entierDe(choisi)),
                    correcte = booleen(c, "correcte"),
                    bonneReponse = lettre(entier(c, "bonneReponse")),
                    horsDelai = booleen(c, "horsDelai"),
                    raison = texteBrut(c, "raison").let { code -> Raison.entries.firstOrNull { it.code == code } ?: Raison.Inconnue },
                    explication = texteFacultatif(c, "explication"),
                    source = texteFacultatif(c, "source"),
                    elo = eloQuestion(c),
                ),
                if (bilan == null || bilan is JsonNull) {
                    null
                } else {
                    val b = bilan as? JsonObject ?: throw ReponseIllisible()
                    val elo = objet(b, "elo")
                    Bilan(entier(b, "bonnes"), EloBilan(entier(elo, "valeur"), entier(elo, "variation"), booleen(elo, "revision")))
                },
            )
        }

    /** Une page de l'Historique (D131) : la première, ou celle qui suit le curseur [avant] du serveur, rendu tel quel. */
    suspend fun historique(avant: String?): Resultat<PageHistorique> =
        appeler(Route.Historique, requete = avant?.takeIf { it.isNotEmpty() }?.let { "avant=" + URLEncoder.encode(it, "UTF-8") }) { reponse ->
            val corps = reponse ?: throw ReponseIllisible()
            val parties = corps["parties"] as? JsonArray ?: throw ReponseIllisible()
            PageHistorique(
                parties.map { partieListee(it as? JsonObject ?: throw ReponseIllisible()) },
                (corps["suivant"] as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotEmpty() }?.content,
            )
        }

    /** Le détail de la partie [id], terminée ou abandonnée (D132). */
    suspend fun detailPartie(id: String): Resultat<DetailPartie> = appeler(Route.HistoriqueDetail, id = id) { reponse ->
        val partie = objet(reponse, "partie")
        val questions = reponse?.get("questions") as? JsonArray ?: throw ReponseIllisible()
        DetailPartie(
            PartieDetail(
                texte(partie, "id"), date(partie), fin(partie), entier(partie, "bonnes"), entier(partie, "servies"), entier(partie, "total"),
            ),
            eloPartie(objet(reponse, "elo")),
            questions.map { questionRelue(it as? JsonObject ?: throw ReponseIllisible()) },
        )
    }

    /** La courbe de l'Elo (D135) : `depart` et chaque point sont obligatoires, comme `provisoire`. */
    suspend fun courbe(): Resultat<CourbeLue> = appeler(Route.CourbeElo) { reponse ->
        val corps = reponse ?: throw ReponseIllisible()
        val points = corps["points"] as? JsonArray ?: throw ReponseIllisible()
        CourbeLue(
            depart = presentEntierOuNul(corps, "depart"),
            points = points.map { p ->
                val o = p as? JsonObject ?: throw ReponseIllisible()
                PointElo(date(o), entier(o, "elo"))
            },
            provisoire = booleen(corps, "provisoire"),
        )
    }

    /**
     * Un avis (D87) : le [texte] déjà passé par la règle (D86), la version de l'app et celle
     * d'Android ; jamais de pseudo, le serveur le prend du jeton. Réponse `{}`, champs ignorés.
     */
    suspend fun envoyerAvis(texte: String, versionApp: String, android: String): Resultat<Unit> =
        appeler(Route.Avis, buildJsonObject { put("texte", texte); put("versionApp", versionApp); put("android", android) }) { }

    /**
     * Signaler la question [numero] de la [partie] (D119) : le serveur retrouve la question, l'app
     * n'en connaît aucun identifiant. [commentaire] déjà passé par la règle (D86), omis s'il est
     * vide. Réponse `{}`, champs ignorés.
     */
    suspend fun signalerQuestion(partie: String, numero: Int, motif: String, commentaire: String): Resultat<Unit> =
        appeler(
            Route.Signalement,
            buildJsonObject {
                put("partie", partie)
                put("numero", numero)
                put("motif", motif)
                if (commentaire.isNotEmpty()) put("commentaire", commentaire)
            },
        ) { }

    // Salons en direct (D139 – D158) --------------------------------------------------------------

    suspend fun creerSalon(): Resultat<Salon> = appeler(Route.SalonCreer) { salon(objet(it, "salon")) }

    suspend fun rejoindreSalon(code: String): Resultat<Salon> =
        appeler(Route.SalonRejoindre, buildJsonObject { put("code", code) }) { salon(objet(it, "salon")) }

    /** Le salon vivant du compte, ou nul (D158) : `salon` est obligatoire, nul permis. */
    suspend fun salonActuel(): Resultat<Salon?> = appeler(Route.SalonActuel) { reponse ->
        val s = reponse?.get("salon") ?: throw ReponseIllisible()
        if (s is JsonNull) null else salon(s as? JsonObject ?: throw ReponseIllisible())
    }

    suspend fun salon(id: String): Resultat<Salon> = appeler(Route.SalonEtat, id = id) { salon(objet(it, "salon")) }

    suspend fun demarrerSalon(id: String): Resultat<Salon> = appeler(Route.SalonDemarrer, id = id) { salon(objet(it, "salon")) }

    suspend fun quitterSalon(id: String): Resultat<Unit> = appeler(Route.SalonQuitter, id = id) { }

    /** La question [numero] du salon, servie à son début seulement ; jamais sa bonne réponse (D149). */
    suspend fun questionSalon(id: String): Resultat<QuestionSalon> = appeler(Route.SalonQuestion, id = id) { questionSalon(objet(it, "question")) }

    /** Envoie le choix (0 à 3) de la question [numero] ; la réponse est `{}`. */
    suspend fun repondreSalon(id: String, numero: Int, choix: Int): Resultat<Unit> =
        appeler(Route.SalonReponse, buildJsonObject { put("numero", numero); put("choix", choix) }, id = id) { }

    suspend fun correctionSalon(id: String, numero: Int): Resultat<CorrectionLue> =
        appeler(Route.SalonCorrection, buildJsonObject { put("numero", numero) }, id = id) { reponse ->
            val c = objet(reponse, "correction")
            val choisi = c["choix"]
            CorrectionLue(
                CorrectionSalon(
                    numero = entier(c, "numero"),
                    choix = if (choisi == null || choisi is JsonNull) null else lettre(entierDe(choisi)),
                    correcte = booleen(c, "correcte"),
                    points = entier(c, "points").takeIf { it >= 0 } ?: throw ReponseIllisible(),
                    bonneReponse = lettre(entier(c, "bonneReponse")),
                    explication = texteFacultatif(c, "explication"),
                    source = texteFacultatif(c, "source"),
                    enonce = texteFacultatif(c, "enonce"),
                    choixTextes = quatreTextes(c["choixTextes"]),
                ),
                salon(objet(reponse, "salon")),
            )
        }

    /**
     * Envoie la requête de [route] et lit sa réponse avec [lire] ; un champ attendu absent ou du
     * mauvais type rend [ErreurApi.Serveur] (réponse illisible, D53). [id] remplace `{id}` dans le
     * chemin : un identifiant qui n'est pas fait de lettres et de chiffres n'est jamais envoyé.
     */
    private suspend fun <T> appeler(
        route: Route,
        corps: JsonObject? = null,
        id: String? = null,
        requete: String? = null,
        lire: (JsonObject?) -> T,
    ): Resultat<T> {
        val chemin = if (id == null) {
            route.chemin
        } else {
            if (!ID_PARTIE.matches(id)) return Resultat.Echec(ErreurApi.Serveur)
            route.chemin.replace("{id}", id)
        }
        val envoyee = Requete(
            route.methode,
            if (requete == null) chemin else "$chemin?$requete",
            corps?.toString(),
            if (route.acces == Acces.Jeton) jeton() else null,
            versionApp,
        )
        val reponse = try {
            transport.envoyer(envoyee)
        } catch (e: TransportEchoue) {
            return Resultat.Echec(if (e.connexionEtablie) ErreurApi.Serveur else ErreurApi.Reseau)
        } catch (e: IOException) {
            return Resultat.Echec(ErreurApi.Reseau)
        }
        return when (val lue = interpreter(reponse)) {
            is Resultat.Echec -> lue
            is Resultat.Ok -> try {
                Resultat.Ok(lire(lue.valeur))
            } catch (e: ReponseIllisible) {
                Resultat.Echec(ErreurApi.Serveur)
            }
        }
    }

    private class ReponseIllisible : Exception()

    /** `salon` : tout est obligatoire sauf `code` (nul une fois démarré) ; un `etat` ou une étape inconnus : illisible. */
    private fun salon(o: JsonObject): Salon {
        val horaire = objet(o, "horaire")
        val etape = objet(o, "etape")
        return Salon(
            id = texte(o, "id").takeIf { ID_PARTIE.matches(it) } ?: throw ReponseIllisible(),
            etat = EtatSalon.entries.firstOrNull { it.code == texte(o, "etat") } ?: throw ReponseIllisible(),
            code = texteFacultatif(o, "code"),
            hote = texte(o, "hote"),
            estHote = booleen(o, "estHote"),
            joueursMax = entier(o, "joueursMax").takeIf { it >= 1 } ?: throw ReponseIllisible(),
            nombreQuestions = entier(o, "nombreQuestions").takeIf { it >= 1 } ?: throw ReponseIllisible(),
            horaire = HoraireSalon(
                demarreLe = presentLongOuNul(horaire, "demarreLe"),
                annonceMs = longDe(horaire["annonceMs"]),
                questionMs = longDe(horaire["questionMs"]),
                margeMs = longDe(horaire["margeMs"]),
                correctionMs = longDe(horaire["correctionMs"]),
            ),
            etape = EtapeSalon(
                nom = NomEtape.entries.firstOrNull { it.code == texte(etape, "nom") } ?: throw ReponseIllisible(),
                numero = presentEntierOuNul(etape, "numero"),
                debut = presentLongOuNul(etape, "debut"),
                fin = presentLongOuNul(etape, "fin"),
            ),
            maintenant = longDe(o["maintenant"]),
            joueurs = (o["joueurs"] as? JsonArray ?: throw ReponseIllisible()).map { joueurSalon(it as? JsonObject ?: throw ReponseIllisible()) },
            classement = (o["classement"] as? JsonArray ?: throw ReponseIllisible()).map { placeSalon(it as? JsonObject ?: throw ReponseIllisible()) },
        )
    }

    /** `repondu` : booléen ou nul, mais présent. */
    private fun joueurSalon(j: JsonObject): JoueurSalon {
        val repondu = j["repondu"] ?: throw ReponseIllisible()
        return JoueurSalon(
            pseudo = texte(j, "pseudo"),
            hote = booleen(j, "hote"),
            moi = booleen(j, "moi"),
            parti = booleen(j, "parti"),
            repondu = if (repondu is JsonNull) null else booleen(j, "repondu"),
        )
    }

    private fun placeSalon(p: JsonObject): PlaceSalon = PlaceSalon(
        rang = entier(p, "rang").takeIf { it >= 1 } ?: throw ReponseIllisible(),
        pseudo = texte(p, "pseudo"),
        points = entier(p, "points"),
        bonnes = entier(p, "bonnes"),
        moi = booleen(p, "moi"),
        parti = booleen(p, "parti"),
    )

    /** L'objet `question` d'un salon : 4 choix non vides, numéro de 1 au total ; `points`, `debut`, `fin` et `maintenant` obligatoires. */
    private fun questionSalon(q: JsonObject): QuestionSalon {
        val total = entier(q, "total").takeIf { it >= 1 } ?: throw ReponseIllisible()
        val choix = (q["choix"] as? JsonArray)?.takeIf { it.size == 4 } ?: throw ReponseIllisible()
        return QuestionSalon(
            numero = entier(q, "numero").takeIf { it in 1..total } ?: throw ReponseIllisible(),
            total = total,
            enonce = texte(q, "enonce"),
            choix = choix.map { element ->
                (element as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotEmpty() }?.content ?: throw ReponseIllisible()
            },
            points = entier(q, "points").takeIf { it >= 0 } ?: throw ReponseIllisible(),
            debut = longDe(q["debut"]),
            fin = longDe(q["fin"]),
            maintenant = longDe(q["maintenant"]),
        )
    }

    /** Un entier de 64 bits (une heure en ms depuis l'epoch dépasse un Int) : absent, nul ou texte → illisible. */
    private fun longDe(element: JsonElement?): Long =
        (element as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull ?: throw ReponseIllisible()

    private fun presentLongOuNul(parent: JsonObject, nom: String): Long? =
        parent[nom].let { if (it == null) throw ReponseIllisible() else if (it is JsonNull) null else longDe(it) }

    private fun objet(parent: JsonObject?, nom: String): JsonObject =
        parent?.get(nom) as? JsonObject ?: throw ReponseIllisible()

    private fun texte(parent: JsonObject?, nom: String): String =
        (parent?.get(nom) as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotEmpty() }?.content
            ?: throw ReponseIllisible()

    private fun entier(parent: JsonObject?, nom: String): Int = entierDe(parent?.get(nom))

    private fun entierDe(element: JsonElement?): Int =
        (element as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull ?: throw ReponseIllisible()

    /** Texte présent, vide permis (une raison inconnue reste lisible). */
    private fun texteBrut(parent: JsonObject?, nom: String): String =
        (parent?.get(nom) as? JsonPrimitive)?.takeIf { it.isString }?.content ?: throw ReponseIllisible()

    /** Texte facultatif (D100) : gardé entier s'il n'est pas blanc ; absent, null, d'un autre type ou blanc → null, jamais illisible. */
    private fun texteFacultatif(parent: JsonObject, nom: String): String? =
        (parent[nom] as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() }?.content

    private fun booleen(parent: JsonObject?, nom: String): Boolean =
        (parent?.get(nom) as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull ?: throw ReponseIllisible()

    /** Une ligne de classement : `rang` et `elo` entiers, `pseudo` texte ; les autres champs ignorés. */
    private fun place(ligne: JsonObject): Place = Place(entier(ligne, "rang"), texteBrut(ligne, "pseudo"), entier(ligne, "elo"))

    /** Entier ou nul, mais présent : une clé absente rend la réponse illisible (comme `rang` de `/moi`). */
    private fun presentEntierOuNul(parent: JsonObject, nom: String): Int? =
        parent[nom].let { if (it == null) throw ReponseIllisible() else if (it is JsonNull) null else entierDe(it) }

    /** Une date ISO 8601 UTC du serveur (`2026-11-22T10:00:00.123Z`). */
    private fun date(parent: JsonObject): Instant = try {
        Instant.parse(texte(parent, "date"))
    } catch (e: DateTimeParseException) {
        throw ReponseIllisible()
    }

    /** `etat` : un état inconnu vaut « terminée » (D22). */
    private fun fin(parent: JsonObject): FinPartie =
        if (texteBrut(parent, "etat") == "abandonnee") FinPartie.Abandonnee else FinPartie.Terminee

    private fun eloPartie(o: JsonObject): EloPartie = EloPartie(presentEntierOuNul(o, "variation"), presentEntierOuNul(o, "valeur"))

    private fun partieListee(p: JsonObject): PartieListee =
        PartieListee(texte(p, "id"), date(p), fin(p), entier(p, "bonnes"), entier(p, "servies"), eloPartie(objet(p, "elo")))

    /** Une question du détail : `numero`, `statut` et `detail` obligatoires, le reste facultatif et ignoré s'il est mal formé (D22). */
    private fun questionRelue(q: JsonObject): QuestionRelue {
        val statut = StatutQuestion.entries.firstOrNull { it.code == texteBrut(q, "statut") }
        val detail = when (texteBrut(q, "detail")) {
            "ok" -> if (statut == null) DetailQuestion.Indisponible else complet(q)
            "modifiee" -> DetailQuestion.Modifiee
            "retiree" -> DetailQuestion.Retiree
            else -> DetailQuestion.Indisponible
        }
        return QuestionRelue(entier(q, "numero"), statut, eloDe(q), detail)
    }

    /** `detail` `ok` : l'énoncé et quatre choix, sinon indisponible ; les autres champs, nuls s'ils manquent. */
    private fun complet(q: JsonObject): DetailQuestion {
        val enonce = (q["enonce"] as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotEmpty() }?.content
        val choix = (q["choix"] as? JsonArray)?.takeIf { it.size == 4 }?.map { element ->
            (element as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotEmpty() }?.content ?: return DetailQuestion.Indisponible
        }
        if (enonce == null || choix == null) return DetailQuestion.Indisponible
        return DetailQuestion.Complet(
            enonce, choix,
            choixJoueur = q["choixJoueur"].entier()?.takeIf { it in 0..3 },
            bonneReponse = q["bonneReponse"].entier()?.takeIf { it in 0..3 },
            explication = texteFacultatif(q, "explication"),
            source = texteFacultatif(q, "source"),
        )
    }

    /** Quatre textes non vides, sinon nul : ce que `choixTextes` n'est pas est traité comme absent (D22). */
    private fun quatreTextes(v: JsonElement?): List<String>? {
        val textes = (v as? JsonArray)?.map { (it as? JsonPrimitive)?.takeIf { p -> p.isString && p.content.isNotEmpty() }?.content }
        return textes?.takeIf { it.size == 4 && null !in it }?.filterNotNull()
    }

    /** Un indice de choix, de 0 à 3. */
    private fun lettre(valeur: Int): Int = valeur.takeIf { it in 0..3 } ?: throw ReponseIllisible()

    /** L'objet `question` : 4 choix non vides, numéro de 1 au total, temps restant de 0 au délai. */
    private fun question(q: JsonObject): QuestionServie {
        val total = entier(q, "total").takeIf { it >= 1 } ?: throw ReponseIllisible()
        val numero = entier(q, "numero").takeIf { it in 1..total } ?: throw ReponseIllisible()
        val choix = (q["choix"] as? JsonArray)?.takeIf { it.size == 4 } ?: throw ReponseIllisible()
        val delai = entier(q, "delaiMs").takeIf { it > 0 } ?: throw ReponseIllisible()
        val restant = entier(q, "restantMs").takeIf { it >= 0 } ?: throw ReponseIllisible()
        return QuestionServie(
            numero = numero,
            total = total,
            enonce = texte(q, "enonce"),
            choix = choix.map { element ->
                (element as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotEmpty() }?.content ?: throw ReponseIllisible()
            },
            delaiMs = delai.toLong(),
            restantMs = restant.coerceAtMost(delai).toLong(),
            enjeu = enjeu(q),
        )
    }

    /** `enjeu` : jamais illisible (D22, D129) ; absent, null ou d'un autre type → null, donc pas de ligne. */
    private fun enjeu(q: JsonObject): Enjeu? {
        val o = q["enjeu"] as? JsonObject ?: return null
        val gain = o["gain"]
        val perte = o["perte"]
        val lisible = entierOuNul(gain, positif = true) && entierOuNul(perte, positif = true) && (gain.estNul() == perte.estNul())
        return if (lisible) Enjeu(niveauLu(o), gain.entier(), perte.entier()) else Enjeu(niveauLu(o), null, null, illisible = true)
    }

    private fun eloQuestion(c: JsonObject): EloQuestion? = (c["elo"] as? JsonObject)?.let(::eloDe)

    /** `niveau` et `variation` d'un objet : jamais illisible (D22, D129) ; une variation mal formée laisse la ligne sans chiffres. */
    private fun eloDe(o: JsonObject): EloQuestion {
        val variation = o["variation"]
        return if (entierOuNul(variation, positif = false)) EloQuestion(niveauLu(o), variation.entier()) else EloQuestion(niveauLu(o), null, illisible = true)
    }

    private fun niveauLu(o: JsonObject): Int? = o["niveau"].entier()

    private fun JsonElement?.estNul() = this == null || this is JsonNull

    private fun JsonElement?.entier(): Int? = (this as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull

    /** Absent, null ou entier (≥ 0 si [positif]) : sinon le chiffre est illisible. */
    private fun entierOuNul(e: JsonElement?, positif: Boolean): Boolean =
        e.estNul() || e.entier()?.let { !positif || it >= 0 } == true

    /** `{ token, joueur: { id, pseudo }, codeRecuperation }` des routes Eruditus. */
    private fun sessionEruditus(reponse: JsonObject?): SessionOuverte {
        val joueur = objet(reponse, "joueur")
        return SessionOuverte(texte(reponse, "token"), texte(joueur, "id"), texte(joueur, "pseudo"), texte(reponse, "codeRecuperation"))
    }

    /** `{ token, record }` des routes standard : seuls `token` et `record.id` sont lus. */
    private fun sessionStandard(reponse: JsonObject?): SessionOuverte =
        SessionOuverte(texte(reponse, "token"), texte(objet(reponse, "record"), "id"), null, null)

    internal companion object {
        /** Lignes du classement affichées : le top 10 (spec/regles.md § 4). */
        const val TOP = 10

        /** Identifiant de partie de PocketBase : lettres et chiffres seulement (D67). */
        private val ID_PARTIE = Regex("^[A-Za-z0-9]{1,64}$")

        /**
         * Statut et corps → succès (objet JSON, ou rien pour un 204) ou erreur (D53) : 401 et 429 par
         * leur statut ; un `data.code` donne un refus précis ; sinon 4xx → refus sans code, tout le
         * reste (3xx, 5xx, 2xx qui n'est pas un objet JSON) → serveur.
         */
        fun interpreter(reponse: ReponseHttp): Resultat<JsonObject?> {
            val statut = reponse.statut
            return when {
                statut == 204 -> Resultat.Ok(null)
                statut in 200..299 -> objetJson(reponse.corps)?.let { Resultat.Ok(it) } ?: Resultat.Echec(ErreurApi.Serveur)
                statut == 401 -> Resultat.Echec(ErreurApi.NonAutorise)
                statut == 429 -> Resultat.Echec(ErreurApi.TropDeTentatives)
                else -> {
                    val code = ((objetJson(reponse.corps)?.get("data") as? JsonObject)?.get("code") as? JsonPrimitive)
                        ?.takeIf { it.isString && it.content.isNotEmpty() }?.content
                    when {
                        code != null -> Resultat.Echec(ErreurApi.Refus(statut, code))
                        statut in 400..499 -> Resultat.Echec(ErreurApi.Refus(statut, null))
                        else -> Resultat.Echec(ErreurApi.Serveur)
                    }
                }
            }
        }

        private fun objetJson(texte: String): JsonObject? = try {
            Json.parseToJsonElement(texte) as? JsonObject
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}
