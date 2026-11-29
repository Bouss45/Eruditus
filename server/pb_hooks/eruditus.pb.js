/// <reference path="../pb_data/types.d.ts" />

// Routes d'Eruditus (spec/serveur.md § 5) et commande d'import des questions (§ 8).
// Chaque gestionnaire tourne isolé : le code commun vit dans eruditus/, chargé par require().

routerAdd("GET", "/api/eruditus/v1/info", (e) => require(`${__hooks}/eruditus/comptes.js`).info(e))

routerAdd("POST", "/api/eruditus/v1/comptes", (e) => require(`${__hooks}/eruditus/comptes.js`).creer(e))
routerAdd("POST", "/api/eruditus/v1/comptes/recuperation", (e) => require(`${__hooks}/eruditus/comptes.js`).recuperer(e))
routerAdd("POST", "/api/eruditus/v1/comptes/deconnexion", (e) => require(`${__hooks}/eruditus/comptes.js`).deconnecter(e))
routerAdd("POST", "/api/eruditus/v1/comptes/suppression", (e) => require(`${__hooks}/eruditus/comptes.js`).supprimer(e))
routerAdd("POST", "/api/eruditus/v1/comptes/pseudo", (e) => require(`${__hooks}/eruditus/comptes.js`).changerPseudo(e))
routerAdd("POST", "/api/eruditus/v1/comptes/mot-de-passe", (e) => require(`${__hooks}/eruditus/comptes.js`).changerMotDePasse(e))

routerAdd("GET", "/api/eruditus/v1/moi", (e) => require(`${__hooks}/eruditus/classement.js`).moi(e))
routerAdd("GET", "/api/eruditus/v1/classement", (e) => require(`${__hooks}/eruditus/classement.js`).classement(e))
routerAdd("GET", "/api/eruditus/v1/classement/elo", (e) => require(`${__hooks}/eruditus/elo.js`).classement(e))

routerAdd("POST", "/api/eruditus/v1/parties", (e) => require(`${__hooks}/eruditus/parties.js`).creer(e))
routerAdd("POST", "/api/eruditus/v1/parties/{id}/question", (e) => require(`${__hooks}/eruditus/parties.js`).question(e))
routerAdd("POST", "/api/eruditus/v1/parties/{id}/reponse", (e) => require(`${__hooks}/eruditus/parties.js`).reponse(e))

routerAdd("GET", "/api/eruditus/v1/historique", (e) => require(`${__hooks}/eruditus/historique.js`).liste(e))
routerAdd("GET", "/api/eruditus/v1/historique/{id}", (e) => require(`${__hooks}/eruditus/historique.js`).detail(e))
// Identifiant vide (« /historique/ ») : même réponse que tout identifiant inconnu (D134).
routerAdd("GET", "/api/eruditus/v1/historique/{$}", (e) => require(`${__hooks}/eruditus/historique.js`).detail(e))
routerAdd("GET", "/api/eruditus/v1/elo/courbe", (e) => require(`${__hooks}/eruditus/historique.js`).courbe(e))

routerAdd("POST", "/api/eruditus/v1/avis", (e) => require(`${__hooks}/eruditus/avis.js`).envoyer(e))
routerAdd("POST", "/api/eruditus/v1/signalement", (e) => require(`${__hooks}/eruditus/signalement.js`).signaler(e))

// Salons en direct (spec/serveur.md § 5.7, D155) ; le code voyage dans le corps, jamais dans l'URL (D143).
routerAdd("POST", "/api/eruditus/v1/salons", (e) => require(`${__hooks}/eruditus/salons.js`).creer(e))
routerAdd("POST", "/api/eruditus/v1/salons/rejoindre", (e) => require(`${__hooks}/eruditus/salons.js`).rejoindre(e))
routerAdd("GET", "/api/eruditus/v1/salons/actuel", (e) => require(`${__hooks}/eruditus/salons.js`).actuel(e))
routerAdd("GET", "/api/eruditus/v1/salons/{id}", (e) => require(`${__hooks}/eruditus/salons.js`).lire(e))
// Identifiant vide (« /salons/ ») : même réponse que tout salon introuvable (D155).
routerAdd("GET", "/api/eruditus/v1/salons/{$}", (e) => require(`${__hooks}/eruditus/salons.js`).lire(e))
routerAdd("POST", "/api/eruditus/v1/salons/{id}/demarrer", (e) => require(`${__hooks}/eruditus/salons.js`).demarrer(e))
routerAdd("POST", "/api/eruditus/v1/salons/{id}/quitter", (e) => require(`${__hooks}/eruditus/salons.js`).quitter(e))
routerAdd("POST", "/api/eruditus/v1/salons/{id}/question", (e) => require(`${__hooks}/eruditus/salons.js`).question(e))
routerAdd("POST", "/api/eruditus/v1/salons/{id}/reponse", (e) => require(`${__hooks}/eruditus/salons.js`).reponse(e))
routerAdd("POST", "/api/eruditus/v1/salons/{id}/correction", (e) => require(`${__hooks}/eruditus/salons.js`).correction(e))

// Purge des salons finis, expirés ou fermés depuis 24 h (D142), première tâche planifiée
// d'Eruditus. Elle ne fait qu'appeler purgerSalons ; les tests passent par la commande.
cronAdd("eruditus_salons_purge", "*/10 * * * *", () => {
  require(`${__hooks}/eruditus/salons.js`).purgerSalons(Date.now())
})

// Connexion et renouvellement (API standard) : ni e-mail, ni visibilité, ni vérification dans le
// record renvoyé (D33, T7).
onRecordAuthRequest((e) => {
  e.record.hide("email", "emailVisibility", "verified")
  e.next()
}, "eruditus_joueurs")

// `pocketbase eruditus-questions <fichier>` : import de la banque, lancé par server/questions.sh
// sur la base du service en marche (les commandes n'appliquent pas les migrations).
$app.rootCmd.addCommand(new Command({
  use: "eruditus-questions <fichier>",
  short: "Importe ou met à jour la banque de questions d'Eruditus",
  run: (cmd, args) => {
    require(`${__hooks}/eruditus/questions.js`).commande(args)
  },
}))

// `pocketbase eruditus-salons-purge` : la même purge, à la demande (tests serveur, § 10).
$app.rootCmd.addCommand(new Command({
  use: "eruditus-salons-purge",
  short: "Supprime les salons finis, expirés ou fermés depuis 24 h",
  run: (cmd, args) => {
    require(`${__hooks}/eruditus/salons.js`).purgerSalons(Date.now())
  },
}))
