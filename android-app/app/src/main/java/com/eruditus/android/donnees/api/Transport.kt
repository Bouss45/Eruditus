package com.eruditus.android.donnees.api

import java.io.IOException

/** Accès d'une route (D30) : publique (jamais de jeton) ou à jeton. */
enum class Acces { Public, Jeton }

/**
 * Les routes que l'app appelle (spec/serveur.md § 5.1), seule liste du client (D52) : l'en-tête
 * `Authorization` n'est posé que sur les routes [Acces.Jeton]. `{id}` : l'identifiant de la
 * partie ou du salon, fait de lettres et de chiffres seulement (D67).
 */
enum class Route(val methode: String, val chemin: String, val acces: Acces) {
    Info("GET", "/api/eruditus/v1/info", Acces.Public),
    CreerCompte("POST", "/api/eruditus/v1/comptes", Acces.Public),
    Connexion("POST", "/api/collections/eruditus_joueurs/auth-with-password", Acces.Public),
    Renouvellement("POST", "/api/collections/eruditus_joueurs/auth-refresh", Acces.Jeton),
    Recuperation("POST", "/api/eruditus/v1/comptes/recuperation", Acces.Public),
    Deconnexion("POST", "/api/eruditus/v1/comptes/deconnexion", Acces.Jeton),
    Suppression("POST", "/api/eruditus/v1/comptes/suppression", Acces.Jeton),
    ChangementPseudo("POST", "/api/eruditus/v1/comptes/pseudo", Acces.Jeton),
    ChangementMotDePasse("POST", "/api/eruditus/v1/comptes/mot-de-passe", Acces.Jeton),
    Moi("GET", "/api/eruditus/v1/moi", Acces.Jeton),
    Classement("GET", "/api/eruditus/v1/classement/elo", Acces.Jeton),
    CreerPartie("POST", "/api/eruditus/v1/parties", Acces.Jeton),
    Question("POST", "/api/eruditus/v1/parties/{id}/question", Acces.Jeton),
    Reponse("POST", "/api/eruditus/v1/parties/{id}/reponse", Acces.Jeton),
    Avis("POST", "/api/eruditus/v1/avis", Acces.Jeton),
    Signalement("POST", "/api/eruditus/v1/signalement", Acces.Jeton),
    Historique("GET", "/api/eruditus/v1/historique", Acces.Jeton),
    HistoriqueDetail("GET", "/api/eruditus/v1/historique/{id}", Acces.Jeton),
    CourbeElo("GET", "/api/eruditus/v1/elo/courbe", Acces.Jeton),
    SalonCreer("POST", "/api/eruditus/v1/salons", Acces.Jeton),
    SalonRejoindre("POST", "/api/eruditus/v1/salons/rejoindre", Acces.Jeton),

    // `actuel` avant `{id}` : « actuel » est aussi un segment valable de `{id}` (spec/serveur.md § 5.7).
    SalonActuel("GET", "/api/eruditus/v1/salons/actuel", Acces.Jeton),
    SalonEtat("GET", "/api/eruditus/v1/salons/{id}", Acces.Jeton),
    SalonDemarrer("POST", "/api/eruditus/v1/salons/{id}/demarrer", Acces.Jeton),
    SalonQuitter("POST", "/api/eruditus/v1/salons/{id}/quitter", Acces.Jeton),
    SalonQuestion("POST", "/api/eruditus/v1/salons/{id}/question", Acces.Jeton),
    SalonReponse("POST", "/api/eruditus/v1/salons/{id}/reponse", Acces.Jeton),
    SalonCorrection("POST", "/api/eruditus/v1/salons/{id}/correction", Acces.Jeton),
}

/**
 * Version que l'app déclare au serveur, en-tête [ENTETE] (D162, D164) : le versionCode avec
 * `-Pnumero` (Releases), sinon [LOCALE], pour qu'un build local ne soit jamais en retard.
 */
object VersionDeclaree {
    const val ENTETE = "X-Eruditus-Version"
    const val LOCALE = 999_999_999

    fun de(versionCode: Int, numeroFourni: Boolean): Int = if (numeroFourni) versionCode else LOCALE
}

/** Une requête : [corps] JSON facultatif, [jeton] seulement pour une route à jeton, [version] la version déclarée. */
class Requete(val methode: String, val chemin: String, val corps: String?, val jeton: String?, val version: Int) {
    /** Jamais le jeton ni le corps (mot de passe) : rien de sensible ne doit finir dans un log (D26). */
    override fun toString() = "Requete($methode $chemin)"
}

class ReponseHttp(val statut: Int, val corps: String)

/**
 * L'appel n'a pas abouti. [connexionEtablie] faux : pas de réseau, nom introuvable, connexion
 * refusée, trop longue ou TLS refusé (texte réseau) ; vrai : connecté, mais pas de réponse dans le
 * délai (texte serveur, D53).
 */
class TransportEchoue(val connexionEtablie: Boolean, cause: Throwable? = null) : IOException(cause)

/** Envoie une requête au serveur et rend sa réponse, ou lève [TransportEchoue]. */
fun interface Transport {
    suspend fun envoyer(requete: Requete): ReponseHttp
}
