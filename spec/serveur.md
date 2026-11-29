# Serveur : PocketBase

> Partie de la spec (`SPEC.md` § 2). **Dn** renvoie aux Décisions de `SPEC.md` § 3, **Tn** aux
> tentatives de triche du § 7. Les règles de jeu appliquées par ces routes sont dans
> `regles.md`.

---

## Sommaire

1. Instance et prérequis
2. Contenu de `server/`
3. Collections et règles d'accès
4. Réglages
5. Routes
6. Sécurité de l'API
7. Tentatives de triche à faire échouer
8. Banque de questions
9. Mise à jour du serveur
10. Tests serveur

---

## 1. Instance et prérequis

- **PocketBase 0.42.3**, dans un conteneur Docker derrière un proxy HTTPS, sur un VPS dont
  l'adresse n'est pas écrite dans le dépôt (D36). Instance dédiée à Eruditus (D3, D5).
- **Où se publie PocketBase** : depuis le 26-10-2026, le dépôt `github.com/pocketbase/pocketbase`
  est archivé et figé à la v0.40.6. **0.40.6 n'est pas la dernière version** : les versions 0.41
  et suivantes sont publiées uniquement sur `https://ganigeorgiev.com/pocketbase/pocketbase`.
  - Binaire : `https://ganigeorgiev.com/meta/pocketbase/pocketbase/download/v0.42.3/pocketbase_0.42.3_linux_amd64.zip`,
    empreintes dans `checksums.txt` du même dossier.
  - Documentation de l'API REST, à jour pour 0.42.3 : `https://pocketbase.io/docs`, en
    particulier `api-records` et `authentication`.
  - Changements cassants entre 0.40.6 et 0.42.3 : le chemin du module Go (sans effet pour des
    migrations et hooks en JavaScript) et, depuis 0.42.0, un intergiciel global qui répond **401 à
    tout jeton inconnu ou expiré, sur n'importe quelle route, publique comprise**. D'où D30 : l'app
    n'envoie jamais de jeton sur une route publique (§ 5).
  - Autres comportements de 0.42.3 dont dépend le code : le `data` d'une erreur levée par un hook
    est réécrit (D31) ; `requireAuth` répond 403 à un jeton d'une autre collection (D31) ; le
    `record` des réponses de connexion contient `email` (D33) ; le limiteur prend la première
    règle de préfixe dans l'ordre de la liste (D34) ; les commandes ajoutées par les hooks
    n'appliquent pas les migrations (§ 8).
- **Version épinglée** : `server/pocketbase.version` (version, URL du zip, SHA-256 lu dans
  `checksums.txt`). Les tests serveur utilisent exactement ce binaire. Monter de version = une
  décision, les tests serveur passés sur la nouvelle version, puis la mise à jour du VPS par le
  mainteneur.
- **Sur le VPS** (D36, D37) : la configuration du conteneur (montages, commande) est faite hors
  dépôt, par le mainteneur seul ; les scripts n'y touchent jamais et ne font que la vérifier. Le
  détail de l'installation (adresse, outil de gestion, chemins, comptes) n'est écrit nulle part
  sur GitHub : il vit dans `server/deploy.env` (local, non versionné). Accès par un alias SSH ;
  les commandes d'administration passent par `sudo -n`.
  - Montages : `pb_data` dans un volume ; `pb_migrations` et `pb_hooks` de `DOSSIER_VPS` (§ 9),
    propriété de l'utilisateur SSH, **en lecture seule** là où PocketBase les cherche par défaut,
    à côté de son dossier de données (`--dir`). Le conteneur ne peut pas modifier son propre code.
  - Commande : `serve` avec `--dir`, `--encryptionEnv` (réglages chiffrés), **`--dev=false`** et
    **`--automigrate=false`**. En 0.42.3, le mode dev est **actif par défaut** et écrit chaque
    requête SQL, valeurs comprises (empreintes, `tokenKey`, bonnes réponses), dans les logs du
    conteneur. Sans `--automigrate=false`, une modification de collection dans le tableau de bord
    écrirait une migration hors dépôt. `deploy.sh` vérifie montages et options (§ 9).
- **Hors dépôt** (installation, à ne pas traiter ici) : Docker et son outil de gestion, proxy
  HTTPS, comptes superutilisateur et restriction de leur accès. Prérequis à la charge du
  mainteneur :
  - le port de PocketBase n'est joignable que par le proxy, sinon l'en-tête `X-Forwarded-For` peut
    être forgé et la limite de tentatives contournée (§ 4.3) ;
  - le proxy remplace le `X-Forwarded-For` reçu du client par l'IP réelle ;
  - HTTP est redirigé vers HTTPS ;
  - une copie de la clé de chiffrement des réglages (la variable nommée par `--encryptionEnv`) hors
    du VPS, dans son gestionnaire de mots de passe : sans elle, les archives de `deploy.sh` (D38)
    ne se restaurent plus si le VPS ou sa configuration disparaît ;
  - pour les avis (D88, D92) : la variable `ERUDITUS_AVIS_WEBHOOK` dans l'environnement du
    conteneur, réglée par lui seul (adresse du webhook Discord, jamais écrite dans le dépôt ni dans
    `deploy.env`), et le conteneur qui joint Discord en HTTPS. Sans elle, les avis sont refusés
    (`avis_indisponible`) et rien d'autre ne change.
- L'app n'emporte jamais d'identifiant de superutilisateur ; les hooks n'en ont pas besoin
  (`$app` écrit sans passer par les règles d'accès).

---

## 2. Contenu de `server/`

Prévu pour l'étape serveur (`SPEC.md` § 4.2) :

```
server/
  pocketbase.version          version épinglée, URL, SHA-256
  pb_migrations/              <horodatage>_eruditus_<sujet>.js
  pb_hooks/
    eruditus.pb.js            routes /api/eruditus/v1/…, commande d'import
    eruditus/                 modules chargés par require()
  tests/                      module JVM :server-tests (inclus dans le build Gradle d'android-app/)
    questions-exemple.json    questions factices pour les tests
    cas-avis.json             cas de la règle du texte des avis, joués aussi par les tests de l'app (D86)
  deploy.sh                   déploiement (§ 9)
  questions.sh                import de la banque (§ 8)
  commun.sh                   code commun aux deux scripts (deploy.env, SSH, commande du service)
  deploy.env.example          modèle ; deploy.env (non versionné) donne l'hôte SSH et les chemins
```

`.gitignore` : `server/deploy.env` et `server/questions/` (clone du dépôt privé de la banque,
§ 8).

---

## 3. Collections et règles d'accès

Règles PocketBase : `null` = superutilisateur seul, `""` = tout le monde. Les hooks lisent et
écrivent avec `$app`, sans passer par les règles. **Les cinq règles (list, view, create, update,
delete) de chaque collection sont `null`**, sauf mention contraire (D8).

### 3.1 `eruditus_joueurs` (auth)

| champ | type | contraintes |
|---|---|---|
| `pseudo` | text | requis, 3 – 20, motif `^[A-Za-z0-9_]{3,20}$` ; index unique `pseudo COLLATE NOCASE` |
| `password` | système | min 8, max 71 ; la route refuse aussi plus de 72 octets en UTF-8 (D10) |
| `email` | système | **non requis**, jamais rempli (l'index unique système ignore les valeurs vides) |
| `code_recuperation` | text | **caché** (`hidden`), requis, empreinte SHA-256 en hexadécimal (64 caractères) |
| `pseudo_modifie_le` | date | **caché**, facultatif ; date du dernier changement de pseudo réussi, vide avant le premier (D80, ajouté par la migration des Paramètres, D82) |
| `avis_envoye_le` | date | **caché**, facultatif ; date du dernier avis transmis, vide avant le premier (D90, ajouté par la migration des avis, D91) |
| `code_essais` | number | **caché**, entier ; codes de salon refusés depuis `code_essais_depuis` (D143, ajouté par la migration des salons, D154) |
| `code_essais_depuis` | date | **caché**, facultatif ; début de la fenêtre d'une heure des essais de code ; vide avant le premier refus |
| `elo` | number | **caché**, entier, 100 au moins ; Elo du joueur (D103), 1000 à la création et pour les joueurs d'avant l'Elo (ajouté par la migration de l'Elo, D110) |
| `elo_reponses` | number | **caché**, entier ; réponses comptées (D105), dont dépendent K, le statut provisoire et le classement ; 0 à la création et pour les joueurs d'avant l'Elo (D110) |
| `created`, `updated` | autodate | |

Index : (`elo`), pour le classement par Elo (D107, D110).

Les autres champs système (`tokenKey`, `emailVisibility`, `verified`) restent inutilisés.

- Règles : list, view, create, update, delete = `null` ; `authRule = ""` (tout compte de la
  collection peut se connecter) ; `manageRule = null`.
- Options : connexion par mot de passe activée avec `identityFields = ["pseudo"]` (l'index
  `NOCASE` rend la recherche insensible à la casse) ; OAuth2, OTP et MFA désactivés ; alerte de
  connexion (`authAlert`) désactivée, faute d'e-mail ; durée du jeton d'authentification
  2 592 000 s (30 jours). Les jetons liés à l'e-mail (vérification, réinitialisation, changement
  d'e-mail) n'ont aucun usage.
- Un hook retire `email`, `emailVisibility` et `verified` du `record` renvoyé par
  `auth-with-password` et `auth-refresh` (D33).

### 3.2 `eruditus_questions`

| champ | type | contraintes |
|---|---|---|
| `ref` | text | requis, unique ; identifiant stable venu du fichier de la banque (« q-0001 ») |
| `enonce` | text | requis, 10 – 300 caractères |
| `choix` | json | requis : tableau de 4 textes non vides, différents, 120 caractères au plus chacun |
| `bonne_reponse` | number | **caché** ; entier 1 – 4 (voir la note ci-dessous) |
| `active` | bool | seules les questions actives sont servies |
| `explication` | text | **caché**, facultatif ; 300 caractères au plus ; vide = aucune (D96, ajouté par la migration du contenu sourcé, D99) |
| `source` | text | **caché**, facultatif ; 120 caractères au plus ; vide = aucune (D96, D99) |
| `niveau` | number | **caché**, facultatif ; entier 1 (facile) – 5 (difficile), 0 = aucun ; jamais dans une réponse (D98, D99) |
| `difficulte` | number | **caché**, entier ; difficulté de la question pour l'Elo (D107) : valeur de son niveau au départ (800 – 2400), 0 sans niveau ; remise à la valeur du niveau quand l'import le change (§ 8) ; ajouté par la migration de l'Elo (D110) |
| `difficulte_reponses` | number | **caché**, entier ; réponses données (un choix dans le délai) par des joueurs non provisoires (D107), remis à 0 avec la difficulté (D110) |
| `observation` | bool | **caché** ; vrai = retirée du jeu par les signalements (D121) ; jamais écrit par l'import ; ajouté par la migration du signalement (D124) |
| `created`, `updated` | autodate | |

Une question n'est jamais supprimée (des réponses y renvoient) : on la désactive.

> **Indices de choix.** Ils vont de 0 à 3 dans l'API et dans le fichier de la banque. En base,
> PocketBase ne distingue pas 0 d'un nombre vide : `bonne_reponse` y est stocké de 1 à 4, et
> `choix` (§ 3.4) de 1 à 4, 0 voulant dire « sans réponse ». La conversion se fait à un seul
> endroit des hooks.

### 3.3 `eruditus_parties`

| champ | type | contraintes |
|---|---|---|
| `joueur` | relation → `eruditus_joueurs` | requis, suppression en cascade |
| `questions` | relation multiple → `eruditus_questions` | 5, dans l'ordre de la partie |
| `etat` | select | `en_cours`, `terminee`, `abandonnee` |
| `created`, `updated` | autodate | `updated` sert au délai d'inactivité de 30 min |

Index : (`joueur`, `etat`) ; (`joueur`, `created`) (liste de l'historique, D130, D131).

### 3.4 `eruditus_reponses`

Une ligne par question **servie**, complétée à la réponse.

| champ | type | contraintes |
|---|---|---|
| `partie` | relation → `eruditus_parties` | requis, suppression en cascade |
| `joueur` | relation → `eruditus_joueurs` | requis, suppression en cascade |
| `question` | relation → `eruditus_questions` | requis |
| `numero` | number | 1 – 5 |
| `servie_le` | date | heure du serveur, à la milliseconde |
| `repondue_le` | date | vide tant que pas répondu |
| `choix` | number | 0 = sans réponse, 1 – 4 = choix 0 – 3 de l'API |
| `correcte` | bool | |
| `hors_delai` | bool | |
| `points` | number | 0 ou 1 |
| `elo_avant` | number | **caché**, entier ; Elo du joueur quand la question lui a été servie ; vide = réponse non comptée (D105, D106 ; ajouté par la migration de l'Elo, D110) |
| `elo_apres` | number | **caché**, entier ; Elo après : la perte dès la question servie, remplacée par le gain si la réponse est correcte (D106) |
| `elo_difficulte` | number | **caché**, entier ; difficulté de la question utilisée pour l'attendu (D106) ; écrit aussi sur une ligne non comptée dont la question a un niveau, pour figer son libellé (D126, D130) ; vide = question sans niveau |
| `elo_k` | number | **caché**, entier ; K utilisé : 40 (joueur provisoire), 24 ou 12 (D104) |
| `question_empreinte` | text | **caché**, 64 caractères au plus ; SHA-256 hexadécimal (`$security.sha256`) de l'énoncé, des choix et de la bonne réponse de la question au service, écrit à chaque service d'une question, vide pour les lignes d'avant ; ajouté par la migration de l'enjeu (D130) |

Index : unique (`partie`, `numero`) ; (`joueur`, `question`) ; (`joueur`, `points`). Une ligne est comptée pour l'Elo quand `elo_avant` n'est pas vide (D105, D130).

### 3.5 `users` (collection par défaut)

Inutilisée. Une migration met ses cinq règles à `null` (inscription comprise) si elle existe ; elle
n'est pas supprimée. Les routes Eruditus refusent ses jetons (§ 6.2).

### 3.6 `eruditus_signalements` (D119)

Règles d'accès fermées (superutilisateur seul), comme les autres.

| champ | type | contraintes |
|---|---|---|
| `joueur` | relation → `eruditus_joueurs` | requis, suppression en cascade |
| `question` | relation → `eruditus_questions` | requis |
| `motif` | select | `reponse_fausse`, `enonce_ambigu`, `explication_fausse`, `autre` |
| `commentaire` | text | **caché**, facultatif, 200 caractères au plus |
| `created` | autodate | sert à la limite du compte (5 par heure) |

Index : unique (`joueur`, `question`) ; (`question`).

### 3.7 `eruditus_salons` (D154)

Règles fermées. Une ligne par salon, supprimée 24 h après sa fin, son expiration ou sa fermeture
(D142).

| champ | type | contraintes |
|---|---|---|
| `hote` | relation → `eruditus_joueurs` | requis, suppression en cascade (le salon disparaît avec le compte de son hôte) |
| `code` | text | **caché**, 6 caractères de l'alphabet de D143 ; vidé au démarrage et à la fermeture |
| `etat` | select | `attente`, `demarre`, `ferme` (expiré et fini se calculent à l'heure, § 5.7) |
| `nombre_questions` | number | entier, 1 – 40 (1 dans le premier sujet, D146) |
| `duree_ms` | number | entier, durée D d'une question |
| `demarre_le` | date | vide avant le démarrage ; heure du serveur à la milliseconde |
| `questions` | relation multiple → `eruditus_questions` | **caché**, n questions dans l'ordre du salon, fixées au démarrage |
| `points` | json | **caché**, tableau de n entiers 1 – 3, figés au tirage (D147) |
| `ferme_le` | date | vide sauf salon fermé |
| `created`, `updated` | autodate | `created` sert à l'expiration de l'attente (30 min) |

Index : unique (`code`) **où `code` n'est pas vide** ; (`etat`, `created`) pour la purge.

### 3.8 `eruditus_salon_membres` (D154)

| champ | type | contraintes |
|---|---|---|
| `salon` | relation → `eruditus_salons` | requis, suppression en cascade |
| `joueur` | relation → `eruditus_joueurs` | requis, suppression en cascade |
| `etat` | select | `membre`, `parti`, `exclu` |
| `created` | autodate | ordre d'arrivée |

Index : unique (`salon`, `joueur`) ; (`joueur`, `etat`) pour « un salon vivant à la fois ».

### 3.9 `eruditus_salon_reponses` (D154)

Une ligne par réponse reçue dans le délai et la marge ; l'absence de ligne vaut « sans réponse ».

| champ | type | contraintes |
|---|---|---|
| `salon` | relation → `eruditus_salons` | requis, suppression en cascade |
| `joueur` | relation → `eruditus_joueurs` | requis, suppression en cascade |
| `numero` | number | 1 – n |
| `choix` | number | 1 – 4 (choix 0 – 3 de l'API, conversion du § 3.2) |
| `correcte` | bool | |
| `points` | number | 0 – 3 |
| `temps_ms` | number | entier ; du début de la question à la réception, mesuré par le serveur |

Index : unique (`salon`, `joueur`, `numero`) ; (`salon`, `numero`).

Aucun champ d'Elo, de difficulté ni d'empreinte : rien de ce qui s'écrit ici ne touche le solo
(D152).

### 3.10 `eruditus_vues_salon` (D150)

Durable : jamais supprimée avec le salon.

| champ | type | contraintes |
|---|---|---|
| `joueur` | relation → `eruditus_joueurs` | requis, suppression en cascade |
| `question` | relation → `eruditus_questions` | requis |
| `vue_le` | date | dernière fois que la question ou sa correction a été envoyée à ce compte en salon |

Index : unique (`joueur`, `question`).

---

## 4. Réglages

Réglés par migration, sans toucher aux autres réglages.

### 4.1 Limiteur (D23)

Activé (`rateLimits.enabled = true`, désactivé par défaut dans PocketBase). La migration ajoute ou
met à jour ces règles, par IP, **en tête de la liste** (D34), et garde après elles les règles par
défaut de PocketBase (`*:auth`, `*:create`, `/api/batch`, `/api/`) :

| label | max | période | protège |
|---|---|---|---|
| `eruditus_joueurs:auth` | 5 | 60 s | connexion (force brute du mot de passe) |
| `POST /api/eruditus/v1/comptes` | 5 | 3 600 s | création de comptes en masse |
| `POST /api/eruditus/v1/comptes/recuperation` | 5 | 3 600 s | force brute du code de récupération |
| `POST /api/eruditus/v1/comptes/suppression` | 5 | 600 s | essais de mot de passe |
| `POST /api/eruditus/v1/comptes/pseudo` | 10 | 3 600 s | pseudos essayés (« déjà pris » dit qu'un pseudo existe) ; D82 |
| `POST /api/eruditus/v1/comptes/mot-de-passe` | 5 | 600 s | essais du mot de passe actuel ; D82 |
| `POST /api/eruditus/v1/avis` | 5 | 3 600 s | avis en rafale, depuis plusieurs comptes ; D91 |
| `POST /api/eruditus/v1/signalement` | 20 | 3 600 s | signalements en rafale, depuis plusieurs comptes ; D119 |
| `POST /api/eruditus/v1/parties` | 30 | 3 600 s | création de parties en rafale |
| `POST /api/eruditus/v1/salons` | 10 | 3 600 s | salons créés en rafale ; D156 |
| `POST /api/eruditus/v1/salons/rejoindre` | 20 | 600 s | codes devinés ; D143, D156 |
| `/api/eruditus/v1/salons/` | 1 500 | 60 s | état, questions et réponses des salons, 20 joueurs derrière une même IP ; D156 |
| `/api/eruditus/` | 120 | 60 s | tout le reste des routes Eruditus |

Les deux règles de D82 viennent d'une migration à part (celle des réglages, déployée, ne change
plus, D22), qui les place juste avant `/api/eruditus/` ; celle de D91 aussi, d'une troisième, et celle de D119 d'une quatrième (la migration du signalement). Les trois règles des salons (D156) viennent de la migration des salons (D154), au même endroit. La règle de préfixe `/api/eruditus/v1/salons/` doit précéder `/api/eruditus/` ; les deux règles exactes passent avant toute règle de préfixe.

Choix de la règle par PocketBase 0.42.3 : pour une route standard, d'abord `<collection>:<action>`
puis `*:<action>` ; ensuite la règle exacte « méthode chemin », puis la première règle de préfixe
(label finissant par `/`) **dans l'ordre de la liste**. Placée après `/api/`, la règle
`/api/eruditus/` ne s'appliquerait jamais. Vérifié par les tests serveur (T10, T11, T29, et la
règle `/api/eruditus/`). Dépassement : statut 429.

### 4.2 Collection d'authentification

Voir § 3.1.

### 4.3 IP réelle

`trustedProxy.headers = ["X-Forwarded-For"]`, `useLeftmostIP = false` : le limiteur compte par
IP réelle du client et non par celle du proxy. Sûr seulement si PocketBase n'est joignable que
par le proxy (prérequis du § 1).

### 4.4 Divers

- API batch désactivée (`batch.enabled = false`) : rien ne s'en sert. C'est déjà la valeur par
  défaut de 0.42.3 ; la migration la fixe quand même.
- Aucun autre réglage modifié (journaux, sauvegardes, S3, SMTP restent ceux de l'installation).

---

## 5. Routes

Base : l'adresse du serveur (hors dépôt, D36). Corps en JSON UTF-8. Jeton dans l'en-tête
`Authorization: <jeton>`. Les routes `/api/eruditus/v1/` exigent un jeton de
`eruditus_joueurs`, sauf mention « public ».

**Routes publiques : jamais de jeton** (D30), `auth-with-password` compris. Depuis 0.42.0,
PocketBase répond 401 à tout jeton inconnu ou expiré, même sur une route publique : un vieux jeton
envoyé à la connexion la ferait échouer. Le jeton n'accompagne que `auth-refresh` et les routes
« jeton ». Succès : 200 avec un corps JSON, ou 204 là où c'est indiqué (D31).

### 5.1 Liste

| méthode et chemin | accès | entrée | sortie |
|---|---|---|---|
| `GET /api/eruditus/v1/info` | public | — | `{ versionMinimale, versionMinimaleSalons }` (D161) |
| `POST /api/eruditus/v1/comptes` | public | `{ pseudo, motDePasse }` | `{ token, joueur, codeRecuperation }` |
| `POST /api/collections/eruditus_joueurs/auth-with-password` | public (API standard) | `{ identity: pseudo, password }` | `{ token, record }` |
| `POST /api/collections/eruditus_joueurs/auth-refresh` | jeton (API standard) | — | `{ token, record }` |
| `POST /api/eruditus/v1/comptes/recuperation` | public | `{ pseudo, code, nouveauMotDePasse }` | `{ token, joueur, codeRecuperation }` |
| `POST /api/eruditus/v1/comptes/deconnexion` | jeton | — | 204 |
| `POST /api/eruditus/v1/comptes/suppression` | jeton | `{ motDePasse }` | 204 |
| `POST /api/eruditus/v1/comptes/pseudo` | jeton | `{ pseudo }` | `{ joueur }` (D79) |
| `POST /api/eruditus/v1/comptes/mot-de-passe` | jeton | `{ motDePasse, nouveauMotDePasse }` | `{ token, joueur }` (D81) |
| `GET /api/eruditus/v1/moi` | jeton | — | `{ joueur, score, rang, classes, elo }` (`elo` : D109) |
| `POST /api/eruditus/v1/parties` | jeton | — | `{ partie: { id, total }, question }` |
| `POST /api/eruditus/v1/parties/{id}/question` | jeton | — | `{ question }` |
| `POST /api/eruditus/v1/parties/{id}/reponse` | jeton | `{ numero, choix }` | `{ correction, bilan }` |
| `GET /api/eruditus/v1/classement` | jeton | — | `{ top, moi, classes }` (par points, pour l'app précédente, D108) |
| `GET /api/eruditus/v1/classement/elo` | jeton | — | `{ top, moi, classes, restantes }` (D109) |
| `POST /api/eruditus/v1/avis` | jeton | `{ texte, versionApp, android }` (versions facultatives) | `{}` (D87) |
| `POST /api/eruditus/v1/signalement` | jeton | `{ partie, numero, motif, commentaire }` (commentaire facultatif) | `{}` (D119) |
| `GET /api/eruditus/v1/historique` | jeton | `?avant=<curseur>` (facultatif) | `{ parties, suivant }` (D131) |
| `GET /api/eruditus/v1/historique/{id}` | jeton | — | `{ partie, elo, questions }` (D132) |
| `GET /api/eruditus/v1/elo/courbe` | jeton | — | `{ depart, points, provisoire }` (D135) |
| `POST /api/eruditus/v1/salons` | jeton | — (réglages ignorés, D146) | `{ salon }` (D155) |
| `POST /api/eruditus/v1/salons/rejoindre` | jeton | `{ code }` | `{ salon }` |
| `GET /api/eruditus/v1/salons/actuel` | jeton | — | `{ salon }`, `null` sans salon vivant (D158) |
| `GET /api/eruditus/v1/salons/{id}` | jeton | — | `{ salon }` |
| `POST /api/eruditus/v1/salons/{id}/demarrer` | jeton (hôte) | — | `{ salon }` |
| `POST /api/eruditus/v1/salons/{id}/quitter` | jeton | — | 204 |
| `POST /api/eruditus/v1/salons/{id}/question` | jeton | — | `{ question }` (étape question seulement) |
| `POST /api/eruditus/v1/salons/{id}/reponse` | jeton | `{ numero, choix }` | `{}` |
| `POST /api/eruditus/v1/salons/{id}/correction` | jeton | `{ numero }` | `{ correction, salon }` |
| `POST /api/eruditus/v1/salons/{id}/reglages` | jeton (hôte) | `{ nombreQuestions, dureeS }` | `{ salon }` (sujet 2) |
| `POST /api/eruditus/v1/salons/{id}/exclure` | jeton (hôte) | `{ pseudo }` | `{ salon }` (sujet 2) |
| `POST /api/eruditus/v1/salons/{id}/signalement` | jeton | `{ numero, motif, commentaire }` (commentaire facultatif) | `{}` (D153, sujet 3) |

Des routes standard de PocketBase, l'app ne lit que `token` (et `record.id`) ; le reste vient de
`/moi`. Les routes Eruditus construisent leurs réponses champ par champ, jamais à partir d'un
enregistrement entier.

### 5.2 Objets

| objet | champs |
|---|---|
| `joueur` | `id`, `pseudo` |
| `question` | `numero` (1 – 5), `total` (5), `enonce`, `choix` (4 textes), `delaiMs` (20 000), `restantMs`, `enjeu` : `{ niveau, gain, perte }` (D128 : `niveau` 1 – 5 ou `null` ; `gain` et `perte` entiers ≥ 0 ou `null` ; jamais de bonne réponse, d'explication ni de source) |
| `correction` | `numero`, `choix` (0 – 3 ou `null`), `correcte`, `bonneReponse` (0 – 3), `horsDelai`, `point` (0 ou 1), `raison` (`gagne`, `fausse`, `sans_reponse`, `hors_delai`, `deja_reussie`), `score` (total après cette réponse), `explication` et `source` (texte, ou `null` quand la question n'en a pas, D97), `elo` : `{ niveau, variation }` (D128 : `niveau` 1 – 5 ou `null` ; `variation` entier signé, `elo_apres − elo_avant` de la ligne, `null` si la question n'est pas comptée) |
| `bilan` | `null` avant la 5e réponse ; puis `bonnes` (0 – 5), `points` (0 – 5), `score`, `elo` : `{ valeur, variation, revision }` (Elo après la partie ; somme des écarts de ses réponses comptées, 0 si aucune ; `revision` vrai si ses 5 questions avaient toutes déjà été servies au joueur ; D105, D106, D109) |
| `codeRecuperation` | 16 caractères en 4 groupes séparés par des tirets : `7K3M-Q9XA-2HDE-F8RT` (D35) |
| `/info` | `versionMinimale` : versionCode, constante des hooks, 1000 au départ (D35) ; `versionMinimaleSalons` : versionCode, constante `VERSION_MINIMALE_SALONS` de `config.js`, 1000 au départ, ne ferme que les salons (D161) |
| ligne de classement | `rang`, `pseudo`, `score` |
| `/moi` | `rang` et ligne `moi` à `null` tant que le score est 0 ; `classes` = nombre de joueurs classés, par points ; `elo` (D109) : `{ valeur, provisoire, restantes, rang, classes, revision }` : Elo, statut provisoire (moins de 30 réponses comptées), réponses comptées qui manquent pour être classé (0 ensuite), rang par Elo (`null` tant que provisoire), nombre de joueurs classés par Elo, banque épuisée (toutes les questions actives lui ont déjà été servies, D105) |
| ligne du classement par Elo | `rang`, `pseudo`, `elo` |
| `/historique` | `parties` : 20 au plus, chacune `{ id, date, etat, bonnes, servies, elo: { variation, valeur } }` (`etat` : `terminee` ou `abandonnee`) ; `suivant` : curseur ou `null` (D131) |
| `/historique/{id}` | `partie` : `{ id, date, etat, bonnes, servies, total }` ; `elo` : `{ variation, valeur }` ; `questions` : une par question servie, `{ numero, statut, niveau, variation, detail }` et, selon `detail` et `statut`, `enonce`, `choix`, `choixJoueur`, `bonneReponse`, `explication`, `source` (D132) |
| `/elo/courbe` | `depart` (entier ou `null`), `points` : `[{ date, elo }]`, 50 au plus, du plus ancien au plus récent ; `provisoire` (D135) |
| `/classement/elo` | `top` : 10 lignes au plus (`regles.md` § 4) ; `moi` : ma ligne, `null` tant que provisoire ; `classes`, `restantes` : comme dans `elo` de `/moi` |

`POST /parties/{id}/question` sert la question suivante, ou renvoie la question servie pas encore
répondue avec son temps restant (le chrono ne repart pas, T24).

Correction (D32) : `correcte` est vrai si le choix est la bonne réponse **et** arrive dans le délai
(hors délai = fausse, D15). Une seule `raison`, la première qui s'applique : `hors_delai`,
`sans_reponse`, `fausse`, `deja_reussie`, `gagne`. `bilan.bonnes` compte les réponses correctes de
la partie, `bilan.points` les points qu'elle a rapportés.

### 5.3 Erreurs

Format standard de PocketBase : `{ status, message, data }`. Les routes Eruditus mettent leur code
dans `data.code` (texte) ; l'app le traduit (`ecrans.md` § 15) et traite un code inconnu comme une
erreur générique. Les routes écrivent ces erreurs elles-mêmes : PocketBase réécrit le `data` d'une
erreur levée (D31).

Règle (D31) : champ absent ou de mauvais type JSON → `requete_invalide` ; bon type mais valeur
refusée → le code précis. Ordre des vérifications : jeton, corps, champs dans l'ordre du tableau
ci-dessous, puis partie, état, numéro.

| statut | `data.code` | quand |
|---|---|---|
| 400 | `requete_invalide` | JSON illisible, corps qui n'est pas un objet, champ manquant ou de mauvais type (`choix` : `"2"`, `true`, absent), `Content-Type` autre que `application/json`, corps de plus de 16 Ko. Les routes sans entrée ignorent le corps. |
| 400 | `pseudo_invalide` | motif non respecté (création de compte, changement de pseudo) |
| 400 | `pseudo_reserve` | nom réservé |
| 400 | `pseudo_pris` | déjà utilisé, casse ignorée ; au changement, par un autre joueur |
| 409 | `pseudo_trop_recent` | changement de pseudo moins de 24 heures après le précédent (D80) |
| 400 | `mot_de_passe_invalide` | moins de 8 ou plus de 71 caractères, ou plus de 72 octets en UTF-8 (D10) ; à la récupération et au changement de mot de passe, vérifié avant le code ou le mot de passe actuel |
| 400 | `code_incorrect` | pseudo inconnu, mal formé **ou** code faux ou mal formé (même réponse) |
| 400 | `mot_de_passe_incorrect` | suppression ou changement de mot de passe avec un mauvais mot de passe (actuel) |
| 400 | `choix_invalide` | `choix` est un nombre mais pas un entier de 0 à 3 (-1, 4, 1.5) |
| 400 | (standard, sans code) | connexion échouée (`auth-with-password`) |
| 401 | (standard) | jeton absent, invalide, expiré ou d'une autre collection (superutilisateur, `users`) ; tout jeton invalide ou expiré, même sur une route publique (D30) |
| 404 | `partie_introuvable` | identifiant inconnu ou mal formé **ou** partie d'un autre joueur ; pour `/historique/{id}`, aussi la partie en cours du joueur (même réponse, au corps identique, D134) |
| 409 | `partie_finie` | partie terminée ou abandonnée |
| 409 | `numero_invalide` | `numero` est un nombre mais pas celui de la question servie en attente (pas encore servi, hors de 1 – 5, non entier) |
| 409 | `deja_repondu` | réponse déjà enregistrée pour ce numéro |
| 400 | `avis_invalide` | texte hors de la règle après normalisation : vide, blancs seuls, plus de 1000 caractères (D86) |
| 409 | `avis_trop_recent` | avis moins de 10 minutes après le dernier avis transmis par ce compte (D90) |
| 400 | `signalement_invalide` | `motif` d'un autre texte que les quatre, ou `commentaire` hors de la règle de D86 / de 200 caractères (D119) |
| 409 | `signalement_trop_frequent` | déjà 5 signalements de ce compte dans l'heure qui précède (D119) |
| 429 | (standard) | limiteur (§ 4.1) |
| 503 | `banque_insuffisante` | moins de 5 questions actives |
| 503 | `avis_indisponible` | `ERUDITUS_AVIS_WEBHOOK` absente ou vide ; Discord injoignable, sans réponse en 5 s, ou statut autre que 2xx (D89). Le message ne dit rien de la cause ni de l'adresse |
| 404 | `salon_introuvable` | salon inconnu, mal formé, dont le compte n'est pas membre, dont il est exclu, ou supprimé : même réponse, au corps identique (D155) ; pour un membre parti, aussi la question et la réponse |
| 400 | `code_invalide` | code mal formé, inconnu, ou d'un salon démarré, fermé, expiré, dont le compte est exclu : même réponse (D143) |
| 409 | `code_essais_trop_nombreux` | déjà 10 codes refusés pour ce compte dans l'heure (D143) ; vérifié avant le code |
| 409 | `salon_complet` | 20 membres déjà (2 dans le premier sujet) |
| 403 | `pas_hote` | démarrer, régler ou exclure sans être l'hôte |
| 409 | `salon_demarre` | démarrer, régler ou exclure un salon qui n'est plus en attente |
| 409 | `joueurs_insuffisants` | démarrer à moins de 2 membres |
| 409 | `etape_invalide` | question demandée hors de son étape ; correction demandée avant la fin de sa marge |
| 409 | `reponse_fermee` | réponse reçue après la fin de la marge de sa question : rien n'est écrit |
| 400 | `reglages_invalides` | nombre de questions ou durée hors des valeurs de D146 (sujet 2) |
| 403 | `version_trop_ancienne` | route de salon, en-tête `X-Eruditus-Version` (absent ou vide = 1000) sous `versionMinimaleSalons` : rien n'est lu ni écrit, corps identique sur toutes les routes de salon (D162) ; en-tête illisible : `requete_invalide` |

Une route ne répond jamais 500 à une entrée mal formée (T32).

### 5.4 Avis (D87 – D90) et signalements (D119, D120)

`POST /avis`, dans cet ordre :

1. jeton de `eruditus_joueurs` (401 sinon), corps (§ 5.3) ;
2. `texte` : absent ou pas une chaîne → `requete_invalide` ; passé par la règle de `regles.md`
   § 7.1, hors de 1 – 1000 caractères → `avis_invalide` ;
3. `versionApp` et `android` : une chaîne qui suit son motif est gardée, tout le reste (absent,
   autre type, autre forme) devient « inconnue », sans jamais refuser :
   `versionApp` `^[0-9]{1,4}(\.[0-9]{1,4}){1,3}(-[a-z]{1,16})?$` (« 1.0.6 », « 1.0.0-preview ») ;
   `android` `^[0-9]{1,3}(\.[0-9]{1,3}){0,2}$` (« 15 », « 8.1.0 ») ;
4. `ERUDITUS_AVIS_WEBHOOK` absente ou vide → `avis_indisponible` ;
5. dans une transaction : `avis_envoye_le` à moins de `ERUDITUS_DELAI_AVIS_MS` (600 000) de
   maintenant → `avis_trop_recent` ; sinon `avis_envoye_le` = maintenant, ce qui réserve le
   créneau ;
6. hors transaction (rien n'est bloqué pendant l'attente), le message à Discord, 5 s au plus ;
7. 2xx → 200 `{}`. Autre statut, erreur ou délai dépassé → dans une transaction,
   `avis_envoye_le` reprend sa valeur précédente s'il vaut encore celle du point 5 (sinon un autre
   envoi l'a changée, et on n'y touche pas), puis `avis_indisponible`.

Message envoyé (`Content-Type: application/json`), rien d'autre :

```json
{
  "username": "Eruditus",
  "allowed_mentions": { "parse": [] },
  "embeds": [{
    "title": "Avis de Hibou_42",
    "description": "<texte après la règle>",
    "footer": { "text": "Eruditus 1.0.6 · Android 15" },
    "timestamp": "2026-11-21T18:04:05.123Z"
  }]
}
```

- Pseudo : celui du compte du jeton au moment de l'envoi, jamais un champ du corps (T39).
- Pas de `content` : le texte n'est que dans l'embed ; `allowed_mentions` vide empêche toute
  notification, `@everyone`, `@here`, `<@id>` et `<@&id>` compris (T40).
- Ni identifiant du joueur, ni IP, ni jeton, ni rien de la requête de l'app.
- Le texte n'est écrit nulle part sur le serveur (base, journaux) ; seule la date du point 5
  l'est.

`POST /signalement`, dans cet ordre :

1. jeton (401), corps (§ 5.3) : `partie` et `motif` des chaînes, `numero` un nombre, `commentaire`
   absent ou une chaîne, sinon `requete_invalide` ;
2. `motif` parmi les quatre, `commentaire` passé par la règle de `regles.md` § 7.1 puis de 0 à
   200 caractères, sinon `signalement_invalide` ;
3. partie du compte (`partie_introuvable` sinon, même réponse pour une partie d'un autre), quel
   que soit son état : on signale aussi après la 5e réponse ;
4. ligne de `eruditus_reponses` de ce `numero` (1 – 5) **répondue** (`repondue_le` non vide), sinon
   `numero_invalide` ;
5. dans une transaction : une ligne (`joueur`, `question`) existe déjà → 200 `{}`, rien d'écrit
   et rien envoyé ; sinon 5 lignes du compte créées depuis moins d'une heure →
   `signalement_trop_frequent` ; sinon la ligne est écrite, les lignes de la question sont
   comptées, et à 3 (D121) `observation` passe à vrai si au moins 50 questions restent
   servables ;
6. hors transaction, le message à Discord (D120), 5 s au plus ; son échec est sans effet ;
7. 200 `{}`.

Les autres champs du corps sont ignorés (T56, T57). Message (`Content-Type: application/json`) :

```json
{
  "username": "Eruditus",
  "allowed_mentions": { "parse": [] },
  "embeds": [{
    "title": "Question signalée · q-0042",
    "description": "<énoncé, tronqué à 1 000 caractères>",
    "fields": [
      { "name": "Bonne réponse", "value": "C. <texte du choix>" },
      { "name": "Motif", "value": "Réponse fausse" },
      { "name": "Signalements", "value": "3 / 3 · mise en observation" },
      { "name": "Commentaire", "value": "<texte>" }
    ],
    "footer": { "text": "Eruditus" },
    "timestamp": "2026-11-22T18:04:05.123Z"
  }]
}
```

- Le champ « Commentaire » n'existe que s'il y en a un. Motifs affichés : « Réponse fausse »,
  « Énoncé ambigu », « Explication fausse », « Autre ». Aucune mise en forme ajoutée aux textes.
- Ni pseudo, ni identifiant du joueur, ni IP, ni jeton (T61).

### 5.5 Elo (D103 – D111)

Règles : `regles.md` § 8. Constantes dans `pb_hooks/eruditus/config.js`, sans variable
d'environnement (D111) :

| constante | valeur |
|---|---|
| Elo de départ, plancher | 1000, 100 |
| difficulté des niveaux 1 – 5 | 800, 1200, 1600, 2000, 2400 |
| chance minimale du QCM | 0,25 |
| K du joueur | 40 sous 30 réponses comptées, 24 sous 200, 12 ensuite |
| seuil du statut provisoire et du classement | 30 réponses comptées |
| K des questions, réponses avant mouvement, écart maximal | 8, 30, 300 |

Tout se fait dans la transaction de la route. PocketBase sérialisant les écritures (§ 6.1,
point 5), deux réponses ne lisent jamais le même Elo ni la même difficulté.

**Question servie** (création de partie, ou `POST /parties/{id}/question` quand elle sert la
suivante) :

1. comptée si `difficulte` > 0, qu'aucune autre ligne de `eruditus_reponses` de ce joueur ne
   porte sur cette question (index (`joueur`, `question`)) **et** qu'aucune ligne de
   `eruditus_vues_salon` ne la lie à ce joueur (index unique (`joueur`, `question`), D151) ;
   sinon, rien d'autre (l'enjeu est alors `{ niveau, null, null }`, § 5.6) ;
2. P = `elo` du joueur, Q = `difficulte`, n = `elo_reponses`, K = 40 si n < 30, 24 si n < 200,
   12 sinon ; attendu E (`regles.md` § 8.2) ;
3. la ligne reçoit `elo_avant` = P, `elo_difficulte` = Q, `elo_k` = K et `elo_apres` = la perte,
   max(100, arrondi(P − K × E)) ;
4. le joueur reçoit `elo` = la perte et `elo_reponses` = n + 1.

Redemander la question en attente (`POST /parties/{id}/question` au retour au premier plan ou à la
recréation de l'écran, D66) ne passe pas par `servir` : ni perte, ni compteur, ni `elo_avant`,
`elo_difficulte`, `elo_k` ou `elo_apres` ne changent, une fois comme dix fois (T53).

**Réponse enregistrée** (`POST /parties/{id}/reponse`, après la correction), seulement si
`elo_avant` n'est pas vide :

5. E recalculé depuis `elo_avant` et `elo_difficulte` ; S = `correcte` ;
6. S = 1 : gain = max(100, arrondi(`elo_avant` + `elo_k` × (1 − E))) ; l'`elo` du joueur reçoit
   gain − `elo_apres`, puis `elo_apres` = gain. Le joueur n'a qu'une question comptée en attente
   à la fois (la suivante n'est servie qu'après la réponse, et créer une partie abandonne les
   autres, dont les questions ne peuvent plus être répondues) : son `elo` vaut alors la perte.
   S = 0 : rien, la perte reste ;
7. si `elo_k` ≠ 40 (joueur non provisoire quand la question a été servie) **et** que la réponse
   est donnée (`choix` non nul, pas hors délai) : si `difficulte_reponses` ≥ 30, `difficulte` =
   arrondi(Q − 8 × (S − E)), Q étant la difficulté actuelle, borné à la valeur du niveau ± 300 ;
   puis `difficulte_reponses` + 1. « Sans réponse » et hors délai : la difficulté et son compteur
   ne bougent pas (T52) ;
8. 5e réponse : `bilan.elo` = `{ valeur : elo du joueur, variation : somme des elo_apres −
   elo_avant des lignes comptées de la partie, revision : chacune des 5 questions avait déjà une
   ligne de ce joueur servie avant celle de la partie }`.

Une ligne servie jamais répondue (partie abandonnée) garde sa perte : abandonner compte comme
faux (T47), sans aucun traitement à l'abandon, et ne touche pas la difficulté.

**Lecture** : `elo` de `/moi` et `/classement/elo` ne lisent que `elo` et `elo_reponses` des
joueurs. Classés : `elo_reponses` ≥ 30 ; rang : 1 + classés à l'`elo` strictement supérieur ;
top 10 : `elo` décroissant puis `pseudo COLLATE NOCASE`, avec `RANK()` comme `/classement` ;
`restantes` : max(0, 30 − `elo_reponses`). Index (`elo`). `revision` de `/moi` : une seule
requête, « existe-t-il une question active sans aucune ligne de ce joueur ? », par l'index
(`joueur`, `question`), bornée par le nombre de questions. Rien n'agrège les réponses : la
lecture ne ralentit pas quand les réponses s'accumulent. `score`, `rang` et
`classes` par points sont calculés comme avant (`classement.js`), et `/classement` ne change pas.

### 5.6 Enjeu, empreinte et historique (D125 – D135)

Règles : `regles.md` § 8.8 et § 10. Constantes nouvelles dans `config.js` (D111) : les quatre seuils
des niveaux (1000, 1400, 1800, 2200), 20 parties par page, 50 points de courbe.

**Fonction unique** (D125). Les hooks ont une seule fonction qui prend P, Q, K et rend l'attendu E,
la perte et le gain (arrondis, plancher compris). Le service (§ 5.5, point 3), la réponse correcte
(point 6) et l'enjeu l'appellent : aucune autre formule dans le code. `enjeu.gain` = gain − P,
`enjeu.perte` = P − perte.

**Au service** d'une question (création de partie, question suivante) :

1. la ligne reçoit `question_empreinte` = `$security.sha256(enonce + "\n" + choix JSON + "\n" +
   bonne_reponse)` (D130), comptée ou non ;
2. comptée : § 5.5, points 1 à 4, et `elo_difficulte` = Q ; non comptée mais avec niveau :
   `elo_difficulte` = la difficulté actuelle, sans autre effet ;
3. `question.enjeu` : comptée, `{ niveau(Q), gain, perte }` ; non comptée avec niveau,
   `{ niveau(Q), null, null }` ; sans niveau, `{ null, null, null }`. `niveau(Q)` : 1 à 5 par les
   seuils de D126.

**Redemande** (§ 5.5) : ni empreinte, ni ligne, ni Elo ne changent ; `enjeu` est recalculé depuis
`elo_avant`, `elo_difficulte` et `elo_k` de la ligne, jamais de la question ni du joueur (T64).

**Réponse enregistrée** : `correction.elo` = `{ niveau(elo_difficulte), variation }`, `variation` =
`elo_apres − elo_avant` de la ligne **après** la mise à jour du § 5.5 (point 6), `null` si
`elo_avant` est vide ; `niveau` `null` si `elo_difficulte` est vide.

**Historique** (D131 – D134). Routes en lecture seule : aucune écriture, aucune partie
abandonnée au passage, aucune question servie. Le jeton doit être celui d'un joueur (§ 6.2).

- Liste : `eruditus_parties` du joueur, `etat` ≠ `en_cours`, `created` décroissant puis `id`
  décroissant, 21 lignes lues (la 21e dit s'il y a une suite) ; curseur = `created` et `id`,
  encodés ensemble ; condition `created < c OR (created = c AND id < i)`. Les lignes des 20 parties
  d'une seule requête sur `partie` : `bonnes` = lignes `correcte`, `servies` = nombre de lignes,
  `elo.variation` = somme des `elo_apres − elo_avant` des lignes comptées (`null` sans), `elo.valeur`
  = `elo_apres` de la ligne comptée de plus grand `numero`.
- Détail : la partie doit être au joueur **et** ne pas être `en_cours`, sinon `partie_introuvable`,
  corps identique dans tous les cas (inconnue, mal formée, d'un autre, en cours). Une entrée par
  ligne de `eruditus_reponses`, par `numero` ; `statut` : `non_repondue` si `repondue_le` est vide ;
  sinon `hors_delai` si `hors_delai`, `juste` si `correcte`, `sans_reponse` si `choix` = 0, `fausse`.
- `detail` : `retiree` si la question n'est plus `active` ou est en `observation` ; sinon
  `modifiee` si `question_empreinte` est vide ou différente de l'empreinte calculée aujourd'hui ;
  sinon `ok`. Seulement alors : `enonce` et `choix` ; et, la question étant répondue, `choixJoueur`,
  `bonneReponse`, `explication`, `source` (conversion des indices du § 3.2, en un seul endroit).
  Jamais ce qui est caché au § 3 (`difficulte`, `elo_*`, `question_empreinte`, `ref`, `observation`,
  identifiants de question) ni les données d'un autre joueur.
- `niveau` : niveau de `elo_difficulte` de la ligne ; `variation` : `elo_apres − elo_avant`, `null`
  si la ligne n'est pas comptée.
- Courbe : les lignes comptées des parties non en cours du joueur, regroupées par partie, les 50
  parties les plus récentes ; un point par partie, `elo` = `elo_apres` de sa dernière ligne comptée,
  `date` = `created` de la partie ; `depart` = `elo_avant` de la première ligne comptée de la plus
  ancienne ; `provisoire` = `elo_reponses` < 30. Aucune partie comptée : `depart` `null`, `points`
  vide.

**Coût** : liste et détail lisent au plus 20 × 5 lignes par l'index unique (`partie`, `numero`) et
les questions par leur identifiant ; la courbe, 50 × 5 ; rien ne grandit avec le nombre de parties
jouées, hors de la page demandée. Elles passent sous la règle générale du limiteur (§ 4.1) : aucune
règle nouvelle.

### 5.7 Salons (D139 – D158)

Règles : `regles.md` § 11. Module `pb_hooks/eruditus/salons.js`. Constantes dans `config.js`
(D111) : 20 membres au plus (2 dans le premier sujet), 2 au moins, annonce 3 000 ms, marge
2 000 ms, correction 10 000 ms, attente 30 min, conservation 24 h, 10 essais de code par heure,
l'alphabet et la longueur du code, les réglages permis (D146) et ceux du premier sujet (1 question,
20 000 ms). Les durées se lisent aussi dans `ERUDITUS_SALON_ANNONCE_MS`, `_MARGE_MS`,
`_CORRECTION_MS`, `_ATTENTE_MS`, `_CONSERVATION_MS` et `_QUESTION_MS` (premier sujet), pour les
tests seulement (§ 10), jamais définies sur le VPS (D35).

**Objet `salon`** (même forme dans toutes les réponses) :

| champ | contenu |
|---|---|
| `id` | identifiant du salon |
| `etat` | `attente`, `demarre`, `fini`, `expire`, `ferme`, calculé à l'heure du serveur |
| `code` | le code, en attente seulement ; `null` ensuite |
| `hote` | pseudo de l'hôte ; `estHote` : le compte est l'hôte |
| `joueursMax`, `nombreQuestions` | entiers |
| `horaire` | `{ demarreLe, annonceMs, questionMs, margeMs, correctionMs }` (`demarreLe` `null` en attente), en ms depuis l'epoch et en ms |
| `etape` | `{ nom, numero, debut, fin }` : `nom` = `attente`, `annonce`, `question`, `marge`, `correction`, `fin` ; `numero` `null` hors question, marge et correction |
| `maintenant` | heure du serveur, ms depuis l'epoch |
| `joueurs` | membres et partis : `{ pseudo, hote, moi, parti, repondu }` ; `repondu` (booléen) pendant la question et la marge en cours seulement, `null` sinon |
| `classement` | `[{ rang, pseudo, points, bonnes, moi, parti }]` sur les questions déjà corrigées ; vide avant la première correction |

**`question`** : `{ numero, total, enonce, choix, points, debut, fin, maintenant }` (`fin` = fin du
chrono, sans la marge). **`correction`** : `{ numero, enonce, choixTextes, choix, correcte, points,
bonneReponse, explication, source }` : `enonce` et `choixTextes` (les 4 textes, dans l'ordre) sont
ceux de la question k servie, pour qu'un joueur absent pendant la question (veille, coupure, app
tuée) les retrouve à la correction ; `choix` 0 – 3 ou `null` sans réponse ; `explication` et
`source` texte ou `null` (D97). `enonce` et `choixTextes` sont un ajout (D22) : la v1.0.14 lit déjà
`choix` comme le choix du joueur, il ne change pas.

**Étape** à l'heure t du serveur, salon démarré (D141) : t0 = `demarre_le` + annonce ; pas = D +
marge + correction ; avant t0 : `annonce` ; sinon k = ⌊(t − t0) / pas⌋ + 1 et r = (t − t0) mod pas :
r < D → `question` k, r < D + marge → `marge` k, sinon `correction` k ; k > n → `fin`. En attente :
`expire` si t ≥ `created` + 30 min. Aucune écriture pour passer d'une étape à l'autre.

Précisions de l'étape et des routes (sujet 1) :

- Salon jamais démarré (en attente, expiré ou fermé) : `etape` = `{ nom : attente, numero : null,
  debut : created, fin : created + 30 min }`. Après la dernière correction : `{ nom : fin, numero :
  null, debut : fin du salon, fin : null }`.
- **L'app lit `etat` avant `etape`** : `ferme` et `expire` s'affichent comme tels (écrans § 18.2),
  bien que leur `etape` soit `attente` ; `demarre` et `fini` passent ensuite par `etape`.
- Réponse dans un salon jamais démarré (en attente, expiré ou fermé) : `numero_invalide`.
- Un membre `parti` pendant l'attente revient par le code tant que le salon est en attente (il
  redevient `membre`, dans la limite des places) ; après le démarrage, le code est mort.
- Identifiant vide : seul `GET /salons/` répond `salon_introuvable` (route dédiée, comme
  `/historique/`). Pour les routes POST, `/salons//…` est redirigé par le routeur de Go avant les
  hooks : l'app ne construit jamais ce chemin.

**Version de l'app** (D161, D162) : `VERSION_MINIMALE_SALONS` (1000) dans `config.js`, lue aussi
dans `ERUDITUS_VERSION_MINIMALE_SALONS` pour les tests seulement (§ 10), jamais définie sur le VPS.
Chaque route de salon lit la première valeur de `X-Eruditus-Version` : absente ou vide → 1000 ;
1 à 9 chiffres ASCII → cet entier ; autre chose → `requete_invalide`. Sous le minimum → 403
`version_trop_ancienne`. Cette vérification passe juste après le jeton, avant le corps : rien
n'est lu ni écrit (ni salon, ni membre, ni réponse, ni vue, ni `code_essais`). Les routes hors
salon ignorent l'en-tête.

**Routes**, toutes dans une transaction, jeton de `eruditus_joueurs` exigé (§ 6.2). Ordre des
vérifications : jeton, version (D162), corps, champs, salon et appartenance (`salon_introuvable`),
état, étape, numéro. Un membre `parti` lit encore l'état et les corrections (classement final compris) ; la
question et la réponse lui répondent `salon_introuvable`.

- `POST /salons` : quitte le salon vivant du compte (et le ferme s'il en est l'hôte en attente),
  tire un code (5 essais contre l'index unique), crée le salon et le membre hôte.
- `POST /salons/rejoindre` : limite du compte (`code_essais_trop_nombreux`) ; code normalisé
  (majuscules, sans espaces) puis cherché parmi les salons en attente non expirés ; refus →
  `code_essais` + 1 (fenêtre remise à zéro après 1 h) et `code_invalide`. Exclu : `code_invalide`.
  Déjà membre : renvoie le salon. Plein : `salon_complet`. Sinon quitte son salon vivant et devient
  membre. Deux arrivées pour la dernière place : la transaction en accepte une (T95).
- `GET /salons/actuel` : le salon `attente` non expiré ou `demarre` non fini où le compte est
  `membre`, sinon `null`.
- `GET /salons/{id}` : l'objet `salon`, en lecture seule.
- `POST /salons/{id}/demarrer` : hôte (`pas_hote`), en attente (`salon_demarre`), 2 membres au
  moins (`joueurs_insuffisants`) ; tire les questions (D148 : d'abord celles sans ligne de
  `eruditus_vues_salon` pour aucun membre, au hasard, puis par `vue_le` maximal croissant ;
  `banque_insuffisante` s'il en manque), fige `points` (niveau de D126 depuis `difficulte`, 0 →
  1 point), écrit `demarre_le` = maintenant, `etat` = `demarre`, vide `code`.
- `POST /salons/{id}/quitter` : hôte en attente → `etat` = `ferme`, `ferme_le`, code vidé ; sinon
  le membre passe `parti`. Toujours 204, même déjà parti.
- `POST /salons/{id}/question` : étape `question` (sinon `etape_invalide`) ; écrit ou met à jour
  la vue (D150) ; renvoie la question k. Une redemande renvoie la même, rien d'autre ne change.
- `POST /salons/{id}/reponse` : membre non parti ; `numero` entier = k de l'étape `question` ou
  `marge` en cours (sinon `numero_invalide`, ou `reponse_fermee` si la marge de ce numéro est
  passée) ; `choix` entier 0 – 3 (`choix_invalide` ; `null` refusé : `requete_invalide`, l'absence
  vaut sans réponse) ; déjà répondu : `deja_repondu`. Écrit `correcte`, `points` (ceux du tirage
  si correcte, sinon 0), `temps_ms` = maintenant − début de la question k.
- `POST /salons/{id}/correction` : `numero` entier de 1 à n, dont la marge est passée (sinon
  `etape_invalide`) ; écrit ou met à jour la vue (D150) ; renvoie la correction du compte et le
  `salon` (son classement compris). Permise jusqu'à la suppression du salon, aussi pour un membre
  parti.
- Sujet 2 : `reglages` (hôte, en attente, valeurs de D146, sinon `reglages_invalides`) ; `exclure`
  (hôte, en attente, pseudo d'un membre autre que lui, sinon `requete_invalide` ; le membre passe
  `exclu`).
- Sujet 3 : `signalement` (D153) : comme `POST /signalement` (§ 5.4), la question étant retrouvée
  par le salon et le `numero`, dont la marge doit être passée (`numero_invalide` sinon).

**Purge** (D142) : la fonction `purgerSalons(maintenant)` de `salons.js` supprime, par lots, les
salons finis, expirés ou fermés depuis plus de 24 h (cascade : membres, réponses). Elle ne touche
jamais `eruditus_vues_salon`. `cronAdd("eruditus_salons_purge", "*/10 * * * *", …)` et la commande
`eruditus-salons-purge` ne font que l'appeler. Les tests appellent la fonction directement (§ 10) ; aucun ne dépend du déclenchement
d'une tâche planifiée.

**Coût** : l'état lit au plus 20 membres et 20 × 40 réponses par les index (`salon`, …) ; le
tirage, les vues des 20 membres par l'index (`joueur`, `question`) ; rien ne grandit avec le nombre
de salons. Écritures par question : au plus 20 réponses et 20 vues.

---

## 6. Sécurité de l'API

### 6.1 Principes

1. **Le serveur décide de tout** (D8) : questions tirées, chrono, correction, points, score,
   classement. L'app n'envoie que des choix ; aucune valeur qu'elle envoie n'est crue sans
   vérification, et les champs inattendus sont ignorés (T2, T27).
2. **Surface minimale** : règles de toutes les collections fermées, API batch désactivée,
   collection `users` fermée. Seules routes publiques : `/info`, `/comptes`,
   `/comptes/recuperation` et `auth-with-password`. Seule requête sortante : le webhook des avis
   (D92, § 6.8).
3. **Défense en profondeur** : la bonne réponse, l'explication, la source, le niveau, l'Elo, la
   difficulté, leurs compteurs et l'empreinte du code sont cachés (`hidden`) en plus des règles
   fermées ; les réponses des routes sont construites champ par champ.
4. **Entrées validées strictement** : types, bornes, longueur ; corps limité à 16 Ko.
5. **Écritures atomiques** : chaque action (vérifications et écritures) se fait dans une
   transaction. PocketBase passe toutes les écritures par une seule connexion : deux transactions
   ne s'entremêlent jamais, et la seconde voit la réponse enregistrée par la première (T28).
   L'index unique (`partie`, `numero`) empêche en plus de servir deux fois le même numéro.
6. **Messages muets** : une erreur ne révèle ni une bonne réponse, ni l'existence d'un pseudo à la
   connexion ou à la récupération, ni l'existence de la partie d'un autre joueur. Seuls la
   création de compte et le changement de pseudo disent qu'un pseudo est pris, ce qui est
   inévitable (les pseudos sont publics au classement) ; tous deux sont limités par IP.
   `avis_indisponible` ne dit ni la cause ni l'adresse du webhook (§ 6.8).

### 6.2 Règles d'accès par collection

| collection | list | view | create | update | delete | autres |
|---|---|---|---|---|---|---|
| `eruditus_joueurs` | `null` | `null` | `null` | `null` | `null` | `authRule ""`, `manageRule null` |
| `eruditus_questions` | `null` | `null` | `null` | `null` | `null` | |
| `eruditus_parties` | `null` | `null` | `null` | `null` | `null` | |
| `eruditus_reponses` | `null` | `null` | `null` | `null` | `null` | |
| `eruditus_salons` | `null` | `null` | `null` | `null` | `null` | |
| `eruditus_salon_membres` | `null` | `null` | `null` | `null` | `null` | |
| `eruditus_salon_reponses` | `null` | `null` | `null` | `null` | `null` | |
| `eruditus_vues_salon` | `null` | `null` | `null` | `null` | `null` | durable (D150) |
| `users` | `null` | `null` | `null` | `null` | `null` | fermée, inutilisée |

Les routes protégées exigent `$apis.requireAuth("eruditus_joueurs")` : un jeton de superutilisateur
ou de toute autre collection est refusé (T14).

### 6.3 Score et bonne réponse

- **Score écrit par le serveur seul** : aucun champ de score n'existe ; le score se calcule à partir
  de `eruditus_reponses`, que seuls les hooks écrivent (D17).
- **Bonne réponse cachée** : `bonne_reponse` est `hidden` et sa collection fermée. Elle n'apparaît
  que dans la correction de la question à laquelle le joueur vient de répondre (D16, T18).
- **Explication et source, après le verdict seulement** (D97) : cachées comme la bonne réponse,
  qu'elles disent souvent. Elles n'apparaissent que dans la correction, construite une fois la
  réponse enregistrée (choix, sans réponse ou hors délai), et ce sont celles de la question
  corrigée ; jamais dans une question servie ou redemandée, ni dans une erreur (T45). `niveau`
  n'apparaît dans aucune réponse (T46).
- **Elo écrit par le serveur seul** (D106) : l'Elo, le compteur, la difficulté et les champs Elo
  des réponses sont cachés et écrits par les hooks seuls ; aucune route ne lit un Elo, une
  difficulté, un K ou une variation dans la requête (T50). L'Elo d'un joueur n'est renvoyé qu'à
  lui (`/moi`, `bilan`) et, une fois classé, dans les lignes du classement par Elo ; compteurs,
  K, difficulté, Elo avant et après, jamais (T51).

### 6.4 Comptes et jetons

- Limite de tentatives par IP : § 4.1.
- Mot de passe haché par PocketBase (bcrypt) ; code de récupération en SHA-256, comparé en temps
  constant (`regles.md` § 1.6).
- Jeton : JWT de PocketBase valable 30 jours, signé avec le secret de la collection et la
  `tokenKey` du compte. Changer le mot de passe (récupération, changement de mot de passe) ou la
  `tokenKey` (déconnexion) invalide tous les jetons du compte (T12, T13, T37) ; le changement de
  mot de passe renvoie un jeton neuf au téléphone qui l'a demandé (D81). Changer de pseudo ne
  touche pas aux jetons.
- Jamais de jeton sur une route publique, `auth-with-password` compris (D30) : un jeton expiré
  y donne 401.
- Dans l'app : **jeton stocké chiffré, jamais le mot de passe** ni le code de récupération
  (`donnees.md`).

### 6.5 HTTPS seulement (D24)

- Côté serveur : le proxy HTTPS (hors dépôt, prérequis du § 1).
- Côté app : `android:usesCleartextTraffic="false"` et une configuration de sécurité réseau sans
  aucune exception en clair ; l'URL du serveur est une constante de build, fournie hors dépôt
  (D36), et **le build échoue si elle ne commence pas par `https://`**.
- Pas d'épinglage de certificat : le proxy renouvelle ses certificats, et un épinglage
  mal tenu couperait l'app de tous ses joueurs.

### 6.6 Compatibilité avec la version précédente de l'app (D22)

- Les routes `/api/eruditus/v1/` ne changent **que par ajout** : nouveau champ de réponse,
  nouvelle route, nouveau champ de requête facultatif, nouveau code d'erreur. **Jamais** : retirer
  ou renommer un champ, changer son type ou son sens, rendre obligatoire un champ de requête,
  changer le statut ou le code d'une erreur existante.
- Un changement incompatible passe par de nouvelles routes `/v2/` à côté des `/v1/`. Celles-ci
  restent jusqu'à ce que `versionMinimale` dépasse toutes les versions de l'app qui les appellent.
- Migrations : jamais modifiées après déploiement ; un champ n'est retiré que lorsque plus aucune
  route ne le lit.
- Ordre : le serveur est déployé, tests passés, **avant** la publication de l'app qui s'en sert.
  Le merge publiant l'app aussitôt, un changement de `pb_migrations` ou `pb_hooks` se déploie
  depuis sa branche, avant le merge (D51, `publication.md` § 5).
- Les tests de contrat de la v1 (forme de chaque réponse) ne sont jamais modifiés, seulement
  complétés.
- `versionMinimaleSalons` (D161) ferme les salons à une app trop ancienne sans toucher au solo :
  elle monte, à la main et hors des heures de jeu, quand le salon change de façon incompatible ;
  `versionMinimale` reste réservée à ce qui casserait toute l'app.

### 6.7 Limites connues, acceptées en v1

- **Comptes multiples** : un second compte peut récolter les bonnes réponses (montrées après
  chaque réponse) au profit d'un premier. Le limiteur de création de comptes le freine, rien ne
  l'empêche (`SPEC.md` § 5.2).
- **Comptes multiples et Elo** (D113) : un second compte qui a vu les questions peut souffler les
  réponses au premier ; un compte supprimé puis recréé (pseudo compris, D14) repart de 1000 avec
  des questions neuves pour lui, mais dont il connaît les réponses. L'Elo monte alors sans
  mérite ; comme pour les points, le limiteur de création le freine, rien ne l'empêche. Les
  comptes provisoires ne peuvent pas déplacer la difficulté des questions, et les autres de ± 300
  au plus (T52).
- **Voir puis abandonner** : une question servie puis abandonnée compte comme vue, pas comme
  réussie ; elle pourra rapporter plus tard. C'est le même effet que d'apprendre la réponse après
  une erreur. Pour l'Elo, elle compte comme fausse, et seulement à sa première tentative (T47).
- **Perte visible pendant une question** : pendant une question comptée (23 s au plus, délai et
  marge), l'Elo du joueur, au classement comme dans `/moi`, compte déjà la perte (§ 5.5) ; après
  un abandon, elle reste.
- **Difficulté lente à bouger** : chaque joueur ne tente une question qu'une fois ; il faut donc
  30 joueurs non provisoires différents sur une question avant qu'elle bouge. Avec peu de
  joueurs, elle reste celle de son niveau.
- **Elo figé sans nouvelles questions** : un joueur qui a vu toute la banque ne gagne ni ne perd
  plus rien, jusqu'aux questions suivantes ; ses parties sont des révisions, et l'app le dit
  (`revision`, D112).
- **Recherche pendant le chrono** : 20 s la limitent sans l'empêcher.
- **Force brute répartie sur beaucoup d'IP** : la limite est par IP, sans verrou par compte
  (`SPEC.md` § 5.2).
- **Déconnexion sans réseau** : le jeton oublié par le téléphone reste valable jusqu'à son
  expiration.
- **Avis mis en forme par Discord** : le texte est transmis tel quel ; Discord en interprète le
  markdown (gras, listes, liens masqués). Il n'est lu que par le mainteneur, et aucune mention ne
  notifie (D88).
- **Arrêt du serveur pendant l'envoi d'un avis** : le créneau réservé (§ 5.4, point 5) n'est pas
  rendu ; le compte attend 10 minutes, même si l'avis n'est pas parti.
- **Discord qui publie l'avis mais répond après 5 s** : pour le serveur, c'est un échec ; le délai
  est rendu et l'app affiche `avis_indisponible`. Si le joueur renvoie, l'avis arrive deux fois.
  Accepté.
- **Avis depuis beaucoup de comptes** : la limite est d'un avis par compte et de 5 par IP et par
  heure ; des comptes créés sur beaucoup d'IP pourraient remplir le salon Discord. Remède du
  mainteneur, sans aucun déploiement : vider `ERUDITUS_AVIS_WEBHOOK` sur le conteneur (la route
  répond alors `avis_indisponible`), ou régénérer le webhook dans Discord (l'ancienne adresse ne
  marche plus, la route répond `avis_indisponible` jusqu'à ce que la nouvelle soit réglée).

- **Signalements : trois comptes suffisent** (D123) : trois comptes vivants qui ont tous reçu et
  répondu à une question peuvent la retirer du jeu. Le limiteur de création de comptes (§ 4.1) les
  freine, rien ne l'empêche. À 5 signalements par heure et par compte, ils retirent 5 questions
  par heure au plus ; le plancher de 50 questions servables garde la partie possible, et chaque
  signalement arrive sur Discord. Remise en jeu : § 9.
- **Signalements et parties en cours** (D122) : la partie qui a déjà la question la sert jusqu'au
  bout, et la réponse compte pour l'Elo du joueur, même si la question est fausse. L'Elo déjà
  compté n'est jamais recalculé.
- **L'enjeu révèle la difficulté** (D128) : avec son Elo, le joueur peut retrouver la difficulté
  de la question et K à partir du gain et de la perte annoncés. La difficulté ne dit rien de la
  bonne réponse.
- **Historique et questions retouchées** (D132) : une question dont l'énoncé, les choix ou la
  bonne réponse changent après coup (l'import) n'a plus de détail dans l'historique ; une question
  retirée ou en observation non plus, sans qu'on dise laquelle des deux. L'Elo déjà compté n'est
  pas recalculé (D123). Les parties d'avant l'empreinte n'ont pas de détail ; avant l'Elo, pas de
  variation. Une partie abandonnée par inactivité n'apparaît qu'au prochain `POST /parties`.
- **Courbe et perte en cours** : la partie en cours étant exclue, `/moi` peut différer du dernier
  point de la courbe pendant une question comptée (§ 5.5).
- **Signalement sans Discord** : la base fait foi ; si Discord ne reçoit pas le message, la
  question est retirée sans que le mainteneur le sache avant de lire la collection.
- **Salons : récolte par un second compte** (D159) : la correction commune montre la bonne
  réponse à tous les membres. Un second compte du même joueur, ou un ami, peut la lui donner pour
  le solo ; D151 ne protège que le compte qui a vu la question. C'est la limite des comptes
  multiples (D113), que les salons rendent plus facile.
- **Salons : solo et salon en même temps** : un compte qui a une question en cours en solo sur un
  téléphone et la reçoit corrigée en salon sur un autre peut répondre juste en solo, dans les 23 s
  du solo. D151 se décide au service ; il faudrait deux téléphones et le hasard du tirage.
- **Salons : départage par le temps** : le temps cumulé, mesuré à la réception, favorise le
  meilleur réseau ; il ne sert qu'à départager des joueurs à égalité de points et de bonnes
  réponses.
- **Salons : chrono commun** : à la moitié de l'aller-retour près (50 à 150 ms en 4G) ; la marge de
  2 s absorbe le reste. Un téléphone en veille ne voit pas les questions qui passent pendant ce
  temps.
- **Salons : 10 s de correction** : courtes pour lire l'explication avec TalkBack ou à 200 % ;
  la correction reste lisible depuis le classement final (piste du temps prolongé, `SPEC.md`
  § 5.2).
- **Salons : codes devinés depuis beaucoup d'IP** : 32⁶ codes, quelques salons en attente à la
  fois, 30 min de vie ; 1 000 IP à 120 essais par heure trouveraient un code d'un salon donné avec
  une probabilité de l'ordre de 10⁻⁴ par heure. Le pire : quelqu'un entre dans un salon d'amis,
  que l'hôte voit et exclut (sujet 2).
- **Salons : vues et compte supprimé** : supprimer son compte efface ses vues en salon ; un compte
  recréé repart sans elles, comme pour les questions du solo (D113).
- **Salons : arrêt du serveur** : l'horaire continue à l'heure réelle ; les étapes passées pendant
  l'arrêt (déploiement compris) sont perdues pour tous, sans réponse. Déployer hors des heures de
  jeu.
- **Salons : purge à 10 minutes près** : un salon peut vivre jusqu'à 24 h 10 min après sa fin.
- **Salons : salle d'attente** : un arrivant apparaît jusqu'à 2 s plus tard chez les autres
  (interrogation, D140).
- **Salons : version déclarée** (D162) : `X-Eruditus-Version` est écrit par l'app, qui peut
  mentir ; un client modifié passe la barrière. Elle protège la compatibilité, pas la sécurité :
  rien d'autre ne s'y fie, et chaque route valide tout comme avant.
- **Salons : minimum remonté** (D161, D163) : dès le déploiement, un joueur sous le minimum est
  arrêté en plein salon ; il reste membre, sans réponse aux questions suivantes, et un hôte en
  attente laisse son salon jusqu'à l'expiration (30 min). Les v1.0.14 et v1.0.15 affichent leur
  message générique, pas « Mets à jour ». Remonter hors des heures de jeu.

### 6.8 Webhook des avis et des signalements (D89, D92, D120)

- Seule requête sortante du serveur : `POST` HTTPS vers l'adresse de `ERUDITUS_AVIS_WEBHOOK`,
  pour chaque avis accepté par les points 1 – 5 du § 5.4 et chaque nouveau signalement écrit
  (D120), jamais autrement (aucune route ne prend
  une adresse en entrée).
- L'adresse contient le secret du webhook : elle n'est écrite que dans l'environnement du
  conteneur (§ 1). Jamais dans le dépôt, l'APK, `deploy.env`, une réponse, un message d'erreur
  ou un journal : les hooks attrapent toute erreur de l'envoi sans l'écrire ni la laisser sortir
  (PocketBase journaliserait une erreur sortie d'une route, avec l'adresse), et n'écrivent pas la
  réponse de Discord.
- Discord attendu 5 s au plus ; l'app attend 10 s (D52), le serveur répond donc toujours avant.

---

## 7. Tentatives de triche à faire échouer

Chacune est au moins un test serveur (§ 10). « Refusé » = statut d'erreur attendu (§ 5.3) **et**
aucune donnée modifiée.

**Comptes**

| n° | tentative | attendu |
|---|---|---|
| T1 | Créer un compte par l'API standard (`POST /api/collections/eruditus_joueurs/records`) | refusé |
| T2 | Créer un compte par la route avec des champs en plus (`email`, `verified`, `code_recuperation`, `score`, `id`, mot de passe déjà haché) | compte créé, ces champs ignorés |
| T3 | Pseudo invalide : 2 ou 21 caractères, espace, accent, tiret, emoji, caractère de contrôle, chaîne vide, nombre au lieu d'un texte | refusé |
| T4 | Pseudo réservé ou déjà pris en changeant la casse (« ADMIN », « Eruditus_1 », « HIBOU » quand « hibou » existe) | refusé |
| T5 | Mot de passe de 7 ou de 72 caractères | refusé |
| T6 | Créer un compte dans la collection `users` | refusé |
| T7 | Lister ou lire des joueurs par l'API standard, avec ou sans jeton ; chercher `password`, `tokenKey`, `code_recuperation`, `pseudo_modifie_le`, `avis_envoye_le` ou `email` dans toute réponse de toute route, connexion et renouvellement compris (D33) | refusé ; jamais présents |
| T8 | Modifier son propre compte par l'API standard (pseudo, mot de passe, code, champs système) | refusé |
| T9 | Supprimer un compte par l'API standard (le sien ou un autre) ; par la route avec un mauvais mot de passe | refusé, rien d'effacé |
| T10 | Force brute de la connexion : plus de 5 essais en une minute depuis une IP ; puis depuis une autre IP | 429 ; compteur distinct pour l'autre IP |
| T11 | Force brute du code de récupération au-delà de la limite ; pseudo inconnu et code faux comparés | 429 ; même erreur dans les deux cas |
| T12 | Réutiliser un code de récupération déjà utilisé ; réutiliser l'ancien jeton ou l'ancien mot de passe après une récupération | refusé |
| T13 | Jeton après déconnexion, après suppression du compte, expiré, altéré d'un caractère, signé par une autre clé | 401 |
| T14 | Jeton de superutilisateur ou de `users` sur une route Eruditus | refusé |
| T15 | Route protégée sans jeton | 401 |

**Partie**

| n° | tentative | attendu |
|---|---|---|
| T16 | Lister ou lire `eruditus_questions` par l'API standard, avec ou sans jeton | refusé |
| T17 | Lire, créer, modifier ou supprimer des parties ou des réponses par l'API standard | refusé |
| T18 | Chercher la bonne réponse dans la création de partie, une question servie, une question redemandée ou une erreur | jamais présente avant la réponse |
| T19 | Répondre à la partie d'un autre joueur, ou lui demander une question | 404, sa partie inchangée |
| T20 | Répondre deux fois au même numéro (même choix ou autre) | refusé, score inchangé |
| T21 | Répondre à un numéro pas encore servi, déjà répondu, ou hors de 1 – 5 | refusé |
| T22 | Choix invalide : -1, 4, `"2"`, 1.5, `true`, absent | refusé, rien d'enregistré |
| T23 | Répondre après le délai et la marge | enregistré hors délai, 0 point, correction renvoyée |
| T24 | Redemander la question en cours pour relancer le chrono | même question, temps restant qui continue de baisser |
| T25 | Réussir une question déjà réussie dans une partie précédente | 0 point, raison `deja_reussie` |
| T26 | Répondre à une partie abandonnée (une nouvelle a été créée, ou 30 min d'inactivité) ou terminée | refusé |
| T27 | Envoyer `point`, `score`, `correcte`, `horsDelai` ou `bonneReponse` dans la requête | ignorés |
| T28 | Envoyer la même bonne réponse 10 fois en parallèle | une seule enregistrée, score + 1 au plus |
| T29 | Créer des parties en rafale | 429 au-delà de la limite |

**Classement**

| n° | tentative | attendu |
|---|---|---|
| T30 | Lire `/classement` ou `/moi` sans jeton ; chercher dans les lignes autre chose que rang, pseudo et score | 401 ; rien d'autre |
| T31 | Supprimer un compte classé, puis recréer le même pseudo | l'ancien disparaît du classement ; le nouveau part de 0 sans rien hériter |

**Général**

| n° | tentative | attendu |
|---|---|---|
| T32 | Corps de plus de 16 Ko, JSON invalide, mauvais `Content-Type` | refusé, jamais de 500 |
| T33 | Appeler l'API batch (`POST /api/batch`) | refusé (désactivée) |

**Paramètres (D79 – D82)**

| n° | tentative | attendu |
|---|---|---|
| T34 | Prendre le pseudo d'un autre en changeant le sien (même casse ou autre casse) ; prendre un pseudo réservé ou invalide | refusé (`pseudo_pris`, `pseudo_reserve`, `pseudo_invalide`) ; aucun pseudo ne change |
| T35 | Enchaîner les changements de pseudo avant la fin du délai ; essayer des pseudos au-delà de la limite par IP | `pseudo_trop_recent`, pseudo inchangé ; 429 |
| T36 | Changer de mot de passe avec un mot de passe actuel faux, ou celui d'un autre joueur ; force brute au-delà de la limite | `mot_de_passe_incorrect`, puis 429 ; mot de passe et jetons inchangés |
| T37 | Après un changement de mot de passe, réutiliser l'ancien jeton (ce téléphone, un autre appareil) ou l'ancien mot de passe | 401 ; connexion refusée ; le jeton neuf et le nouveau mot de passe marchent |
| T38 | Changer le pseudo ou le mot de passe d'un autre joueur : jeton de A avec l'`id` ou le pseudo de B dans le corps ; jeton de superutilisateur ou de `users` ; sans jeton ; champs en plus (`id`, `tokenKey`, `password`, `code_recuperation`, `pseudo_modifie_le`, `email`, `verified`, `score`) | seul le compte du jeton change, champs en plus ignorés ; 401 sans jeton ou avec un jeton d'une autre collection |

**Avis (D85 – D92)**

Ici, « transmis » se lit sur le faux webhook des tests (§ 10).

| n° | tentative | attendu |
|---|---|---|
| T39 | Signer l'avis d'un autre : jeton de A avec `pseudo`, `joueur`, `id` de B dans le corps ; champs du message Discord dans le corps (`username`, `content`, `embeds`, `allowed_mentions`, `avatar_url`) ; `versionApp` et `android` forgés (texte long, markdown, `@everyone`, nombre, objet) | un seul message, titré « Avis de A », ces champs ignorés ; versions forgées → « inconnue », jamais un refus ; le délai de B intact |
| T40 | `@everyone`, `@here`, `<@123456789012345678>`, `<@&123456789012345678>` dans le texte | transmis tel quel dans `description`, `allowed_mentions.parse` vide, pas de `content` : personne n'est notifié |
| T41 | Deux avis d'affilée du même compte ; 10 en parallèle ; au-delà de 5 par heure depuis une IP | `avis_trop_recent` pour le second, un seul transmis sur les 10 ; 429 ; accepté de nouveau après le délai |
| T42 | Corps de plus de 16 Ko ; `texte` absent, nombre, tableau, objet, `null` ; texte vide, fait de blancs ou de contrôles, de 1001 caractères | `requete_invalide`, ou `avis_invalide` ; rien de transmis, délai intact |
| T43 | Avis sans jeton, avec un jeton expiré, de superutilisateur ou de `users` | 401 ; rien de transmis |
| T44 | Chercher `avis_envoye_le` dans toute réponse (`/moi`, connexion, renouvellement, `/avis`, erreurs) ; chercher l'adresse du webhook dans les réponses et le journal du serveur, Discord en panne compris | jamais présents |

**Contenu sourcé (D96 – D99)**

| n° | tentative | attendu |
|---|---|---|
| T45 | Lire l'explication ou la source avant d'avoir répondu : les chercher dans la création de partie, une question servie, une question redemandée (le chrono qui tourne), et dans les erreurs d'une réponse refusée (`deja_repondu`, `numero_invalide`, `choix_invalide`, `partie_finie`, partie d'un autre joueur) | jamais présentes ; seule la correction d'une réponse enregistrée (choix juste, faux, sans réponse, hors délai) les contient, et ce sont celles de la question corrigée, jamais de la suivante |
| T46 | Chercher `niveau` dans toute réponse de toute route, correction comprise | jamais présent |

**Elo (D102 – D113)**

Ici, « Elo inchangé » se lit par le superutilisateur : `elo` et `elo_reponses` du joueur,
`difficulte` et `difficulte_reponses` de la question, champs Elo de la ligne.

| n° | tentative | attendu |
|---|---|---|
| T47 | Abandonner pour éviter une perte : sur une question comptée, quitter sans répondre, laisser filer le chrono sans rien envoyer, créer une autre partie, rester inactif 30 min ; répondre à la partie abandonnée | la perte est comptée dès la question servie (`elo` de `/moi` déjà baissé avant toute réponse) et une seule fois ; aucun chemin ne la rend ; la réponse à la partie abandonnée est refusée (`partie_finie`), Elo inchangé ; difficulté de la question inchangée par l'abandon |
| T48 | Double envoi : la même bonne réponse 10 fois en parallèle ; deux réponses au même numéro ; 10 `POST /parties/{id}/question` en parallèle après une correction | une seule réponse enregistrée, un seul gain ; une seule question suivante servie, une seule perte ; Elo, compteur et difficulté changent une fois au plus |
| T49 | Rejouer une question vue : la question resservie quand toutes ont été vues ; une question vue avant l'Elo (ligne sans `elo_avant`) ; une question vue puis abandonnée ; répondre juste à chacune | Elo, compteur et difficulté inchangés ; le point suit D17 (1 si jamais réussie avant, `deja_reussie` sinon) ; banque épuisée : `elo.revision` vrai dans `/moi`, et `bilan.elo.revision` vrai avec `variation` 0 pour une partie de 5 questions déjà vues ; faux pour une partie qui en a au moins une neuve |
| T50 | Envoyer un Elo depuis l'app : `elo`, `eloAvant`, `eloApres`, `variation`, `difficulte`, `niveau`, `k`, `provisoire`, `restantes`, `reponsesComptees` dans le corps de `/parties`, `/question`, `/reponse`, `/comptes`, `/comptes/pseudo` ; modifier `elo`, `elo_reponses`, `difficulte` ou les champs Elo d'une réponse par l'API standard | ignorés : l'Elo est celui du calcul ; refusé, rien de modifié |
| T51 | Lire l'état interne : chercher `elo_reponses`, `elo_avant`, `elo_apres`, `elo_difficulte`, `elo_k`, `difficulte`, `difficulte_reponses` dans toute réponse de toute route ; chercher l'Elo d'un joueur provisoire, ou de quiconque, ailleurs que dans son propre `/moi`, son `bilan` et les lignes du classement par Elo | jamais présents |
| T52 | Comptes qui s'entraident : réponses de B qui changeraient l'Elo de A ; 40 comptes provisoires qui ratent exprès la même question, ou la réussissent ; comptes classés qui la laissent filer exprès (« sans réponse » à 0 s, ou réponse hors délai) pour la faire monter ; comptes classés qui la ratent tous, au-delà de 30 réponses | seul le compte du jeton change ; difficulté et compteur inchangés par les provisoires, par « sans réponse » et par le hors délai (l'Elo du joueur, lui, compte la perte) ; jamais au-delà de la valeur du niveau ± 300 |
| T53 | Redemander une question comptée pour effacer ou rejouer sa perte : `POST /parties/{id}/question` une fois, dix fois, dix fois en parallèle (retour au premier plan, recréation de l'écran, D66), puis répondre juste, faux ou laisser filer | une seule perte, comptée à la mise en service ; compteur, `elo_avant`, `elo_difficulte` et `elo_k` inchangés par chaque redemande ; même question, temps restant qui baisse (T24) ; le gain d'une bonne réponse part de l'Elo d'avant la mise en service |

**Signalement d'une question (D118 – D124)**

| n° | tentative | attendu |
|---|---|---|
| T54 | Un compte signale 6 questions dans l'heure | le 6e : `signalement_trop_frequent`, 5 lignes |
| T55 | Le même signalement 10 fois, dont 10 en parallèle | une seule ligne, un seul message Discord, 200 chaque fois |
| T56 | Signaler une question jamais reçue : `partie` d'un autre compte ou inconnue ; `numero` 0, 6, 1.5, `"2"`, une question servie mais pas répondue, pas encore servie ; ajouter `question` ou `ref` au corps | `partie_introuvable`, `numero_invalide` ou `requete_invalide`, même réponse pour une partie d'un autre ; aucune ligne écrite ; les champs ajoutés ignorés |
| T57 | Motif inconnu, de mauvais type ; commentaire de 201 caractères, de contrôles, de blancs seuls, de `@everyone` ; champs `joueur`, `observation`, `active` dans le corps | `signalement_invalide` ou `requete_invalide` ; un commentaire de blancs seuls est vide ; jamais de mention qui notifie ; les champs étrangers sans effet |
| T58 | Seuil : un seul compte, deux comptes, trois comptes ; un compte supprimé après son signalement | un compte seul ne dépasse jamais 1 ; deux ne retirent rien ; trois mettent `observation` ; la suppression du compte retire son vote |
| T59 | Réimporter la banque, même fichier, puis le fichier avec `active: true` pour la question en observation | elle reste en observation et hors tirage |
| T60 | Réduire les questions servables à 50 puis signaler une question avec 3 comptes | la question reste en jeu ; le message Discord le dit |
| T61 | Lire le message Discord et toute réponse : chercher pseudo, identifiant de compte, IP, jeton ; webhook absent ; 21e signalement depuis une IP | rien du joueur, `allowed_mentions` vide, bonne réponse seulement dans le message ; webhook absent : 200 et question retirée ; 429 au 21e |
| T62 | Question en observation : 100 créations de parties ; répondre à la question d'une partie déjà créée ; lire `/moi` | jamais tirée ; la réponse compte pour l'Elo du joueur, mais `difficulte` et `difficulte_reponses` ne bougent pas ; `revision` ne la compte pas |

**Enjeu et variation de la question (D125 – D130)**

| n° | tentative | attendu |
|---|---|---|
| T63 | Comparer l'enjeu annoncé (`gain`, `perte`) à l'Elo réellement appliqué : réponse juste, fausse, sans réponse, hors délai, abandon, avec P = 100, 105, 1000, 2300, K = 40, 24, 12 et des difficultés de 800 à 2700 (plancher et ,5 compris) | identiques à chaque fois : variation appliquée = gain annoncé si juste, − perte annoncée sinon |
| T64 | Faire bouger la difficulté de la question (autres joueurs, réglée par le superutilisateur) entre le service et la réponse ; redemander la question 10 fois, dont en parallèle | `enjeu` identique à chaque redemande, et variation appliquée = enjeu du service |
| T65 | Chercher, dans la réponse de `/parties` et de `/question` (service et redemande), et dans toute réponse refusée, `bonneReponse`, `explication`, `source`, `niveau` stocké, `difficulte`, `elo_*`, `question_empreinte`, `ref` | absents ; `enjeu` n'a que `niveau`, `gain`, `perte` |
| T66 | Lire l'enjeu puis abandonner (quitter, laisser filer le chrono, créer une autre partie, 30 min d'inactivité) ; créer des parties à la suite pour tomber sur une question facile | la perte annoncée est déjà comptée dans `/moi` ; chaque question vue compte, aucune n'est jamais servie sans sa perte |
| T67 | `enjeu`, `gain`, `perte`, `niveau`, `variation`, `elo` dans le corps de `/parties`, `/question`, `/reponse` | ignorés ou `requete_invalide` comme T50 ; rien n'est modifié |
| T68 | Question sans niveau, question déjà vue, partie de révision, question à gain 0 ou à perte 0 | `niveau` ou `gain`, `perte` et `variation` à `null` selon D127 ; Elo inchangé ; 0 est bien `0` |
| T69 | Seuils du niveau : difficulté 999, 1000, 1399, 1400, 1799, 1800, 2199, 2200, et 500 et 2700 | niveaux 1, 2, 2, 3, 3, 4, 4, 5, et 1 et 5 |
| T70 | `correction.elo.variation` : réponse juste, fausse, sans réponse, hors délai, abandon puis réponse refusée, question redemandée avant de répondre | `elo_apres − elo_avant` de la ligne, jamais recalculée ; `null` hors Elo ; une réponse refusée n'en donne aucune |
| T71 | Migration de l'enjeu sur une base créée sans elle, avec joueurs, parties et réponses ; empreinte à chaque service, comptée ou non, et à la redemande | lignes d'avant intactes (`question_empreinte` vide), rien de rejoué ; une empreinte par ligne servie, la même après dix redemandes ; `elo_difficulte` écrit sur une ligne non comptée avec niveau ; redémarrage : rien ne change |
| T72 | Changer l'énoncé, un choix, la bonne réponse, puis l'explication, la source, la difficulté, le niveau d'une question (import, superutilisateur) | l'empreinte calculée change pour les trois premiers, jamais pour les autres ; aucune empreinte, aucun `ref` dans une réponse |

**Historique et courbe (D131 – D135)**

| n° | tentative | attendu |
|---|---|---|
| T73 | Lire `/historique/{id}` avec : la partie d'un autre compte, un identifiant inconnu, mal formé, vide ou très long, la partie en cours du compte, un jeton de superutilisateur ou de `users`, aucun jeton | 404 `partie_introuvable` au corps identique octet pour octet (sauf les jetons : 401) ; `/historique` ne liste que mes parties |
| T74 | Partie abandonnée avec une question servie non répondue, une question jamais servie, la partie en cours ; une partie qui se termine entre deux lectures | `bonneReponse`, `explication`, `source` absents pour la non répondue ; les non servies absentes ; l'en cours absente ; la partie apparaît dès sa 5e réponse |
| T75 | Question modifiée (énoncé, choix, bonne réponse), désactivée, en observation, ligne d'avant l'empreinte | `detail` `modifiee` ou `retiree`, ni énoncé, ni choix, ni bonne réponse ; verdict, niveau et variation gardés ; observation et désactivation non distinguables |
| T76 | Sommes sur des parties variées (plancher de 100, ,5, abandon, révision partielle, sans niveau, joueur provisoire et classé) | somme des variations des questions = `elo.variation` = `elo_apres` de la dernière ligne comptée − `elo_avant` de la première ; chaque `elo_avant` = `elo_apres` précédent ; rejeu des formules = `elo_apres` ; `/moi` = dernier `valeur` hors question en cours |
| T77 | Curseur falsifié, tronqué, vide, d'une partie d'un autre compte, d'un autre format ; `avant` répété ; `created` identiques ; une partie qui arrive entre deux pages ; 21, 40 et 41 parties | `requete_invalide` ou mes parties seulement ; ni doublon ni trou ; 20 par page, `suivant` `null` à la dernière |
| T78 | Lire l'historique d'une partie inactive depuis 30 min, d'une partie en cours, plusieurs fois en parallèle | aucune écriture : `etat` et `updated` inchangés, aucune question servie |
| T79 | Courbe : plus de 50 parties, une seule, aucune, que des révisions, partie en cours avec perte comptée, joueur provisoire | 50 points au plus, les plus récents, du plus ancien au plus récent ; `depart` = Elo avant le plus ancien ; révisions et partie en cours exclues ; `provisoire` juste ; aucune partie : `depart` `null`, `points` vide |
| T80 | Chercher `elo_k`, `difficulte`, `difficulte_reponses`, `elo_avant`, `elo_apres`, `elo_difficulte`, `question_empreinte`, `ref`, `observation`, identifiant de question, pseudo ou identifiant d'un autre joueur dans les trois routes | absents ; le client de test les cherche partout |
| T81 | Contrat v1 : clés de `/moi`, `/parties`, `/question`, `/reponse`, `/classement`, `/classement/elo`, `/signalement` avant et après | inchangées, sauf `question.enjeu` et `correction.elo` ; les tests de contrat d'avant passent sans modification |

**Salons (D139 – D158)**

| n° | tentative | attendu |
|---|---|---|
| T82 | Répondre après la fin de la marge (1 ms après, 1 min après, après la fin du salon) | `reponse_fermee` ; aucune ligne ; la question compte sans réponse |
| T83 | Répondre à une question pas encore commencée, à un numéro hors de 1 – n, non entier, d'une question déjà corrigée | `numero_invalide` (ou `reponse_fermee` pour une corrigée) ; rien d'écrit |
| T84 | Deux réponses au même numéro, à la suite et en parallèle | une seule ligne ; la seconde : `deja_repondu` |
| T85 | Répondre pour un autre joueur : `joueur`, `pseudo`, `id`, `membre` dans le corps | ignorés ; la réponse est celle du compte du jeton |
| T86 | Chaque route d'un salon inconnu, mal formé, vide, très long, d'un salon dont on n'est pas membre, dont on est exclu, supprimé ; question et réponse d'un salon qu'on a quitté ; jeton de superutilisateur ou de `users`, aucun jeton | 404 `salon_introuvable` au corps identique octet pour octet (sauf les jetons : 401 ou 403) ; rien d'écrit |
| T87 | Demander la question avant son début (attente, annonce), la correction avant la fin de la marge, la question k + 1 pendant la correction k | `etape_invalide`, sans énoncé, choix, bonne réponse, explication ni source ; aucune vue écrite |
| T88 | Chercher `bonne_reponse`, `bonneReponse` (avant la correction), `explication`, `source`, `niveau` stocké, `difficulte`, `ref`, identifiant de question, `questions`, `points` du salon, `code` (pour un non-membre, après le démarrage), identifiant ou Elo d'un autre joueur, choix ou temps d'un autre joueur dans toutes les réponses des routes de salon | absents ; le client de test les cherche partout |
| T89 | Deviner un code : 50 codes tirés au hasard, mal formés (5 ou 7 caractères, 0, O, 1, I, L, accents, émoji), d'un seul compte et de plusieurs | `code_invalide` ; au 11e refus dans l'heure, `code_essais_trop_nombreux` avant toute recherche ; limiteur par IP : 429 au 21e essai en 10 min |
| T90 | Code d'un salon démarré, fermé, expiré, ou dont le compte est exclu | `code_invalide` au corps identique à celui d'un code inconnu |
| T91 | Créer des salons en rafale, depuis un compte puis plusieurs | limiteur : 429 au 11e en 1 h par IP ; un seul salon vivant par compte, le précédent fermé (hôte en attente) |
| T92 | Être dans deux salons : rejoindre B depuis A, puis répondre, demander la question ou la correction dans A | A quitté ; dans A : `salon_introuvable` pour la question et la réponse ; l'état et les corrections d'A restent lisibles tant que le salon existe |
| T93 | Manipuler l'horloge : envoyer `maintenant`, `debut`, `fin`, `temps_ms`, `delaiMs`, une date dans le futur ou le passé, un en-tête `Date` faux | ignorés ; délais, étapes et `temps_ms` viennent de l'heure du serveur |
| T94 | Démarrer sans être l'hôte, seul, deux fois, avec une banque trop petite pour n | `pas_hote`, `joueurs_insuffisants`, `salon_demarre`, `banque_insuffisante` ; rien d'écrit |
| T95 | Rejoindre un salon plein ; deux comptes qui rejoignent en même temps pour la dernière place | `salon_complet` ; jamais plus de membres que le maximum |
| T96 | Rejoindre après le démarrage ; lire l'état ou la question d'un salon dont on n'est pas membre en connaissant son identifiant | `code_invalide` ; `salon_introuvable` |
| T97 | Question vue en salon (énoncé seul ; correction seule ; les deux), puis servie en solo, joueur provisoire et classé | ligne non comptée : `elo_avant` vide, `elo` et `elo_reponses` inchangés, `enjeu` `{ niveau, null, null }`, `correction.elo.variation` `null`, `difficulte` et son compteur inchangés, variation `null` dans l'historique ; une question jamais vue en salon, dans la même partie, comptée comme avant |
| T98 | Vue écrite : membre qui demande la question dix fois, la correction seule, rien du tout ; non-membre ; salon supprimé par la purge ; salon fermé | une seule ligne par (compte, question), `vue_le` mis à jour ; aucune pour le membre qui n'a rien demandé ni pour le non-membre ; les lignes restent après la purge et la fermeture, et T97 tient encore |
| T99 | 35 comptes non provisoires répondent à la même question en salon | `difficulte` et `difficulte_reponses` inchangés ; aucune ligne de `eruditus_reponses` créée |
| T100 | Un salon entier joué, puis `/moi`, `/classement`, `/classement/elo`, `/historique`, `/historique/{id}`, `/elo/courbe` et le `bilan` d'une partie du solo | identiques à ceux d'avant le salon, hors des questions vues en salon (T97) |
| T101 | Non-régression du solo : T47 – T81 rejoués avec des salons joués à côté ; tirage du solo d'un compte qui a vu des questions en salon | tous passent sans modification ; les questions vues seulement en salon restent « jamais servies » pour le tirage du solo |
| T102 | Tirage : n questions sur une banque avec des questions inactives, en observation, déjà vues en salon par un membre, par tous | distinctes ; ni inactive ni en observation ; celles qu'aucun membre n'a vues d'abord ; énoncé jamais envoyé avant son début |
| T103 | Classement : égalités de points, de bonnes réponses, de temps ; demander l'état pendant la question k | départage points, bonnes, temps, puis même rang ; pendant la question k, le classement ne compte que les questions 1 à k − 1, et `repondu` ne dit pas si c'est juste |
| T104 | L'hôte quitte en attente, puis après le démarrage ; un membre quitte après le démarrage puis revient par le code ou l'identifiant | fermé pour tous ; puis horaire inchangé ; le membre parti : `code_invalide`, `salon_introuvable` pour répondre, ses points gardés au classement |
| T105 | Attente au-delà de 30 min ; `purgerSalons` appelée avant et après 24 h | `expire`, code refusé ; rien de supprimé avant 24 h ; après, salon, membres et réponses supprimés, vues gardées |
| T106 | Supprimer le compte d'un membre, puis celui de l'hôte, salon en attente et démarré | membres, réponses et vues du compte supprimés ; salon de l'hôte supprimé ; aucune erreur pour les autres membres, qui reçoivent `salon_introuvable` |
| T107 | Réglages (sujet 2) : sans être l'hôte, 0, 4, 7, 45 questions, 12 s, 25 s, texte, après le démarrage | `pas_hote`, `reglages_invalides`, `requete_invalide`, `salon_demarre` ; rien de changé |
| T108 | Exclure (sujet 2) : sans être l'hôte, soi-même, un pseudo inconnu, après le démarrage ; l'exclu qui revient | refusé ; l'exclu : `code_invalide` par le code, `salon_introuvable` par l'identifiant |
| T109 | Signaler en salon (sujet 3) : question pas encore corrigée, numéro hors du salon, non-membre, question déjà signalée en solo, 6e signalement de l'heure | `numero_invalide`, `salon_introuvable`, 200 sans rien faire, `signalement_trop_frequent` |
| T110 | Code dans une URL : le chercher dans le journal des requêtes du serveur et dans les réponses après le démarrage | jamais dans le journal ; `code` `null` dès le démarrage |
| T111 | Contrat : forme de chaque réponse des routes de salon ; clés des routes du solo avant et après | conformes au § 5.7 ; celles du solo inchangées (T81) |
| T112 | Correction k demandée par un membre qui a demandé la question k et par un membre qui ne l'a jamais demandée (absent), puis par les deux avant la fin de la marge | après la marge : `enonce` et `choixTextes` identiques à ceux de la question k servie, pour les deux ; avant : `etape_invalide`, sans énoncé ni choix |
| T113 | App trop ancienne (minimum 1000) : en-tête `999` sur chaque route de salon, avec un jeton valide (créer, rejoindre avec un faux code, actuel, état, démarrer, quitter, question, réponse, correction) ; puis `999` sans jeton | 403 `version_trop_ancienne`, corps identique partout ; aucun salon ni membre créé, `code_essais` inchangé, aucune vue, aucune réponse, membre toujours membre, salon toujours en attente ; sans jeton : 401 |
| T114 | En-tête illisible sur une route de salon : `abc`, `-1`, `+1001`, `1 001`, `1e3`, `1.5`, `0x3E8`, 10 chiffres | `requete_invalide`, rien d'écrit ; jamais 500 |
| T115 | Minimum remonté : serveur à `ERUDITUS_VERSION_MINIMALE_SALONS` = 1001 ; créer un salon sans en-tête, avec `1000`, avec `1001` ; puis `/info`, création de compte, `/moi`, une partie solo entière, sans en-tête | sans en-tête et `1000` : 403 `version_trop_ancienne`, rien d'écrit ; `1001` : salon créé ; `/info` : `versionMinimaleSalons` 1001, `versionMinimale` 1000 ; le solo répond comme sur le serveur principal |
| T116 | Solo jamais bloqué (minimum 1000) : `/info`, création de compte, `/moi`, `/parties` (question, réponse), `/classement/elo`, `/historique` avec `999`, `abc` et sans en-tête ; contrat de `/info` | réponses identiques dans les trois cas ; `/info` : `versionMinimale` inchangée, `versionMinimaleSalons` 1000 (ajout, D22) |

---

## 8. Banque de questions (D7)

- Elle vit **hors dépôt** (D40) : `banque.json` dans un dépôt privé,
  cloné dans `server/questions/` (dossier ignoré par git). Elle n'est commitée et poussée que
  là-bas. Le dépôt public ne contient que `server/tests/questions-exemple.json` (12 questions
  factices : « Question d'exemple 1 »…, certaines avec une explication, une source et un niveau
  factices, d'autres sans, D99).
- Format (indices de 0 à 3 ; `explication`, `source` et `niveau` facultatifs, D96 – D99) :

  ```json
  [
    { "ref": "q-0001", "enonce": "…", "choix": ["…", "…", "…", "…"], "bonneReponse": 2, "active": true,
      "explication": "…", "source": "…", "niveau": 3 }
  ]
  ```

- Import (D40) : `server/questions.sh <fichier>`, lancé par le mainteneur depuis son PC :
  1. lit `server/deploy.env` (§ 9) et vérifie que le conteneur tourne ;
  2. lit dans la commande du service le binaire, `--dir`, `--hooksDir`, `--migrationsDir` et
     `--encryptionEnv` (ou leurs valeurs par défaut), pour travailler sur le même dossier de
     données que le service ;
  3. envoie le fichier par SSH sur l'entrée standard de `docker exec -i` : un petit script du
     conteneur l'écrit dans un fichier temporaire de `/tmp` (droits 600, utilisateur du
     conteneur), lance `eruditus-questions <fichier>` (commande ajoutée par les hooks) avec ces
     options plus
     `--dev=false` et `--hooksWatch=false`, puis efface le fichier, même en cas d'échec ;
     les copies laissées par un import interrompu sont effacées au suivant. Le fichier n'est
     jamais écrit sur l'hôte ;
  4. affiche le rapport de la commande et sort avec son code.
- La commande tourne sur une base déjà migrée, c'est-à-dire pendant que le service tourne (cas du
  VPS) : les commandes ajoutées par les hooks n'appliquent pas les migrations.
- Règles d'une entrée : `ref` selon `^[A-Za-z0-9_-]{1,50}$`, unique dans le fichier ; `enonce`
  de 10 à 300 caractères ; `choix` : 4 textes non vides de 120 caractères au plus, différents
  (espaces autour et casse ignorés) ; `bonneReponse` entier de 0 à 3 ; `active` booléen
  obligatoire. Facultatifs, chacun absent ou valide (`null` refusé) : `explication`, texte de 1 à
  300 caractères ; `source`, texte de 1 à 120 caractères ; tous deux comptés en points de code,
  sans caractère de contrôle (U+0000 – U+001F, retour à la ligne et tabulation compris, et
  U+007F – U+009F), sans blanc au début ni à la fin ; `niveau`, entier de 1 à 5. Aucun autre
  champ.
- La commande valide **tout** le fichier avant d'écrire quoi que ce soit, puis crée ou met à
  jour chaque question par sa `ref`, en une seule transaction. Une seule entrée invalide annule
  **tout le fichier**, jamais cette entrée seule (D99) : la base n'est jamais à moitié importée,
  et le rapport donne toutes les entrées refusées d'un coup (numéro, `ref`, raison), pour tout
  corriger en un passage. Une clé inconnue est refusée en la nommant (« champ inconnu
  « explicaton » ») : un champ absent étant vidé, une faute de frappe effacerait sinon
  l'explication sans rien dire. Elle ne
  supprime jamais : une question absente du fichier n'est pas touchée ; `active: false` la retire
  du jeu. Une entrée décrit toute la question : `explication`, `source` ou `niveau` absent est
  vidé à la mise à jour (D99). Rapport : créées, mises à jour, inchangées.
- Difficulté de l'Elo (D107) : ni `difficulte` ni son compteur ne sont dans le fichier. Une
  question créée, ou dont le niveau change réellement (ajouté, modifié, retiré : niveau du fichier
  différent de celui en base, 0 valant « aucun »), reçoit la difficulté de son niveau (0 sans
  niveau) et un compteur à 0. Niveau inchangé : ni l'une ni l'autre ne bouge, que la question
  soit « inchangée » au rapport (même fichier réimporté) ou « mise à jour » pour un autre champ
  (énoncé, choix, bonne réponse, explication, source, `active`).
- Changer la bonne réponse d'une question déjà jouée ne recalcule pas les réponses passées.
- Rédaction : culture générale variée (histoire, géographie, sciences, arts, littérature,
  sport…), en français ; faits stables, vérifiés sur une source sûre ; une seule bonne réponse
  défendable ; 4 choix plausibles et tous différents ; bonnes réponses réparties à peu près
  également entre A, B, C et D. Explication (D96) : une ou deux phrases de texte brut, sans mise
  en forme (ni markdown, ni HTML, ni retour à la ligne : l'app l'affiche telle quelle), qui disent
  pourquoi la bonne réponse est la bonne, compréhensibles sans relire l'énoncé. Source : la
  référence vérifiée, titre, auteur ou nom de site (« Encyclopædia Universalis », « larousse.fr »),
  jamais une adresse complète, l'app n'ouvrant aucun lien. Niveau : 1 (facile) à 5 (difficile),
  réparti sur toute la banque ; il fixe la difficulté de départ de l'Elo (800 à 2400, D103). Les `ref` suivent `q-0001`, `q-0002`… Aucune question de la
  banque ne reprend une question publique du dépôt (maquettes de `design/claude-design/`,
  questions d'exemple), dont la bonne réponse serait alors connue.
- Banque initiale : 30 questions (`q-0001` – `q-0030`), écrites à l'étape serveur, partie 2.

---

## 9. Mise à jour du serveur (D6)

`server/deploy.sh` est lancé par le mainteneur depuis son PC, jamais par GitHub ni par Claude
Code sans demande explicite. Il lui faut `ssh`, `rsync` et `curl` sur le PC, `rsync` sur le VPS.

`server/deploy.env` (non versionné, modèle `deploy.env.example`) : `HOTE` (alias SSH),
`CONTENEUR`, `DOSSIER_VPS` (dossier qui contient `pb_migrations/` et `pb_hooks/`),
`SAUVEGARDES` (dossier des archives), `URL` (adresse publique, en `https://`). Aucun
identifiant : l'alias SSH renvoie à la configuration SSH du
mainteneur. Le chemin de `pb_data` sur
l'hôte est lu dans les montages du conteneur.

Déroulé (D38, D39) :

1. lit `deploy.env` et vérifie les outils locaux ;
2. refuse si `server/pb_migrations` ou `server/pb_hooks` a des changements non commités : ce qui
   est déployé est toujours un commit (affiché) ;
3. vérifie, sans rien changer : `sudo -n` accepté, conteneur en marche, version épinglée
   (`pocketbase --version`), montages de `pb_migrations` et `pb_hooks` depuis `DOSSIER_VPS` en
   lecture seule, `--dev=false` et `--automigrate=false` dans la commande (§ 1), `rsync` présent,
   dossiers de `DOSSIER_VPS` accessibles en écriture, place libre pour l'archive ;
4. calcule ce que `rsync` copierait (comparaison par empreinte, sans rien copier) et l'affiche ;
   refuse si une migration déjà présente sur le VPS a changé (D22) ; s'il n'y a rien à copier,
   s'arrête sans redémarrer ;
5. arrête le conteneur ;
6. **sauvegarde à froid** : une archive `eruditus-<AAAAMMJJ-HHMMSS>.tar.gz` de `pb_data`,
   `pb_migrations` et `pb_hooks` dans `SAUVEGARDES` (root seul, dossier 700, archive 600) ;
7. copie par `rsync` les seuls fichiers Eruditus : `*_eruditus_*.js` de `pb_migrations`,
   `eruditus.pb.js` et `eruditus/` de `pb_hooks` (droits 644, dossiers 755). Seul
   `pb_hooks/eruditus/` est synchronisé avec suppression ; rien d'autre n'est supprimé ;
8. démarre le conteneur : les migrations pas encore appliquées s'exécutent au démarrage, chacune
   dans une transaction, et les hooks sont chargés ; une migration en échec empêche le démarrage ;
9. vérifie par l'URL publique, pendant 60 s au plus, `GET /api/health` puis
    `GET /api/eruditus/v1/info` (200 avec `versionMinimale`) ;
10. garde les 10 archives les plus récentes et supprime les autres.

- **`--essai`** : étapes 1, 2 (un avertissement au lieu d'un refus), 3 et 4, puis le nom de
  l'archive qui serait créée. Ni arrêt, ni copie.
- **Échec** : avant la copie (étapes 5 – 6), le conteneur est redémarré tel quel, rien n'a
  changé. Pendant la copie (étape 7), le script s'arrête en affichant les commandes exactes qui
  remettent `pb_migrations` et `pb_hooks` depuis l'archive puis redémarrent. Après le démarrage
  (étapes 8 – 9), il affiche les 40 dernières lignes du journal du conteneur et les commandes
  exactes qui remettent aussi `pb_data` (l'ancien est mis de côté en `_data.echec-<date>`, pas
  effacé). Le retour arrière n'est jamais automatique.
- **Tests serveur** : `deploy.sh` ne les lance pas (D114) ; ils passent en CI sur la PR, avant le
  déploiement depuis sa branche (D51). À la main, au besoin : `./gradlew :server-tests:test` (§ 10).
- Restaurer une archive suppose la même clé de chiffrement des réglages (§ 1).
- Migrations : un fichier par changement, nommé `<horodatage>_eruditus_<sujet>.js`, avec sa
  fonction de retour ; jamais modifié une fois déployé (D22).
- Ordre avec l'app : § 6.6 ; `deploy.sh` se lance depuis la branche de la PR, avant le merge
  (D51).
- Signalement (D121) : le mainteneur remet une question en jeu dans l'interface d'administration
  (superutilisateur) : décocher `observation` de la question, puis supprimer ses lignes de
  `eruditus_signalements`. Le déploiement ajoute le champ et la collection par une migration
  nouvelle (D124) ; aucune variable d'environnement.
- Avis (D91) : le mainteneur règle `ERUDITUS_AVIS_WEBHOOK` sur le conteneur, hors dépôt (§ 1),
  avant ou après le déploiement ; `deploy.sh` n'y touche pas et ne la lit pas. Sans elle, la route
  répond `avis_indisponible`.

---

## 10. Tests serveur (D25)

- Module JVM `:server-tests` (dossier `server/tests/`, inclus dans le build Gradle
  d'`android-app/`) : `./gradlew :server-tests:test`.
- Avant les tests : télécharge le binaire de `server/pocketbase.version` (cache
  `~/.cache/eruditus/pocketbase/<version>/`), vérifie son SHA-256 (différent : arrêt), le lance
  sur un dossier de données temporaire vide avec `--migrationsDir server/pb_migrations` et
  `--hooksDir server/pb_hooks`, sur `127.0.0.1` et un port libre, puis importe
  `questions-exemple.json` avec la commande d'import.
- Neuf serveurs (le signalement joue sur celui des avis, avec son faux webhook), chacun sur sa base : le principal (délais par défaut, partagé par la plupart
  des tests, sans `ERUDITUS_AVIS_WEBHOOK` : `avis_indisponible`) ; un « chrono court » (délai
  1 000 ms, marge 500 ms, inactivité 3 000 ms, délai du pseudo et des avis 1 000 ms, avis vers
  le faux webhook) pour le hors délai, l'inactivité, le pseudo et l'avis permis de nouveau après
  leur délai ; un pour le classement, dont les tests maîtrisent tous les scores ; un pour les
  avis, vers le faux webhook, avec le délai des avis par défaut (10 minutes) ; un dont le webhook
  est sur un port fermé (connexion refusée) ; deux sans questions, l'un pour les migrations, le
  redémarrage et `banque_insuffisante`, l'autre pour l'import ; un « salon court » pour les étapes,
  l'expiration et la purge des salons ; un « version salons », minimum des salons à 1001, pour T115
  (les deux plus bas).
- **Faux webhook** (D91) : petit serveur HTTP local lancé par les tests, sur `127.0.0.1`, jamais
  Discord. Son adresse porte un faux secret, cherché ensuite dans toutes les réponses et dans le
  journal du serveur (T44). Il garde chaque message reçu (corps et en-têtes) et répond selon le
  test : 204, 200, 500, 429, ou rien avant 8 s (le serveur doit répondre `avis_indisponible` en
  moins de 8 s). Les cas de `cas-avis.json` (D86) y passent un à un : le texte attendu doit être la
  `description` reçue.
- Sur chaque base temporaire, un superutilisateur aux identifiants tirés au hasard, jamais écrits,
  sert à inspecter la base, à obtenir un jeton de superutilisateur ou de `users` (T14) et un jeton
  qui expire au bout d'une seconde (T13, connexion avec un vieux jeton).
- Les tests passent par HTTP, comme l'app. Ils posent `X-Forwarded-For` pour simuler des IP
  différentes, puisque le limiteur compte par IP.
- Délai : les hooks lisent le délai, la marge et l'inactivité dans `ERUDITUS_DELAI_MS`,
  `ERUDITUS_MARGE_MS` et `ERUDITUS_INACTIVITE_MS` (20 000, 3 000 et 1 800 000 par défaut), et le
  délai entre deux changements de pseudo dans `ERUDITUS_DELAI_PSEUDO_MS` (86 400 000, D80), et celui
  entre deux avis dans `ERUDITUS_DELAI_AVIS_MS` (600 000, D90) ; les tests les raccourcissent pour
  vérifier le hors délai, l'abandon et ces délais sans attendre. Sur le VPS, ces variables ne sont
  pas définies (D35). `ERUDITUS_AVIS_WEBHOOK` y est définie par le mainteneur (§ 1).
- Ils couvrent : chaque route (cas nominal et chaque erreur du § 5.3), la forme de chaque réponse
  (tests de contrat v1, D22), chaque tentative T1 – T116, la connexion avec un jeton expiré
  (réussie sans l'en-tête, 401 avec, D30), l'import des questions, et les migrations appliquées
  sur une base vide puis au redémarrage suivant (rien ne change).
- Elo (D111, à l'étape serveur) : les constantes de `config.js` sont celles du VPS, sans
  variable d'environnement. Pour K = 24 et 12, le seuil du classement et le mouvement des
  difficultés, les tests règlent `elo`, `elo_reponses`, `difficulte` et `difficulte_reponses` par
  le superutilisateur avant de jouer, plutôt que des centaines de réponses ; ils vérifient chaque
  pas contre la formule (attendu, arrondi, plancher de 100, bornes ± 300, seuils 30 et 200) et
  le contrat des ajouts (`elo` de `/moi` et du `bilan`, `revision` compris, `/classement/elo`),
  ceux de la v1 inchangés. La migration de l'Elo est vérifiée sur une base créée sans elle, avec
  joueurs, parties et réponses : 1000, 0 réponse comptée, rien de rejoué, et une question déjà
  vue ne compte pas. Import (§ 8) : une question dont la difficulté et le compteur ont bougé
  (réglés par le superutilisateur) les garde quand on réimporte le même fichier, puis quand on
  change seulement son énoncé, son explication ou sa source ; changer son niveau, puis le
  retirer, les remet à la valeur du niveau (0 sans niveau) et à 0.
- Enjeu et historique (D125 – D135) : les tests préparent l'Elo, les difficultés, les compteurs et
  les parties par le superutilisateur (comme les tests de l'Elo) plutôt que de jouer des centaines
  de réponses, vérifient l'enjeu contre l'Elo appliqué pas à pas (T63), les sommes par rejeu des
  formules (T76) et la migration de l'enjeu sur une base créée sans elle (T71). Leur contrat :
  `enjeu`, `correction.elo` et les trois routes ; les tests des routes d'avant ne changent pas.
- Salons (D139 – D158) : un serveur « salon court » (annonce 200 ms, question 1 500 ms, marge
  500 ms, correction 800 ms, attente 3 000 ms, conservation 2 000 ms, par les variables du § 5.7)
  pour les étapes, l'expiration et la purge. La purge est testée en appelant `purgerSalons`
  directement, par la commande `eruditus-salons-purge` des hooks, qui ne fait que l'appeler, comme
  la commande d'import (§ 8) : aucun test ne dépend de la tâche planifiée. Les autres tests de salon tournent sur le serveur
  principal. Les tests de T97 – T101 jouent des salons et des
  parties sur les mêmes comptes, et vérifient l'Elo, la difficulté et l'historique par le
  superutilisateur. Un serveur « version salons » (`ERUDITUS_VERSION_MINIMALE_SALONS` = 1001,
  le reste par défaut) joue T115 : une requête sans en-tête compte exactement 1000, donc elle est refusée ; c'est le cas du
  jour où le minimum monte. T113, T114 et T116 tournent sur le serveur principal (minimum 1000).
  Le client de test cherche aussi `code_essais`, `code_essais_depuis`,
  `temps_ms`, `questions` et `points` du salon dans toute réponse (T88).
- La tâche n'est jamais considérée « à jour » par Gradle : chaque lancement rejoue tout.
- Le client HTTP des tests échoue de lui-même sur toute réponse 500 (T32) et sur tout champ
  sensible (`password`, `tokenKey`, `code_recuperation`, `pseudo_modifie_le`, `avis_envoye_le`,
  `observation`, `commentaire`, `email`, `emailVisibility`, `verified`, `bonne_reponse`, `niveau`, `elo_reponses`,
  `elo_avant`, `elo_apres`, `elo_difficulte`, `elo_k`, `difficulte`, `difficulte_reponses`,
  `question_empreinte`) dans une réponse faite à un client autre que le superutilisateur (T7, T18,
  T44, T46, T51, T65, T80).
  `explication` et `source`, permises dans la correction, sont cherchées partout ailleurs par T45 ;
  `elo`, nom de l'objet de `/moi`, du `bilan`, de la `correction` et des lignes de l'historique
  et champ des lignes du classement par Elo, est cherché par T51 là où il ne doit pas être ;
  `niveau` entier de `enjeu`, de `correction.elo` et de l'historique est permis (D126), le
  `niveau` stocké n'est jamais dans une réponse (T65).
- Le binaire épinglé est celui de Linux amd64 : les tests tournent sur le PC du mainteneur et sur la
  CI
  (Ubuntu), pas ailleurs.
- Lancés par la CI sur chaque PR qui touche `server/` ou
  `android-app/` (job « Tests serveur », D47), binaire gardé en cache.
