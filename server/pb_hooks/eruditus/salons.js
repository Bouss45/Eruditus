// Salons en direct (spec/regles.md § 11, spec/serveur.md § 5.7). L'horaire se calcule à chaque
// requête depuis `demarre_le` et l'heure du serveur (D140, D141) : aucune écriture pour passer
// d'une étape à l'autre. L'app n'envoie que des choix ; heures et durées envoyées sont ignorées.

const http = require(`${__hooks}/eruditus/http.js`)
const config = require(`${__hooks}/eruditus/config.js`)
const elo = require(`${__hooks}/eruditus/elo.js`)

const S = config.SALON
const CODE = new RegExp("^[" + S.ALPHABET + "]{" + S.LONGUEUR_CODE + "}$")

/** Une date en ms depuis l'epoch, null si vide. */
function ms(enregistrement, champ) {
  const d = enregistrement.getDateTime(champ)
  return d.isZero() ? null : d.time().unixMilli()
}

/** Texte d'une date au format de PocketBase, à la milliseconde. */
function texteDate(t) {
  return new Date(t).toISOString().replace("T", " ")
}

// --- Horaire (D141) ----------------------------------------------------------------------------

function durees(salon) {
  return {
    annonce: config.salonAnnonceMs(),
    question: salon.getInt("duree_ms"),
    marge: config.salonMargeMs(),
    correction: config.salonCorrectionMs(),
  }
}

function pas(d) {
  return d.question + d.marge + d.correction
}

/** Début de la question k (k = n + 1 : fin du salon). */
function debutQuestion(salon, k) {
  const d = durees(salon)
  return ms(salon, "demarre_le") + d.annonce + (k - 1) * pas(d)
}

function finMarge(salon, k) {
  const d = durees(salon)
  return debutQuestion(salon, k) + d.question + d.marge
}

function finSalon(salon) {
  return debutQuestion(salon, salon.getInt("nombre_questions") + 1)
}

/** `attente`, `demarre`, `fini`, `expire` ou `ferme`, à l'heure t. */
function etatA(salon, t) {
  const etat = salon.getString("etat")
  if (etat === "attente") return t >= ms(salon, "created") + config.salonAttenteMs() ? "expire" : "attente"
  if (etat === "demarre") return t >= finSalon(salon) ? "fini" : "demarre"
  return "ferme"
}

function vivant(salon, t) {
  const etat = etatA(salon, t)
  return etat === "attente" || etat === "demarre"
}

/** `{ nom, numero, debut, fin }` à l'heure t (spec/serveur.md § 5.7). */
function etapeA(salon, t) {
  const demarre = ms(salon, "demarre_le")
  if (demarre === null) {
    const cree = ms(salon, "created")
    return { nom: "attente", numero: null, debut: cree, fin: cree + config.salonAttenteMs() }
  }
  const d = durees(salon)
  const n = salon.getInt("nombre_questions")
  const t0 = demarre + d.annonce
  if (t < t0) return { nom: "annonce", numero: null, debut: demarre, fin: t0 }
  const k = Math.floor((t - t0) / pas(d)) + 1
  if (k > n) return { nom: "fin", numero: null, debut: t0 + n * pas(d), fin: null }
  const debut = t0 + (k - 1) * pas(d)
  const r = t - debut
  if (r < d.question) return { nom: "question", numero: k, debut: debut, fin: debut + d.question }
  if (r < d.question + d.marge) return { nom: "marge", numero: k, debut: debut + d.question, fin: debut + d.question + d.marge }
  return { nom: "correction", numero: k, debut: debut + d.question + d.marge, fin: debut + pas(d) }
}

/** Questions déjà corrigées à l'heure t : le classement ne compte qu'elles (D147). */
function corrigees(salon, etape) {
  if (etape.nom === "fin") return salon.getInt("nombre_questions")
  if (etape.nom === "correction") return etape.numero
  if (etape.nom === "question" || etape.nom === "marge") return etape.numero - 1
  return 0
}

// --- Membres ------------------------------------------------------------------------------------

/** Membres et partis (les exclus n'apparaissent nulle part), dans l'ordre d'arrivée. */
function membres(app, salonId) {
  const lignes = arrayOf(new DynamicModel({ joueur: "", pseudo: "", etat: "" }))
  app.db()
    .newQuery(
      "SELECT m.joueur AS joueur, j.pseudo AS pseudo, m.etat AS etat FROM eruditus_salon_membres m " +
      "JOIN eruditus_joueurs j ON j.id = m.joueur WHERE m.salon = {:salon} AND m.etat != 'exclu' ORDER BY m.created, m.id",
    )
    .bind({ salon: salonId })
    .all(lignes)
  return lignes
}

function compterMembres(app, salonId) {
  const r = new DynamicModel({ n: 0 })
  app.db()
    .newQuery("SELECT COUNT(*) AS n FROM eruditus_salon_membres WHERE salon = {:salon} AND etat = 'membre'")
    .bind({ salon: salonId })
    .one(r)
  return r.n
}

function membreDe(app, salonId, joueurId) {
  const lignes = app.findRecordsByFilter(
    "eruditus_salon_membres", "salon = {:salon} && joueur = {:joueur}", "", 1, 0, { salon: salonId, joueur: joueurId },
  )
  return lignes.length > 0 ? lignes[0] : null
}

function ajouterMembre(app, salonId, joueurId) {
  const m = new Record(app.findCollectionByNameOrId("eruditus_salon_membres"))
  m.set("salon", salonId)
  m.set("joueur", joueurId)
  m.set("etat", "membre")
  app.save(m)
}

/**
 * Le salon et la ligne du compte. Inconnu, mal formé, supprimé, d'un autre ou exclu : la même
 * erreur, au corps identique (D155). Un membre parti lit encore l'état et les corrections.
 */
function salonDuMembre(app, id, joueurId) {
  let salon = null
  try {
    salon = id ? app.findRecordById("eruditus_salons", id) : null
  } catch (_) {
    salon = null
  }
  const membre = salon ? membreDe(app, salon.id, joueurId) : null
  if (!membre || membre.getString("etat") === "exclu") throw http.erreur("salon_introuvable")
  return { salon, membre }
}

/** Question et réponse : membre présent seulement. */
function present(membre) {
  if (membre.getString("etat") !== "membre") throw http.erreur("salon_introuvable")
}

/** Quitter : l'hôte en attente ferme le salon pour tous, sinon le membre part (D144, D145). */
function partir(app, salon, membre, joueurId, t) {
  if (salon.getString("hote") === joueurId && etatA(salon, t) === "attente") {
    salon.set("etat", "ferme")
    salon.set("ferme_le", texteDate(t))
    salon.set("code", "")
    app.save(salon)
  } else if (membre.getString("etat") === "membre") {
    membre.set("etat", "parti")
    app.save(membre)
  }
}

/** Un salon vivant à la fois (D144) : quitte les autres salons vivants du compte. */
function quitterLesAutres(app, joueurId, t, garde) {
  const lignes = app.findRecordsByFilter("eruditus_salon_membres", "joueur = {:joueur} && etat = 'membre'", "", 0, 0, { joueur: joueurId })
  for (const membre of lignes) {
    if (membre.getString("salon") === garde) continue
    const salon = app.findRecordById("eruditus_salons", membre.getString("salon"))
    if (vivant(salon, t)) partir(app, salon, membre, joueurId, t)
  }
}

// --- Réponses construites champ par champ --------------------------------------------------------

/** Classement sur les [n] premières questions : points, bonnes, temps, puis même rang (D147). */
function classement(app, salon, liste, joueurId, n) {
  if (n === 0) return []
  const totaux = {}
  for (const m of liste) totaux[m.joueur] = { m: m, points: 0, bonnes: 0, temps: 0 }
  const lignes = app.findRecordsByFilter(
    "eruditus_salon_reponses", "salon = {:salon} && numero <= {:n}", "", 0, 0, { salon: salon.id, n: n },
  )
  for (const r of lignes) {
    const total = totaux[r.getString("joueur")]
    if (!total) continue
    total.points += r.getInt("points")
    if (r.getBool("correcte")) {
      total.bonnes++
      total.temps += r.getInt("temps_ms")
    }
  }
  const devant = (a, b) => (b.points - a.points) || (b.bonnes - a.bonnes) || (a.temps - b.temps)
  const rangees = liste.map((m) => totaux[m.joueur])
  rangees.sort((a, b) => devant(a, b) || (a.m.pseudo.toLowerCase() < b.m.pseudo.toLowerCase() ? -1 : 1))
  return rangees.map((r) => ({
    rang: 1 + rangees.filter((o) => devant(o, r) < 0).length,
    pseudo: r.m.pseudo,
    points: r.points,
    bonnes: r.bonnes,
    moi: r.m.joueur === joueurId,
    parti: r.m.etat === "parti",
  }))
}

/** L'objet `salon` (§ 5.7), le même dans toutes les réponses ; rien d'autre ne sort (D149). */
function sortieSalon(app, salon, joueurId, t) {
  const etat = etatA(salon, t)
  const etape = etapeA(salon, t)
  const d = durees(salon)
  const hote = salon.getString("hote")
  const liste = membres(app, salon.id)
  const enCours = etape.nom === "question" || etape.nom === "marge"
  const repondu = {}
  if (enCours) {
    const lignes = app.findRecordsByFilter(
      "eruditus_salon_reponses", "salon = {:salon} && numero = {:numero}", "", 0, 0, { salon: salon.id, numero: etape.numero },
    )
    for (const r of lignes) repondu[r.getString("joueur")] = true
  }
  return {
    id: salon.id,
    etat: etat,
    code: etat === "attente" ? salon.getString("code") : null,
    hote: app.findRecordById("eruditus_joueurs", hote).getString("pseudo"),
    estHote: hote === joueurId,
    joueursMax: S.JOUEURS_MAX,
    nombreQuestions: salon.getInt("nombre_questions"),
    horaire: {
      demarreLe: ms(salon, "demarre_le"),
      annonceMs: d.annonce,
      questionMs: d.question,
      margeMs: d.marge,
      correctionMs: d.correction,
    },
    etape: etape,
    maintenant: t,
    joueurs: liste.map((m) => ({
      pseudo: m.pseudo,
      hote: m.joueur === hote,
      moi: m.joueur === joueurId,
      parti: m.etat === "parti",
      repondu: enCours ? repondu[m.joueur] === true : null,
    })),
    classement: classement(app, salon, liste, joueurId, corrigees(salon, etape)),
  }
}

/** La question k vue par ce compte (D150) : une ligne par (compte, question), `vue_le` mis à jour. */
function voir(app, joueurId, questionId, t) {
  const lignes = app.findRecordsByFilter(
    "eruditus_vues_salon", "joueur = {:joueur} && question = {:question}", "", 1, 0, { joueur: joueurId, question: questionId },
  )
  let vue = lignes.length > 0 ? lignes[0] : null
  if (!vue) {
    vue = new Record(app.findCollectionByNameOrId("eruditus_vues_salon"))
    vue.set("joueur", joueurId)
    vue.set("question", questionId)
  }
  vue.set("vue_le", texteDate(t))
  app.save(vue)
}

function tirerCode(app) {
  for (let i = 0; i < S.TIRAGES_CODE; i++) {
    const code = $security.randomStringWithAlphabet(S.LONGUEUR_CODE, S.ALPHABET)
    if (app.findRecordsByFilter("eruditus_salons", "code = {:code}", "", 1, 0, { code: code }).length === 0) return code
  }
  throw new Error("Aucun code de salon libre")
}

/** Le salon en attente non expiré de ce code, sinon null. */
function salonDuCode(app, code, t) {
  if (!CODE.test(code)) return null
  const lignes = app.findRecordsByFilter("eruditus_salons", "code = {:code} && etat = 'attente'", "", 1, 0, { code: code })
  return lignes.length > 0 && etatA(lignes[0], t) === "attente" ? lignes[0] : null
}

/**
 * n questions actives hors observation (D148) : d'abord celles qu'aucun membre n'a vues en salon,
 * au hasard ; puis par vue la plus récente d'un membre, la plus ancienne d'abord (NULL passe avant).
 */
function tirer(app, salon) {
  const lignes = arrayOf(new DynamicModel({ id: "", difficulte: 0 }))
  app.db()
    .newQuery(
      "SELECT q.id AS id, q.difficulte AS difficulte FROM eruditus_questions q WHERE q.active = TRUE AND q.observation = FALSE " +
      "ORDER BY (SELECT MAX(v.vue_le) FROM eruditus_vues_salon v WHERE v.question = q.id AND v.joueur IN " +
      "(SELECT m.joueur FROM eruditus_salon_membres m WHERE m.salon = {:salon} AND m.etat = 'membre')) ASC, RANDOM() " +
      "LIMIT " + salon.getInt("nombre_questions"),
    )
    .bind({ salon: salon.id })
    .all(lignes)
  return lignes
}

// --- Routes ---------------------------------------------------------------------------------------

/**
 * Version déclarée par l'app (D162) : absente ou vide → 1000 ; 1 à 9 chiffres → cet entier ;
 * autre chose → `requete_invalide`. Sous le minimum des salons → `version_trop_ancienne`.
 */
function verifierVersion(e) {
  const brut = String(e.request.header.get("X-Eruditus-Version") || "")
  if (brut !== "" && !/^[0-9]{1,9}$/.test(brut)) throw http.erreur("requete_invalide")
  const version = brut === "" ? 1000 : parseInt(brut, 10)
  if (version < config.versionMinimaleSalons()) throw http.erreur("version_trop_ancienne")
}

/** Exécute [action] dans une transaction ; `{ erreur }` écrit l'erreur après le commit. */
function route(e, action) {
  return http.traiter(e, () => {
    const joueur = http.joueur(e)
    // Jeton puis version, avant toute lecture ou écriture (D162).
    verifierVersion(e)
    const t = Date.now()
    const resultat = action(joueur, t)
    if (resultat && resultat.erreur) throw resultat.erreur
    if (resultat === null) return e.noContent(204)
    return e.json(200, resultat.sortie)
  })
}

/** POST /salons : quitte le salon vivant du compte, crée le salon et son hôte. Corps ignoré (D146). */
function creer(e) {
  return route(e, (joueur, t) => http.transaction((app) => {
    quitterLesAutres(app, joueur.id, t, null)
    const salon = new Record(app.findCollectionByNameOrId("eruditus_salons"))
    salon.set("hote", joueur.id)
    salon.set("code", tirerCode(app))
    salon.set("etat", "attente")
    salon.set("nombre_questions", S.NOMBRE_QUESTIONS)
    salon.set("duree_ms", config.salonQuestionMs())
    app.save(salon)
    ajouterMembre(app, salon.id, joueur.id)
    return { sortie: { salon: sortieSalon(app, salon, joueur.id, t) } }
  }))
}

/** POST /salons/rejoindre : { code }. Limite du compte d'abord, puis le code (D143). */
function rejoindre(e) {
  return route(e, (joueur, t) => {
    const brut = http.texte(http.corps(e), "code")
    return http.transaction((app) => {
      const compte = app.findRecordById("eruditus_joueurs", joueur.id)
      const depuis = ms(compte, "code_essais_depuis")
      const fenetre = depuis !== null && t - depuis < S.FENETRE_ESSAIS_MS
      if (fenetre && compte.getInt("code_essais") >= S.ESSAIS_CODE) throw http.erreur("code_essais_trop_nombreux")
      const salon = salonDuCode(app, brut.replace(/\s+/g, "").toUpperCase(), t)
      const membre = salon ? membreDe(app, salon.id, joueur.id) : null
      if (!salon || (membre && membre.getString("etat") === "exclu")) {
        // Écrit puis refusé : le compteur reste après la réponse.
        compte.set("code_essais", fenetre ? compte.getInt("code_essais") + 1 : 1)
        if (!fenetre) compte.set("code_essais_depuis", texteDate(t))
        app.save(compte)
        return { erreur: http.erreur("code_invalide") }
      }
      if (!membre || membre.getString("etat") !== "membre") {
        if (compterMembres(app, salon.id) >= S.JOUEURS_MAX) throw http.erreur("salon_complet")
        quitterLesAutres(app, joueur.id, t, salon.id)
        if (membre) {
          membre.set("etat", "membre")
          app.save(membre)
        } else {
          ajouterMembre(app, salon.id, joueur.id)
        }
      }
      return { sortie: { salon: sortieSalon(app, salon, joueur.id, t) } }
    })
  })
}

/** GET /salons/actuel : le salon vivant où le compte est membre, sinon null (D158). */
function actuel(e) {
  return route(e, (joueur, t) => http.transaction((app) => {
    const lignes = app.findRecordsByFilter("eruditus_salon_membres", "joueur = {:joueur} && etat = 'membre'", "-created", 0, 0, { joueur: joueur.id })
    for (const membre of lignes) {
      const salon = app.findRecordById("eruditus_salons", membre.getString("salon"))
      if (vivant(salon, t)) return { sortie: { salon: sortieSalon(app, salon, joueur.id, t) } }
    }
    return { sortie: { salon: null } }
  }))
}

/** GET /salons/{id} : l'objet salon, en lecture seule. */
function lire(e) {
  return route(e, (joueur, t) => http.transaction((app) => {
    const { salon } = salonDuMembre(app, e.request.pathValue("id"), joueur.id)
    return { sortie: { salon: sortieSalon(app, salon, joueur.id, t) } }
  }))
}

/** POST /salons/{id}/demarrer : hôte, en attente, 2 membres ; tire et fige les questions (D148). */
function demarrer(e) {
  return route(e, (joueur, t) => http.transaction((app) => {
    const { salon } = salonDuMembre(app, e.request.pathValue("id"), joueur.id)
    if (salon.getString("hote") !== joueur.id) throw http.erreur("pas_hote")
    if (etatA(salon, t) !== "attente") throw http.erreur("salon_demarre")
    if (compterMembres(app, salon.id) < S.JOUEURS_MIN) throw http.erreur("joueurs_insuffisants")
    const questions = tirer(app, salon)
    if (questions.length < salon.getInt("nombre_questions")) throw http.erreur("banque_insuffisante")
    salon.set("questions", questions.map((q) => q.id))
    salon.set("points", questions.map((q) => S.POINTS_PAR_NIVEAU[elo.niveau(q.difficulte) || 0]))
    salon.set("demarre_le", texteDate(t))
    salon.set("etat", "demarre")
    salon.set("code", "")
    app.save(salon)
    return { sortie: { salon: sortieSalon(app, salon, joueur.id, t) } }
  }))
}

/** POST /salons/{id}/quitter : 204, même déjà parti. */
function quitter(e) {
  return route(e, (joueur, t) => http.transaction((app) => {
    const { salon, membre } = salonDuMembre(app, e.request.pathValue("id"), joueur.id)
    partir(app, salon, membre, joueur.id, t)
    return null
  }))
}

/** POST /salons/{id}/question : la question k, pendant son étape seulement ; écrit la vue. */
function question(e) {
  return route(e, (joueur, t) => http.transaction((app) => {
    const { salon, membre } = salonDuMembre(app, e.request.pathValue("id"), joueur.id)
    present(membre)
    const etape = etapeA(salon, t)
    if (etape.nom !== "question") throw http.erreur("etape_invalide")
    const k = etape.numero
    const questionId = salon.getStringSlice("questions")[k - 1]
    const q = app.findRecordById("eruditus_questions", questionId)
    voir(app, joueur.id, questionId, t)
    return {
      sortie: {
        question: {
          numero: k,
          total: salon.getInt("nombre_questions"),
          enonce: q.getString("enonce"),
          choix: JSON.parse(q.getString("choix")),
          points: JSON.parse(salon.getString("points"))[k - 1],
          debut: etape.debut,
          fin: etape.fin,
          maintenant: t,
        },
      },
    }
  }))
}

/** POST /salons/{id}/reponse : { numero, choix }, reçue jusqu'à la fin de la marge (D141). */
function reponse(e) {
  return route(e, (joueur, t) => {
    const corps = http.corps(e)
    if (!http.present(corps, "numero") || typeof corps.numero !== "number") throw http.erreur("requete_invalide")
    // L'absence de réponse vaut « sans réponse » : `null` n'est pas un choix.
    if (!http.present(corps, "choix") || typeof corps.choix !== "number") throw http.erreur("requete_invalide")
    const numero = corps.numero
    const choix = corps.choix
    if (!(Number.isInteger(choix) && choix >= 0 && choix <= 3)) throw http.erreur("choix_invalide")
    return http.transaction((app) => {
      const { salon, membre } = salonDuMembre(app, e.request.pathValue("id"), joueur.id)
      present(membre)
      const n = salon.getInt("nombre_questions")
      if (salon.getString("etat") !== "demarre" || !Number.isInteger(numero) || numero < 1 || numero > n) {
        throw http.erreur("numero_invalide")
      }
      const etape = etapeA(salon, t)
      const enCours = (etape.nom === "question" || etape.nom === "marge") && etape.numero === numero
      if (!enCours) throw http.erreur(t >= finMarge(salon, numero) ? "reponse_fermee" : "numero_invalide")
      const deja = app.findRecordsByFilter(
        "eruditus_salon_reponses", "salon = {:salon} && joueur = {:joueur} && numero = {:numero}", "", 1, 0,
        { salon: salon.id, joueur: joueur.id, numero: numero },
      )
      if (deja.length > 0) throw http.erreur("deja_repondu")
      const q = app.findRecordById("eruditus_questions", salon.getStringSlice("questions")[numero - 1])
      const correcte = choix === q.getInt("bonne_reponse") - 1
      const ligne = new Record(app.findCollectionByNameOrId("eruditus_salon_reponses"))
      ligne.set("salon", salon.id)
      ligne.set("joueur", joueur.id)
      ligne.set("numero", numero)
      ligne.set("choix", choix + 1) // 1 – 4 en base, 0 – 3 dans l'API
      ligne.set("correcte", correcte)
      ligne.set("points", correcte ? JSON.parse(salon.getString("points"))[numero - 1] : 0)
      ligne.set("temps_ms", t - debutQuestion(salon, numero))
      app.save(ligne)
      return { sortie: {} }
    })
  })
}

/** POST /salons/{id}/correction : { numero }, après sa marge ; écrit la vue (D149, D150). */
function correction(e) {
  return route(e, (joueur, t) => {
    const corps = http.corps(e)
    if (!http.present(corps, "numero") || typeof corps.numero !== "number") throw http.erreur("requete_invalide")
    const numero = corps.numero
    return http.transaction((app) => {
      const { salon } = salonDuMembre(app, e.request.pathValue("id"), joueur.id)
      if (ms(salon, "demarre_le") === null) throw http.erreur("etape_invalide")
      if (!Number.isInteger(numero) || numero < 1 || numero > salon.getInt("nombre_questions")) throw http.erreur("numero_invalide")
      if (t < finMarge(salon, numero)) throw http.erreur("etape_invalide")
      const questionId = salon.getStringSlice("questions")[numero - 1]
      const q = app.findRecordById("eruditus_questions", questionId)
      const lignes = app.findRecordsByFilter(
        "eruditus_salon_reponses", "salon = {:salon} && joueur = {:joueur} && numero = {:numero}", "", 1, 0,
        { salon: salon.id, joueur: joueur.id, numero: numero },
      )
      const ligne = lignes.length > 0 ? lignes[0] : null
      voir(app, joueur.id, questionId, t)
      return {
        sortie: {
          correction: {
            numero: numero,
            // Ceux de la question servie, pour qui était absent pendant la question.
            enonce: q.getString("enonce"),
            choixTextes: JSON.parse(q.getString("choix")),
            choix: ligne ? ligne.getInt("choix") - 1 : null,
            correcte: ligne ? ligne.getBool("correcte") : false,
            points: ligne ? ligne.getInt("points") : 0,
            bonneReponse: q.getInt("bonne_reponse") - 1,
            explication: q.getString("explication") || null,
            source: q.getString("source") || null,
          },
          salon: sortieSalon(app, salon, joueur.id, t),
        },
      }
    })
  })
}

/**
 * Supprime les salons finis, expirés ou fermés depuis plus de la conservation (24 h, D142),
 * chacun dans sa transaction ; membres et réponses suivent (cascade), les vues restent (D150).
 * Appelée par la tâche planifiée et la commande `eruditus-salons-purge`, rien d'autre.
 */
function purgerSalons(maintenant) {
  const limite = maintenant - config.salonConservationMs()
  const candidats = $app.findRecordsByFilter(
    "eruditus_salons",
    "(etat = 'ferme' && ferme_le < {:limite}) || (etat = 'attente' && created < {:expire}) || (etat = 'demarre' && demarre_le < {:limite})",
    "", 0, 0,
    { limite: texteDate(limite), expire: texteDate(limite - config.salonAttenteMs()) },
  )
  let supprimes = 0
  for (const salon of candidats) {
    if (salon.getString("etat") === "demarre" && finSalon(salon) > limite) continue
    $app.runInTransaction((app) => app.delete(app.findRecordById("eruditus_salons", salon.id)))
    supprimes++
  }
  return supprimes
}

module.exports = { creer, rejoindre, actuel, lire, demarrer, quitter, question, reponse, correction, purgerSalons }
