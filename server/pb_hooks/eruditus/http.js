// Outils communs des routes : erreurs au format { status, message, data: { code } }, lecture
// stricte du corps, jeton exigé, transactions (spec/serveur.md § 5.3, § 6, D31).

const config = require(`${__hooks}/eruditus/config.js`)

const ERREURS = {
  requete_invalide: [400, "Requête invalide."],
  pseudo_invalide: [400, "3 à 20 caractères : lettres, chiffres et _ uniquement."],
  pseudo_reserve: [400, "Ce pseudo est réservé."],
  pseudo_pris: [400, "Ce pseudo est déjà pris."],
  pseudo_trop_recent: [409, "Tu as déjà changé de pseudo il y a moins de 24 heures."],
  mot_de_passe_invalide: [400, "8 à 71 caractères (moins avec des accents ou des emojis)."],
  code_incorrect: [400, "Pseudo ou code incorrect."],
  mot_de_passe_incorrect: [400, "Mot de passe incorrect."],
  choix_invalide: [400, "Choix invalide."],
  partie_introuvable: [404, "Partie introuvable."],
  partie_finie: [409, "Cette partie n'est plus en cours."],
  numero_invalide: [409, "Ce numéro n'est pas celui de la question en attente."],
  deja_repondu: [409, "Réponse déjà enregistrée pour ce numéro."],
  banque_insuffisante: [503, "Pas assez de questions actives."],
  avis_invalide: [400, "Ton avis doit faire 1 à 1000 caractères."],
  avis_trop_recent: [409, "Tu as déjà envoyé un avis il y a peu. Réessaie dans 10 minutes."],
  signalement_invalide: [400, "Motif ou commentaire invalide."],
  signalement_trop_frequent: [409, "Tu as signalé plusieurs questions. Réessaie plus tard."],
  salon_introuvable: [404, "Ce salon n'est plus disponible."],
  code_invalide: [400, "Ce code ne mène à aucun salon ouvert."],
  code_essais_trop_nombreux: [409, "Trop de codes essayés. Réessaie dans une heure."],
  salon_complet: [409, "Ce salon est complet."],
  pas_hote: [403, "Seul l'hôte du salon peut faire cela."],
  salon_demarre: [409, "Ce salon n'est plus en attente."],
  joueurs_insuffisants: [409, "Il faut au moins 2 joueurs pour démarrer."],
  etape_invalide: [409, "Pas à cette étape du salon."],
  reponse_fermee: [409, "Le temps de répondre à cette question est passé."],
  version_trop_ancienne: [403, "Mets à jour Eruditus pour jouer à plusieurs."],
  avis_indisponible: [503, "L'envoi d'avis ne marche pas pour le moment. Réessaie plus tard."],
}

/** Erreur Eruditus, écrite par `traiter` (PocketBase réécrirait le `data` d'une erreur levée). */
function erreur(code) {
  const [status, message] = ERREURS[code]
  return { estErreurEruditus: true, status, code, message }
}

function nonAutorise() {
  return { estErreurEruditus: true, status: 401, code: null, message: "The request requires valid record authorization token." }
}

/** Exécute le gestionnaire et écrit ses erreurs Eruditus ; toute autre erreur suit son cours. */
function traiter(e, gestionnaire) {
  try {
    return gestionnaire()
  } catch (err) {
    if (err && err.estErreurEruditus) {
      // Sérialisé ici : e.json écrit les clés dans un ordre qui change d'une réponse à l'autre, et
      // deux erreurs identiques doivent l'être octet pour octet (D134, T73).
      const corps = JSON.stringify({ status: err.status, message: err.message, data: err.code ? { code: err.code } : {} })
      return e.blob(err.status, "application/json; charset=UTF-8", toBytes(corps))
    }
    throw err
  }
}

/** Jeton de `eruditus_joueurs` exigé : absent, invalide ou d'une autre collection → 401 (D31). */
function joueur(e) {
  const auth = e.auth
  if (!auth || auth.collection().name !== "eruditus_joueurs") throw nonAutorise()
  return auth
}

/**
 * Corps JSON d'une route qui a une entrée : Content-Type JSON, 16 Ko au plus, un objet.
 * Sinon `requete_invalide`.
 */
function corps(e) {
  const type = String(e.request.header.get("Content-Type") || "").split(";")[0].trim().toLowerCase()
  if (type !== "application/json") throw erreur("requete_invalide")
  let texte
  try {
    const octets = toBytes(e.request.body, config.CORPS_MAX_OCTETS + 1)
    if (octets.length > config.CORPS_MAX_OCTETS) throw erreur("requete_invalide")
    texte = toString(octets)
  } catch (err) {
    throw erreur("requete_invalide")
  }
  let valeur
  try {
    valeur = JSON.parse(texte)
  } catch (_) {
    throw erreur("requete_invalide")
  }
  if (valeur === null || typeof valeur !== "object" || Array.isArray(valeur)) throw erreur("requete_invalide")
  return valeur
}

function present(objet, nom) {
  return Object.prototype.hasOwnProperty.call(objet, nom)
}

/** Champ texte obligatoire ; absent ou d'un autre type → `requete_invalide`. */
function texte(objet, nom) {
  if (!present(objet, nom) || typeof objet[nom] !== "string") throw erreur("requete_invalide")
  return objet[nom]
}

/**
 * Transaction : les vérifications et écritures de l'action d'un bloc (§ 6.1). Une erreur
 * Eruditus levée dedans annule tout et ressort telle quelle.
 */
function transaction(action) {
  let resultat
  let erreurEruditus = null
  try {
    $app.runInTransaction((app) => {
      try {
        resultat = action(app)
      } catch (err) {
        if (err && err.estErreurEruditus) erreurEruditus = err
        throw err
      }
    })
  } catch (err) {
    if (erreurEruditus) throw erreurEruditus
    throw err
  }
  return resultat
}

/** Nombre de caractères (points de code), comme PocketBase compte les longueurs. */
function nombreDeCaracteres(s) {
  let n = 0
  for (let i = 0; i < s.length; i++) {
    const c = s.charCodeAt(i)
    if (c >= 0xd800 && c <= 0xdbff && i + 1 < s.length) {
      const d = s.charCodeAt(i + 1)
      if (d >= 0xdc00 && d <= 0xdfff) i++
    }
    n++
  }
  return n
}

module.exports = { erreur, traiter, joueur, corps, present, texte, transaction, nombreDeCaracteres }
