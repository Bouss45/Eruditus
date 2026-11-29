/// <reference path="../pb_data/types.d.ts" />

// Salons en direct (spec/serveur.md § 3.7 – § 3.10, § 4.1, D150, D154, D156) : quatre collections
// fermées, deux champs cachés des joueurs pour la limite des codes essayés, et trois règles du
// limiteur juste avant la règle de préfixe /api/eruditus/ (D34). Schéma complet dès le premier
// sujet, réglages compris (D160). Ajouts seulement : les migrations déployées ne changent jamais (D22).
const REGLES = [
  { label: "POST /api/eruditus/v1/salons", audience: "", maxRequests: 10, duration: 3600 },
  { label: "POST /api/eruditus/v1/salons/rejoindre", audience: "", maxRequests: 20, duration: 600 },
  { label: "/api/eruditus/v1/salons/", audience: "", maxRequests: 1500, duration: 60 },
]
const PREFIXE_ERUDITUS = "/api/eruditus/"
const FERMEE = { listRule: null, viewRule: null, createRule: null, updateRule: null, deleteRule: null }
const DATES = [
  { type: "autodate", name: "created", onCreate: true, onUpdate: false },
  { type: "autodate", name: "updated", onCreate: true, onUpdate: true },
]

function copie(r) {
  return { label: r.label, audience: r.audience, maxRequests: r.maxRequests, duration: r.duration }
}

migrate((app) => {
  const joueurs = app.findCollectionByNameOrId("eruditus_joueurs")
  const questions = app.findCollectionByNameOrId("eruditus_questions")
  joueurs.fields.add(new NumberField({ name: "code_essais", hidden: true, onlyInt: true, min: 0 }))
  joueurs.fields.add(new DateField({ name: "code_essais_depuis", hidden: true }))
  app.save(joueurs)

  const salons = new Collection(Object.assign({
    type: "base",
    name: "eruditus_salons",
    fields: [
      { type: "relation", name: "hote", required: true, collectionId: joueurs.id, cascadeDelete: true, maxSelect: 1 },
      { type: "text", name: "code", hidden: true, max: 6, pattern: "^[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{6}$" },
      { type: "select", name: "etat", required: true, values: ["attente", "demarre", "ferme"], maxSelect: 1 },
      { type: "number", name: "nombre_questions", required: true, onlyInt: true, min: 1, max: 40 },
      { type: "number", name: "duree_ms", required: true, onlyInt: true, min: 1 },
      { type: "date", name: "demarre_le" },
      { type: "relation", name: "questions", hidden: true, collectionId: questions.id, cascadeDelete: false, maxSelect: 40 },
      { type: "json", name: "points", hidden: true, maxSize: 1024 },
      { type: "date", name: "ferme_le" },
    ].concat(DATES),
    indexes: [
      "CREATE UNIQUE INDEX idx_eruditus_salons_code ON eruditus_salons (code) WHERE code != ''",
      "CREATE INDEX idx_eruditus_salons_etat_created ON eruditus_salons (etat, created)",
    ],
  }, FERMEE))
  app.save(salons)

  app.save(new Collection(Object.assign({
    type: "base",
    name: "eruditus_salon_membres",
    fields: [
      { type: "relation", name: "salon", required: true, collectionId: salons.id, cascadeDelete: true, maxSelect: 1 },
      { type: "relation", name: "joueur", required: true, collectionId: joueurs.id, cascadeDelete: true, maxSelect: 1 },
      { type: "select", name: "etat", required: true, values: ["membre", "parti", "exclu"], maxSelect: 1 },
    ].concat(DATES),
    indexes: [
      "CREATE UNIQUE INDEX idx_eruditus_salon_membres_salon_joueur ON eruditus_salon_membres (salon, joueur)",
      "CREATE INDEX idx_eruditus_salon_membres_joueur_etat ON eruditus_salon_membres (joueur, etat)",
    ],
  }, FERMEE)))

  app.save(new Collection(Object.assign({
    type: "base",
    name: "eruditus_salon_reponses",
    fields: [
      { type: "relation", name: "salon", required: true, collectionId: salons.id, cascadeDelete: true, maxSelect: 1 },
      { type: "relation", name: "joueur", required: true, collectionId: joueurs.id, cascadeDelete: true, maxSelect: 1 },
      { type: "number", name: "numero", required: true, onlyInt: true, min: 1, max: 40 },
      { type: "number", name: "choix", required: true, onlyInt: true, min: 1, max: 4 },
      { type: "bool", name: "correcte" },
      { type: "number", name: "points", onlyInt: true, min: 0, max: 3 },
      { type: "number", name: "temps_ms", onlyInt: true, min: 0 },
    ].concat(DATES),
    indexes: [
      "CREATE UNIQUE INDEX idx_eruditus_salon_reponses_salon_joueur_numero ON eruditus_salon_reponses (salon, joueur, numero)",
      "CREATE INDEX idx_eruditus_salon_reponses_salon_numero ON eruditus_salon_reponses (salon, numero)",
    ],
  }, FERMEE)))

  // Durable : aucune relation au salon, elle survit à sa purge (D150).
  app.save(new Collection(Object.assign({
    type: "base",
    name: "eruditus_vues_salon",
    fields: [
      { type: "relation", name: "joueur", required: true, collectionId: joueurs.id, cascadeDelete: true, maxSelect: 1 },
      { type: "relation", name: "question", required: true, collectionId: questions.id, cascadeDelete: false, maxSelect: 1 },
      { type: "date", name: "vue_le", required: true },
    ].concat(DATES),
    indexes: [
      "CREATE UNIQUE INDEX idx_eruditus_vues_salon_joueur_question ON eruditus_vues_salon (joueur, question)",
    ],
  }, FERMEE)))

  const reglages = app.settings()
  const labels = REGLES.map((r) => r.label)
  let regles = []
  let placees = false
  for (const r of reglages.rateLimits.rules) {
    if (labels.indexOf(r.label) !== -1) continue
    if (r.label === PREFIXE_ERUDITUS && !placees) {
      regles = regles.concat(REGLES)
      placees = true
    }
    regles.push(copie(r))
  }
  if (!placees) regles = REGLES.concat(regles)
  unmarshal({ rateLimits: { rules: regles } }, reglages)
  app.save(reglages)
}, (app) => {
  for (const nom of ["eruditus_salon_reponses", "eruditus_salon_membres", "eruditus_salons", "eruditus_vues_salon"]) {
    app.delete(app.findCollectionByNameOrId(nom))
  }
  const joueurs = app.findCollectionByNameOrId("eruditus_joueurs")
  joueurs.fields.removeByName("code_essais")
  joueurs.fields.removeByName("code_essais_depuis")
  app.save(joueurs)

  const reglages = app.settings()
  const labels = REGLES.map((r) => r.label)
  const restantes = []
  for (const r of reglages.rateLimits.rules) {
    if (labels.indexOf(r.label) === -1) restantes.push(copie(r))
  }
  unmarshal({ rateLimits: { rules: restantes } }, reglages)
  app.save(reglages)
})
