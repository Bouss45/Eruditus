# Règles : compte, partie, score, classement, nouvelles versions, avis, Elo, historique, salons, géographie

> Partie de la spec (`SPEC.md` § 2). **Dn** renvoie aux Décisions de `SPEC.md` § 3. Les routes
> citées sont détaillées dans `serveur.md` § 5.
>
> Toutes ces règles sont appliquées **par le serveur** (D8). L'app peut les pré-vérifier pour
> guider la saisie, jamais à la place du serveur ; en cas de désaccord, le serveur a raison.

---

## 1. Compte

### 1.1 Pseudo (D9)

- 3 à 20 caractères parmi `A–Z`, `a–z`, `0–9` et `_` (motif `^[A-Za-z0-9_]{3,20}$`) : ni espace,
  ni accent, ni tiret, ni emoji.
- L'app retire les espaces au début et à la fin de la saisie. Le serveur ne corrige rien : il
  refuse tout ce qui ne respecte pas le motif.
- **Casse** : le pseudo s'affiche tel qu'il a été créé (« Hibou_42 ») ; l'unicité et la connexion
  ignorent la casse (« hibou_42 » est déjà pris et permet de se connecter).
- **Noms réservés**, refusés quelle que soit la casse : `admin`, `administrateur`,
  `administrator`, `moderateur`, `moderator`, `modo`, `root`, `superuser`, `system`, `systeme`,
  `support`, `staff`, `officiel`, `official`, `null`, `undefined`, `anonyme`, `anonymous`,
  `joueur`, `invite`, `guest`, `test`, ainsi que tout pseudo qui commence par `eruditus`. La liste
  vit dans les hooks ; l'allonger ne touche pas les comptes existants.
- Modifiable depuis Paramètres (§ 1.8). Libéré à la suppression du compte et au changement de
  pseudo : quelqu'un d'autre peut le reprendre aussitôt, sans rien hériter.

### 1.2 Mot de passe (D10)

- 8 à 71 caractères **et** 72 octets au plus une fois encodé en UTF-8 : bcrypt ne prend que
  72 octets, et un accent en compte 2, un emoji 4. Avec des accents, la longueur maximale est donc
  plus courte. Tous caractères permis, aucune règle de composition.
- L'app applique **exactement** la même règle avant l'envoi (caractères et octets) ; le serveur
  la vérifie quand même (`mot_de_passe_invalide`).
- Les tests serveur couvrent 7, 8, 71 et 72 caractères, et 36 « é » (72 octets, accepté) contre
  37 « é » (74 octets, refusé).
- Haché par PocketBase (bcrypt). Jamais stocké par l'app ni écrit dans un log (`donnees.md`).

### 1.3 Création

- Entrées : pseudo et mot de passe (`POST /comptes`). Le serveur crée le compte, génère le code de
  récupération (§ 1.6) et renvoie le jeton, le joueur et le code. Le joueur est connecté
  aussitôt ; l'app affiche le code (`ecrans.md` § 5).
- Refus : pseudo invalide, réservé ou déjà pris ; mot de passe invalide ; trop de créations depuis
  la même IP (D23).
- Tout autre champ envoyé est ignoré (e-mail, score, code, champs système).

### 1.4 Connexion et session (D12)

- Connexion : pseudo (casse libre) et mot de passe, par l'API standard de PocketBase
  (`auth-with-password`). Une seule erreur, « Pseudo ou mot de passe incorrect » : on ne dit pas
  lequel des deux est faux.
- Le jeton est valable **30 jours**. À chaque démarrage de l'app, `auth-refresh` renvoie un jeton
  neuf de 30 jours qui remplace l'ancien : on ne se reconnecte qu'après 30 jours sans ouvrir
  l'app.
- Jeton refusé (401), au renouvellement ou sur n'importe quelle route : l'app efface la session et
  revient à Bienvenue avec « Ta session a expiré, reconnecte-toi. »
- Plusieurs téléphones peuvent être connectés au même compte, chacun avec son jeton.

### 1.5 Déconnexion (D13)

- « Se déconnecter » appelle `POST /comptes/deconnexion` : le serveur change la clé des jetons du
  compte, ce qui invalide **tous** ses jetons (ce téléphone et les autres).
- Puis l'app efface la session locale (`donnees.md` § 5), même si l'appel a échoué. Sans réseau,
  le jeton est donc oublié par le téléphone mais reste valable côté serveur jusqu'à son
  expiration (`serveur.md` § 6.7).

### 1.6 Code de récupération (D11)

- 16 caractères tirés au hasard par le générateur cryptographique du serveur, dans l'alphabet de
  Crockford : `0–9` et `A–Z` sans `I`, `L`, `O`, `U` (32 symboles, 80 bits). Affiché en 4 groupes
  de 4 : `7K3M-Q9XA-2HDE-F8RT`.
- Saisie tolérante : minuscules acceptées, espaces et tirets ignorés, `O` lu comme `0`, `I` et `L`
  lus comme `1` (règle de Crockford). La normalisation est la même côté app et côté serveur.
- Format, après normalisation : 16 symboles de l'alphabet, et 64 caractères saisis au plus.
  L'app juge le format avant l'envoi avec exactement cette règle (D55) : un test JVM relit
  l'alphabet, le motif, la limite et la normalisation dans `server/pb_hooks/eruditus/comptes.js`.
- Le serveur ne garde que l'empreinte SHA-256 du code normalisé (champ caché). Un code de 80 bits
  tiré au hasard n'a pas besoin d'un hachage lent. La comparaison se fait en temps constant.
- Affiché **une seule fois** : à la création du compte et après chaque récupération. Personne, pas
  même le serveur, ne peut le réafficher. Le serveur le renvoie déjà en 4 groupes :
  `7K3M-Q9XA-2HDE-F8RT`.
- **Récupération** (`POST /comptes/recuperation`) : pseudo + code + nouveau mot de passe. Le serveur
  vérifie, change le mot de passe (ce qui invalide tous les jetons existants), génère un nouveau
  code (l'ancien ne marche plus) et renvoie le jeton, le joueur et le nouveau code, que l'app
  affiche.
- Le nouveau mot de passe est vérifié d'abord (`mot_de_passe_invalide`), ce qui ne révèle rien.
  Ensuite une seule erreur, « Pseudo ou code incorrect », que le pseudo existe ou non, soit mal
  formé ou que le code soit faux ou mal formé ; essais limités par IP (D23).
- **Sans le code, le compte est perdu.** Il reste au classement : aucun compte n'expire en v1.

### 1.7 Suppression (D14)

- Depuis Paramètres : « Supprimer mon compte », mot de passe redemandé, confirmation, puis
  `POST /comptes/suppression`. Le serveur vérifie le mot de passe, puis efface en une transaction
  le compte, ses parties et ses réponses. Le joueur disparaît du classement à la requête
  suivante ; le pseudo est libre.
- Mot de passe faux : refus, rien n'est effacé ; essais limités par IP (D23).
- Sans réseau : impossible, rien n'est effacé.
- Après succès, l'app efface la session locale et revient à Bienvenue.

### 1.8 Changement de pseudo (D79, D80)

- Depuis Paramètres, sans mot de passe : `POST /comptes/pseudo` avec le nouveau pseudo. Le serveur
  le juge avec **la même fonction** qu'à la création (§ 1.1) : motif, noms réservés, déjà pris
  (casse ignorée). Le pseudo du joueur lui-même ne compte pas comme pris : changer seulement la
  casse (« hibou_42 » → « Hibou_42 ») est permis. Un pseudo identique à l'actuel ne change rien
  (succès).
- **Une fois par 24 heures** par compte, comptées depuis le dernier changement réussi :
  avant, `pseudo_trop_recent`. Un refus ne compte pas ; le premier changement est libre, même
  juste après la création du compte (D80).
- Après succès : l'ancien pseudo est libre aussitôt (§ 1.1) ; le score, les parties, les
  réponses, le rang, le code de récupération et les jetons ne changent pas. Le classement et
  `/moi` montrent le nouveau dès la requête suivante ; connexion et récupération se font avec le
  nouveau seulement. Les autres appareils du compte restent connectés et reçoivent le nouveau
  pseudo à leur prochain `/moi`.
- Essais limités par IP (D23, D82).

### 1.9 Changement de mot de passe (D81)

- Depuis Paramètres : `POST /comptes/mot-de-passe` avec le mot de passe actuel et le nouveau. Le
  nouveau est vérifié d'abord (§ 1.2, `mot_de_passe_invalide`), puis l'actuel
  (`mot_de_passe_incorrect`) ; rien ne change après un refus. Essais limités par IP (D23, D82).
- Après succès, en une transaction : le nouveau mot de passe remplace l'ancien et la clé des
  jetons change, ce qui ferme **toutes** les sessions du compte, celle de ce téléphone comprise
  (comme la déconnexion, § 1.5). La réponse porte un jeton neuf de 30 jours, que l'app enregistre
  aussitôt à la place de l'ancien : ce téléphone reste connecté, les autres devront se reconnecter
  avec le nouveau mot de passe.
- Le code de récupération ne change pas. Le nouveau mot de passe peut être égal à l'actuel :
  seules les autres sessions tombent.

---

## 2. Partie (D15)

### 2.1 Création

« Jouer » appelle `POST /parties`. Le serveur :

1. abandonne la partie en cours du joueur, s'il y en a une (§ 2.5) ;
2. tire 5 questions actives différentes (D105) : d'abord celles qui n'ont jamais été servies à ce
   joueur, au hasard ; puis, quand il les a toutes vues, celles qui lui ont été servies il y a le
   plus longtemps (date de leur dernier service). Une question resservie ne change pas son Elo
   (§ 8.4) ;
3. crée la partie et sert la question 1, dont le chrono démarre à cet instant (et, si elle est
   comptée pour l'Elo, compte sa perte, § 8.5).

Moins de 5 questions actives dans la banque : refus (`banque_insuffisante`), cas d'un serveur mal
rempli.

### 2.2 Question servie et chrono

- Une question servie contient : son numéro (1 à 5), le total (5), l'énoncé, les 4 choix dans
  l'ordre de la banque, le délai (20 s), le temps restant et l'enjeu (§ 8.8). **Jamais la bonne
  réponse** (D16), ni l'explication, ni la source (D97), ni le niveau stocké (D98, D126) : l'enjeu
  n'en donne qu'un niveau en mots, dérivé de la difficulté.
- Le chrono est celui du serveur : il note l'heure à laquelle il sert la question. Une réponse
  reçue plus de **23 s** après (20 s + 3 s de marge réseau) est hors délai.
- L'app affiche un compte à rebours de 20 s calé sur le temps restant envoyé par le serveur. À 0,
  elle envoie « sans réponse » pour recevoir la correction.
- Redemander la question en cours (`POST /parties/{id}/question`, après une rotation ou une brève
  coupure) renvoie la même question avec le temps restant : le chrono ne repart pas de zéro.
- App en arrière-plan : le chrono continue côté serveur. L'app n'envoie rien tant qu'elle est en
  arrière-plan ; à son retour (ou quand l'écran est recréé), une question qui attend encore sa
  réponse est redemandée et le compte à rebours recalé sur le temps restant ; à 0, « sans
  réponse » part aussitôt (D66). Une correction déjà affichée n'est jamais redemandée : ce serait
  servir la question suivante.

### 2.3 Réponse et correction

- Le joueur touche un choix ; les choix se verrouillent (un seul envoi) et l'app appelle
  `POST /parties/{id}/reponse` avec le numéro et le choix (0 à 3, ou `null` = sans réponse).
- Le serveur vérifie que la partie est à ce joueur et en cours, que le numéro est celui de la
  question servie et pas encore répondue, et que le choix est valide. Il enregistre la réponse et
  renvoie la correction : correcte ou non, **bonne réponse**, hors délai ou non, point gagné (0 ou
  1) avec sa raison, score total du joueur, la variation d'Elo de cette question (§ 8.8), et
  l'explication et la source de la question, s'il y en a (D96, D97). Une réponse refusée ne renvoie ni correction, ni explication, ni source.
- Correction (D32) : la réponse est correcte si le choix est la bonne réponse **et** arrive dans
  le délai (hors délai = fausse). Une seule raison, la première qui s'applique : hors délai, sans
  réponse, fausse, déjà réussie, gagné.
- Une réponse enregistrée est définitive : une seconde réponse au même numéro est refusée.
- Après la correction, « Question suivante » appelle `POST /parties/{id}/question`, qui sert la
  question suivante et démarre son chrono : le temps passé à lire la correction ne compte pas.
- Après la 5e réponse, la partie est terminée ; la correction contient aussi le bilan : bonnes
  réponses sur 5, points gagnés dans la partie, score total.

### 2.4 Points (D17)

- **1 point** si la réponse est correcte, dans le délai, et que le joueur n'a jamais réussi cette
  question auparavant.
- Sinon **0**, avec sa raison : fausse, sans réponse, hors délai, ou déjà réussie (« Bonne
  réponse, déjà réussie : pas de point cette fois »).

### 2.5 Abandon et coupure

- Une partie est abandonnée quand le joueur en commence une autre, ou quand elle n'a eu aucune
  activité (question servie ou réponse) depuis 30 minutes, constaté à l'accès suivant à cette
  partie. « Abandonner » dans l'app ne fait
  qu'en sortir : il n'y a pas de route d'abandon.
- Les réponses déjà envoyées restent acquises, points compris. Une question servie sans réponse
  compte comme vue, pas comme réussie : elle pourra rapporter plus tard (`serveur.md` § 6.7).
  Pour l'Elo, elle compte comme fausse (§ 8.5).
- Coupure réseau pendant une partie : écran « Pas de connexion » ; la partie est perdue pour
  l'app (pas de reprise en v1, `SPEC.md` § 5.2) et « Réessayer » ramène à l'Accueil. De même si
  Android tue l'app pendant une partie : elle repart de l'aiguillage (D65).

---

## 3. Score (D17)

- Score = nombre de questions **différentes** que le joueur a réussies (correctes, dans le
  délai), toutes parties confondues. Points d'une partie = questions qui ont rapporté dans cette
  partie.
- Calculé par le serveur à chaque demande à partir des réponses enregistrées. Aucun champ de score
  n'existe : il n'y a rien à écrire ni à falsifier.
- Jamais remis à zéro en v1 ; supprimer le compte le supprime.
- Plafond : le nombre de questions de la banque, qui monte quand on en ajoute. Une question
  désactivée garde les réussites qu'elle a déjà comptées.
- Depuis l'Elo (D108), le score ne classe plus : l'app l'affiche comme « bonnes réponses ». Il
  reste calculé de même, et sert encore le classement par points de l'app précédente (§ 4).

---

## 4. Classement (D18, D108)

- Joueurs classés : au moins **30 réponses comptées** (§ 8.4), c'est-à-dire sortis du statut
  provisoire (§ 8.3). Ordre : Elo décroissant, puis pseudo croissant (sans tenir compte de la
  casse).
- Rang de compétition : 1 + nombre de joueurs classés à l'Elo strictement supérieur (1, 2, 2, 4).
- **Top 10** : les 10 premières lignes dans cet ordre. Si des ex æquo débordent, la 10e ligne
  coupe ; chacun garde son rang.
- **Ma ligne** : mon rang, mon pseudo, mon Elo, et le nombre de joueurs classés (« 12e sur
  48 »). Dans le top 10, ma ligne y est mise en avant ; plus loin, elle s'affiche sous le top 10.
  Provisoire : pas de ligne ; je vois mon Elo (Accueil, Résultat) et le nombre de réponses
  comptées qui me manquent.
- Une ligne ne contient que rang, pseudo et Elo : aucun identifiant ni autre donnée d'un joueur.
  L'Elo d'un joueur provisoire n'est montré qu'à lui.
- Calculé par le serveur à chaque demande (`GET /classement/elo`), à partir de l'Elo et du
  compteur gardés sur chaque joueur (§ 8.5) ; aucun cache dans l'app (D20).
- **Dans l'app (D72)** : rangs, ordre et Elo sont ceux du serveur, jamais recalculés. Ma ligne
  est dans le top 10 si l'une de ses lignes porte le pseudo de `moi` (casse ignorée : un pseudo
  est unique, D9) ; sinon, et si `moi` n'est pas nul, elle s'affiche sous le top 10, même quand
  son rang est 10 (ex æquo coupé par la 10e ligne).
- **Classement par points, pour l'app précédente (D22)** : `GET /classement`, et le rang et le
  nombre de classés de `/moi`, restent calculés comme avant l'Elo (score d'au moins 1 point,
  score décroissant, mêmes ex æquo, mêmes lignes), pour qu'une app pas encore mise à jour
  marche. L'app de l'Elo ne les affiche plus.

---

## 5. Version minimale (D21, D22)

- Au démarrage, avant tout, l'app lit `GET /info` (public, sans jeton, D30) : `versionMinimale`,
  un versionCode, constante des hooks qui vaut 1000 au départ (D35). Si le versionCode de l'app
  est inférieur : écran « Mise à jour nécessaire », rien d'autre n'est accessible.
- `/info` injoignable : « Pas de connexion ».
- L'app ignore les champs JSON inconnus et traite un code d'erreur inconnu comme une erreur
  générique : un serveur plus récent ne la casse pas.
- Remonter `versionMinimale` est un dernier recours, quand un changement incompatible ne peut pas
  être évité. D22 demande d'abord de garder les routes `/v1` (`serveur.md` § 6.6).
- **Salons** (D161 – D164) : `/info` porte aussi `versionMinimaleSalons` (1000 au départ). Elle ne
  ferme que les salons, jamais le solo, le compte, le classement ni l'historique. L'app envoie son
  versionCode dans l'en-tête `X-Eruditus-Version` (999 999 999 pour un build sans `-Pnumero`) ;
  sans en-tête, le serveur compte 1000. Sous le minimum, toute route de salon répond
  `version_trop_ancienne` sans rien écrire, et l'app affiche « Mets à jour Eruditus pour jouer à
  plusieurs. » (`ecrans.md` § 18.1).
- Le minimum des salons ne monte qu'à la main, quand le salon change de façon incompatible, jamais
  à chaque Release, et hors des heures de jeu : un joueur sous le minimum est arrêté en plein
  salon (D161).

---

## 6. Nouvelles versions (D61 – D64)

Règles de l'app seule, reprises de MuscleNote (`UpdateRules`), sans notification. Le serveur
Eruditus n'y prend aucune part ; la version minimale (§ 5) reste la seule obligation.

### 6.1 Quand vérifier

- Build release seulement. Debug et preview ne vérifient rien : leur versionCode (1000) serait
  toujours dépassé.
- Au chargement de l'Accueil, si elle est due, comme MuscleNote : **6 h** après la dernière
  vérification réussie, et **1 h** après le dernier échec. Les deux délais s'appliquent : un échec
  récent retarde l'essai même si la dernière réussite date de plus de 6 h.
- Jamais vérifié, ou date dans le futur (horloge du téléphone reculée), comptent comme dus.
- Une réussite efface l'échec précédent. Une seule vérification à la fois.

### 6.2 Lire la dernière Release

- `GET https://api.github.com/repos/Bouss45/Eruditus/releases/latest` : GitHub y renvoie la
  dernière Release qui n'est ni un brouillon ni une préversion ; l'app vérifie quand même
  `draft` et `prerelease`.
- Version : le tag sans son `v` (`v1.0.13` → `1.0.13`). Un tag sans aucun nombre (`latest`) est
  ignoré.
- APK : le premier fichier dont le nom finit par `.apk` (`Eruditus-v1.0.13.apk`,
  `spec/publication.md` § 2). Sans APK, la page de la Release (`html_url`).
- Réponse illisible, sans tag ou sans page, statut autre que 200 (dont 403 et 429 de la limite de
  60 requêtes par heure), plus de 1 Mo : échec. Champs inconnus ignorés.

### 6.3 Plus récente que l'app installée

- Tag `v1.0.n` (forme de `release.yml`) : versionCode 1000 + n, comparé au versionCode installé.
- Autre forme : nombres un à un contre le versionName installé, un nombre manquant valant 0
  (`1.0.10` après `1.0.9`, `1.1` après `1.0.42`, `1.0` égale `1.0.0`).
- Égale ou plus ancienne : rien n'est annoncé.

### 6.4 Annonce et « Plus tard »

- Annoncée : la dernière Release connue, plus récente que l'app installée, différente de la
  version ignorée.
- « Plus tard » ignore cette version : elle n'est plus jamais annoncée ; une plus récente l'est.
- Une fois l'app mise à jour à cette version ou plus, l'annonce disparaît d'elle-même.
- Un échec de vérification ne change rien : ni annonce effacée, ni « Pas de connexion ».

### 6.5 Télécharger et Mettre à jour (D63)

- Obtainium a installé l'app si l'installateur ou l'initiateur de l'installation est
  `dev.imranr.obtainium`, `dev.imranr.obtainium.fdroid` ou `com.android.vending` : c'est ainsi
  qu'Obtainium se présente quand il installe par Shizuku, et Eruditus n'est pas sur le Play
  Store.
- Alors : Obtainium, sa variante d'abord puis l'autre. Sinon, ou si aucun ne s'ouvre : l'APK de la
  dernière Release connue, à défaut sa page, à défaut la page de la dernière Release du dépôt.
- « Télécharger » prend la Release annoncée. « Mettre à jour » prend la dernière Release connue si
  elle est plus récente que l'app installée, même ignorée par « Plus tard » ; sinon, la page de la
  dernière Release du dépôt.

---

## 7. Avis (D85 – D94)

Un joueur connecté envoie une idée, un bug ou une question à revoir. Le serveur ne garde pas
l'avis : il le transmet aussitôt au mainteneur, sur Discord (`serveur.md` § 5.4).

### 7.1 Texte (D86)

Une seule règle, appliquée par le serveur, qui fait foi, et par l'app avant l'envoi, dans cet
ordre :

1. `\r\n`, puis `\r` seul, deviennent `\n` ;
2. les autres caractères de contrôle sont retirés : U+0000 – U+001F sauf `\n` (la tabulation est
   donc retirée), et U+007F – U+009F ;
3. les blancs du début et de la fin sont retirés : ceux que retire `trim()` en JavaScript (espace,
   `\n`, U+00A0, U+1680, U+2000 – U+200A, U+2028, U+2029, U+202F, U+205F, U+3000, U+FEFF).

Le reste est gardé tel quel : lignes vides, espaces intérieurs, émojis, caractères invisibles.
Le texte obtenu doit faire **1 à 1000 caractères**, comptés en points de code, sinon
`avis_invalide` : un émoji simple compte 1 ; une séquence (drapeau, teinte de peau, famille) compte
chacun de ses points de code, comme pour le mot de passe (§ 1.2).

- L'app compte et vérifie avec exactement cette règle (compteur, bouton) et envoie le texte déjà
  passé par elle ; le serveur la rejoue sur ce qu'il reçoit.
- Les mêmes cas (`server/tests/cas-avis.json` : retours à la ligne, contrôles, blancs, émojis,
  1000 et 1001 caractères) sont joués par les tests serveur, à travers la route, et par les tests
  JVM de l'app.

### 7.2 Envoi (D87, D88)

- `POST /avis` avec le texte, la version de l'app et celle d'Android. Le pseudo est celui du
  jeton, au moment de l'envoi (après un changement de pseudo, le nouveau) ; un pseudo ou un autre
  joueur écrit dans le corps est ignoré.
- Versions : informatives, jamais crues et jamais cause d'un refus. Chacune n'est gardée que si
  elle suit son motif : version de l'app comme « 1.0.6 » ou « 1.0.0-preview », version d'Android
  comme « 15 » ou « 8.1.0 » ; sinon « inconnue ».
- Le message reçu par le mainteneur : « Avis de Hibou_42 », le texte, puis « Eruditus 1.0.6 ·
  Android 15 » et l'heure. Aucune mention n'y notifie personne (`@everyone`, `@here` et les
  autres restent du texte).

### 7.3 Fréquence (D90)

- **Un avis réussi par compte et par 10 minutes glissantes**, comptées depuis le dernier avis
  transmis : avant, `avis_trop_recent`. Un refus (texte invalide, trop tôt) ou un échec de
  Discord ne compte pas ; le premier avis est libre.
- Deux avis du même compte envoyés en même temps : un seul part, l'autre est `avis_trop_recent`.
- En plus, 5 avis par heure et par IP (D23, D91).

### 7.4 Conservation (D88)

- Le serveur ne garde que la date du dernier avis réussi du compte (champ caché), effacée avec le
  compte. Le texte n'est écrit ni dans la base ni dans un journal.
- Sur le téléphone, le texte ne vit que dans la mémoire de l'écran (`donnees.md` § 3).
- Les avis déjà transmis restent sur Discord après la suppression du compte.

---

## 8. Elo (D102 – D113)

Chaque joueur a un Elo, chaque question une difficulté. Le serveur seul les calcule et les écrit
(D8), à partir des réponses ; l'app n'envoie que ses choix. L'Elo classe les joueurs (§ 4) ; les
points (§ 2.4, § 3) restent, comme « bonnes réponses ». Le tirage ne tient pas compte de l'Elo.
Hors périmètre : thèmes, Elo par thème, vitesse, saisons, mode en ligne (`SPEC.md` § 5).
Constantes : `serveur.md` § 5.5 (D111). Affichage : `ecrans.md` § 8, § 10, § 11.

### 8.1 Échelle (D103)

- Elo entier ; départ **1000** (à la création du compte), plancher **100** : il ne descend jamais
  plus bas.
- Difficulté de départ d'une question, selon son niveau (D98) :

  | niveau | 1 | 2 | 3 | 4 | 5 | 0 (aucun) |
  |---|---|---|---|---|---|---|
  | difficulté | 800 | 1200 | 1600 | 2000 | 2400 | aucune |

  Une question sans niveau ne change aucun Elo, ni le sien, et n'est pas une réponse comptée.

### 8.2 Attendu et résultat (D103)

- Attendu d'un joueur d'Elo P contre une question de difficulté Q :

  E = 0,25 + 0,75 × 1 / (1 + 10^((Q − P) / 400))

  Un QCM à 4 choix donne au moins 25 % de chances : E va de 0,25 (question bien trop difficile)
  à 1 (bien trop facile) ; à P = Q, E = 0,625.
- Résultat S : **1** pour une réponse correcte (juste et dans le délai, D32) ; **0** pour une
  réponse fausse, sans réponse, hors délai ou abandonnée (§ 8.5). La vitesse n'entre pas dans le
  calcul : répondre en 2 s ou en 19 s donne le même Elo.
- Nouvel Elo : max(100, arrondi(P + K × (S − E))), à l'entier le plus proche, ,5 vers le haut.
- Exemples : à 1000 contre une question à 1600 (K = 40), 1029 si juste, 989 si faux. À niveau
  égal (K = 24), +9 si juste, −15 si faux : il faut en réussir plus de 62,5 % pour monter. À 2300
  contre une question à 800 (K = 24), une erreur coûte 24 (2276), une bonne réponse ne rapporte
  rien.

### 8.3 K et statut provisoire (D104)

| réponses comptées avant celle-ci | K | statut |
|---|---|---|
| 0 – 29 | 40 | provisoire |
| 30 – 199 | 24 | classé |
| 200 et plus | 12 | classé |

- K élevé au début : l'Elo trouve vite le niveau du joueur ; plus bas ensuite : il se stabilise.
- **Provisoire** : moins de 30 réponses comptées. Le joueur voit son Elo (Accueil, Résultat), mais
  n'apparaît pas au classement (§ 4), et ses réponses ne font pas bouger la difficulté des
  questions (§ 8.6). Sa 30e réponse comptée, encore à K = 40, le fait classer.

### 8.4 Réponses comptées (D105)

- Une question ne compte qu'à la **première tentative** du joueur : la première fois qu'elle lui
  est servie, et seulement si elle a un niveau. C'est décidé quand elle est servie : une autre
  ligne de réponse de ce joueur sur cette question, même d'avant l'Elo, l'en empêche.
- Une question resservie (§ 2.1) ne change ni l'Elo, ni le compteur, ni la difficulté. Ses points
  suivent toujours D17 (§ 2.4) : une question vue, ratée, puis réussie plus tard rapporte encore
  son point aux « bonnes réponses ».
- Les réponses d'avant l'Elo ne sont jamais rejouées : les joueurs existants partent de 1000 avec
  0 réponse comptée (D110), et les questions qu'ils ont déjà vues ne compteront pas pour eux.
- **Banque épuisée** : quand le joueur a vu toutes les questions actives, le tirage lui ressert
  les plus anciennes (§ 2.1), sans aucun effet sur son Elo : ses parties sont des révisions,
  jusqu'à l'arrivée de nouvelles questions. Le Résultat d'une partie dont les 5 questions avaient
  toutes déjà été servies dit « Révision : sans effet sur l'Elo » au lieu d'une variation de 0,
  et l'Accueil l'explique en une phrase tant que la banque est épuisée (`ecrans.md` § 8, § 10).
- **Question vue en salon** (D151) : elle ne compte pas non plus. Une question dont le compte a
  reçu en salon l'énoncé ou la correction (§ 11.9) est servie en solo sans effet sur l'Elo, même
  si le solo ne la lui a jamais servie : « Déjà vue : sans effet sur l'Elo » (§ 8.8), aucune
  variation, ni Elo, ni compteur, ni difficulté qui bouge, et l'historique la montre ainsi (§ 10).
  C'est décidé au service, comme la première tentative. Le tirage du solo ne change pas : pour
  lui, une question vue seulement en salon n'a encore jamais été servie. Le point de D17 suit la
  règle habituelle.

### 8.5 Mise à jour (D106)

Par le serveur seul, dans la transaction de la route qui sert ou corrige la question, jamais
ailleurs (`serveur.md` § 5.5).

1. **Question servie et comptée** (création de partie, question suivante) : le serveur fixe E et
   K, puis compte aussitôt la perte (S = 0) : l'Elo du joueur devient max(100, arrondi(P − K ×
   E)), et son compteur de réponses comptées avance de 1.
2. **Réponse correcte enregistrée** : la perte est remplacée par le gain, max(100, arrondi(P + K ×
   (1 − E))), calculé depuis le même Elo de départ P, la même difficulté et le même K. Fausse,
   sans réponse ou hors délai : la perte reste.
3. **Abandon** (quitter l'app, laisser filer le chrono sans rien envoyer, nouvelle partie, 30 min
   d'inactivité) : rien à faire, la perte est déjà comptée. Abandonner ne protège jamais l'Elo, et
   l'Accueil le montre dès le retour.

- **Question redemandée** (retour au premier plan, recréation de l'écran, D66 ; § 2.2) : ce n'est
  pas une nouvelle mise en service. La perte déjà comptée ne l'est pas une seconde fois, le
  compteur n'avance pas, et la question garde son Elo d'avant, celui de sa mise en service : le
  gain d'une bonne réponse se calcule depuis lui, quel que soit le nombre de fois où elle a été
  redemandée.
- Une réponse envoyée deux fois n'est enregistrée qu'une fois (§ 2.3), son gain aussi.
- Pendant une question comptée, l'Elo du joueur, au classement comme dans `/moi`, compte déjà la
  perte, jusqu'à la réponse (20 s au plus, sauf abandon).
- **Variation d'une partie** (Résultat) : somme des écarts (après − avant) de ses réponses
  comptées ; 0 si aucune. Partie de révision (§ 8.4) : pas de variation, « Révision : sans effet
  sur l'Elo ».
- Chaque réponse comptée garde l'Elo avant et après, la difficulté et le K utilisés : chaque pas
  se contrôle, et tout se rejoue dans l'ordre des réponses.

### 8.6 Difficulté des questions (D107)

- Part de la valeur de son niveau (§ 8.1).
- Ne bouge qu'avec les **réponses données** : un choix reçu dans le délai, juste ou faux, d'un
  joueur **non provisoire** au moment où la question lui a été servie. Jamais avec « sans
  réponse » (délai écoulé), une réponse hors délai ou un abandon : seules les réponses données
  disent quelque chose de la question (un délai écoulé peut venir d'une distraction, d'une app
  tuée ou du réseau).
- Les 30 premières de ces réponses ne font que compter. À partir de la 31e : Q' = arrondi(Q − 8 ×
  (S − E)), avec l'attendu E du joueur : une question ratée monte, une question réussie descend,
  d'autant plus que c'était inattendu.
- Bornée à **± 300** autour de la valeur de son niveau : un niveau 3 reste entre 1300 et 1900.
- Gardée sur la question et mise à jour dans la transaction de la réponse : rien n'est recalculé
  quand on lit l'Accueil ou le classement.
- Niveau **réellement** changé à l'import de la banque (ajouté, modifié, retiré) : la difficulté
  reprend la valeur du nouveau niveau, et son compteur repart de 0 ; niveau retiré : plus de
  difficulté, la question ne compte plus. Réimporter le même fichier, ou changer seulement
  l'énoncé, les choix, la bonne réponse, l'explication ou la source, ne remet rien à zéro.
- La suppression d'un compte efface ses réponses, pas ce qu'elles ont fait aux difficultés.
- **Seulement le solo** (D152) : les réponses données en salon ne bougent jamais la difficulté,
  ni son compteur, et ne comptent pas parmi les 30 réponses avant mouvement.

### 8.7 Plafond naturel (D104)

- Plus l'Elo dépasse la difficulté, plus la bonne réponse est attendue : elle rapporte de moins
  en moins, et une erreur coûte presque K. C'est voulu, et la formule le fait seule.
- Arrondie, une bonne réponse ne rapporte plus rien dès que l'Elo dépasse la difficulté de plus
  de 618 (K = 24) ou de 492 (K = 12), alors qu'une erreur coûte encore presque K.
- Le plafond est donc la question la plus difficile de la banque : 2400 au départ, 2700 au plus si
  elle monte (§ 8.6). Pour tenir 3000 à K = 12, il faudrait ne presque jamais se tromper, et
  seulement sur des questions montées au-delà de 2500 parce que les joueurs classés les ratent :
  3000 est presque hors d'atteinte.
- Avec la banque de 150 questions, nul ne dépasse 150 réponses comptées (K reste à 24) : sans
  aucune erreur, on finit vers 2250 ; avec 9 bonnes réponses sur 10, vers 2050.

### 8.8 Enjeu et variation de la question (D125 – D129)

Avant de répondre, le joueur voit le niveau de la question en mots et ce qu'il gagne ou perd ;
après, ce qu'il a obtenu. Le serveur calcule et renvoie ces nombres (`serveur.md` § 5.6) ; l'app
ne calcule rien.

- **Une seule fonction** (D125) donne la perte, max(100, arrondi(P − K × E)), et le gain, max(100,
  arrondi(P + K × (1 − E))) : la perte écrite au service (§ 8.5, point 1), le gain écrit à la
  réponse correcte (point 2) et l'enjeu annoncé viennent d'elle. Enjeu : gain annoncé = gain − P,
  perte annoncée = P − perte, entiers ≥ 0 (le plancher de 100 est déjà dans ces valeurs).
- **Figé au service** : P, Q et K sont ceux de la ligne de la question (§ 8.5) ; l'enjeu se
  recalcule toujours depuis eux, jamais depuis la difficulté actuelle de la question ni l'Elo
  actuel du joueur. Question redemandée, difficulté qui bouge pendant la question : même chiffre.
- **Avec la perte déjà comptée** : le joueur voit « rater −28 » alors que cette perte est déjà
  appliquée (§ 8.5) ; répondre juste la remplace par « réussir +12 ». À la correction, la variation
  obtenue est celle de la ligne (`elo_apres − elo_avant`).
- **Niveau en mots** (D126) : de la difficulté de la ligne, par ces seuils (milieux de § 8.1).

  | difficulté | < 1000 | < 1400 | < 1800 | < 2200 | 2200 et plus |
  |---|---|---|---|---|---|
  | niveau | 1 | 2 | 3 | 4 | 5 |
  | libellé | Très facile | Facile | Moyen | Difficile | Expert |

  Tant qu'elle n'a pas bougé (§ 8.6), c'est son niveau d'origine ; ensuite, elle peut changer de
  libellé : le libellé dit ce que vaut la question aujourd'hui, pas ce que le mainteneur en a
  écrit.
- **Sans effet** (D127) : question sans niveau (rien sur le niveau, « Sans effet sur l'Elo »),
  question déjà vue ou révision (le niveau, « Déjà vue : sans effet sur l'Elo »). Un 0 s'écrit
  « 0 », jamais « +0 » ni « −0 ».
- **Jamais avant la réponse** : ni la bonne réponse, ni l'explication, ni la source (D97).

---

## 9. Signalement d'une question (D118 – D124)

- Après sa réponse, un joueur peut signaler la question qu'il vient de recevoir, une fois par
  question et par compte : motif (réponse fausse, énoncé ambigu, explication fausse, autre) et
  commentaire facultatif de 200 caractères (règle de D86). Le serveur retrouve la question par
  la partie et le numéro (`serveur.md` § 5.4).
- 5 signalements par compte et par heure.
- À 3 comptes distincts, la question est mise en observation : elle n'est plus tirée, tant que le
  mainteneur ne l'a pas remise en jeu (`serveur.md` § 9). Le serveur garde au moins 50 questions
  servables.
- **Elo** (D122) : les réponses déjà comptées restent. Une partie en cours qui a déjà la question
  la sert jusqu'au bout et compte la réponse ; la difficulté de la question et son compteur ne
  bougent plus. Une question en observation ne compte pas pour `revision` (§ 8).
- Un signalement ne change ni le score, ni l'Elo du joueur qui signale.
- **En salon** (D153) : un membre signale une question du salon une fois sa correction servie,
  avec les mêmes motifs, la même limite de 5 par heure et le même seuil de 3 comptes ; une
  question déjà signalée par ce compte, en solo ou en salon, ne l'est pas deux fois.

---

## 10. Historique des parties et courbe (D131 – D136)

Le joueur retrouve ses parties passées, avec ce que chaque question a fait à son Elo. Rien n'est
stocké sur le téléphone (`donnees.md` § 3) : tout vient du serveur (`serveur.md` § 5.6).

- **Quelles parties** : les parties terminées et abandonnées du compte, de la plus récente à la
  plus ancienne, 20 par page. La partie en cours n'y est jamais, ni sa liste de questions. Une
  partie abandonnée par inactivité n'y apparaît qu'une fois constatée (§ 2.5), c'est-à-dire au
  prochain `POST /parties`.
- **Quelles questions** : seulement celles qui ont été servies. Une question non répondue
  (partie abandonnée) montre son énoncé et ses choix, jamais la bonne réponse, l'explication ni
  la source : le joueur ne les a pas vues, et ne doit pas les trouver ici (D134).
- **Variation** : par question, la variation de § 8.8 ; par partie, leur somme (§ 8.5). Les
  arrondis sont faits question par question à l'écriture, donc la somme tombe juste, sans
  recalcul (D133).
- **Question modifiée, désactivée ou retirée depuis** (D132) : le détail n'est plus affiché ; le
  verdict, la variation et le niveau gardés restent. Le détail d'une question n'est montré que si
  l'énoncé, les choix et la bonne réponse sont ceux qu'elle avait quand elle a été servie.
- **Limites** : l'Elo déjà compté n'est jamais recalculé si une question est corrigée (D123) ;
  les parties jouées avant l'enjeu n'ont pas de détail ; avant l'Elo, pas de variation.
- **Courbe** (D135) : l'Elo après chacune des 50 dernières parties qui l'ont fait bouger, avec
  l'Elo de départ ; une révision n'ajoute pas de point ; la partie en cours est exclue.

---

## 11. Salons en direct (D139 – D153)

Des amis jouent ensemble, en même temps, dans un salon privé. Le serveur fixe l'horaire au
démarrage, pose chaque question à tous au même instant, corrige et classe ; l'app n'envoie que
des choix (D8). Rien de ce qui se passe en salon ne touche le solo (§ 11.9).

### 11.1 Cycle (D142)

| état | quand | ce qu'on peut faire |
|---|---|---|
| attente | de la création à 30 min après | rejoindre par le code ; l'hôte règle, exclut, démarre ou ferme |
| démarré | du démarrage à la fin de l'horaire (§ 11.3) | répondre ; revenir après une absence ; quitter |
| fini | après la dernière correction | lire le classement final |
| expiré | 30 min après la création sans démarrage | rien : « Ce salon a expiré. » |
| fermé | « Quitter » de l'hôte en attente | rien : « L'hôte a fermé le salon. » |

Un salon fini, expiré ou fermé est supprimé 24 h plus tard, avec ses membres et ses réponses.
Les vues en salon (§ 11.9) restent.

### 11.2 Code et joueurs (D143, D144)

- Code : 6 caractères parmi `23456789ABCDEFGHJKLMNPQRSTUVWXYZ` (« K7M4QX »), sans casse, espaces
  ignorés. Il n'ouvre le salon que tant qu'il est en attente, et n'est montré qu'à ses membres.
- 10 codes refusés par compte et par heure, puis `code_essais_trop_nombreux` ; 20 essais par
  10 min et par IP.
- 20 joueurs au plus, hôte compris ; 2 au moins pour démarrer. Salon complet : `salon_complet`.
- Un salon vivant (attente ou démarré) à la fois : en créer ou en rejoindre un autre fait
  quitter le premier (et le ferme si on y attendait en hôte).
- Pas d'arrivée après le démarrage.

### 11.3 Horaire et chrono commun (D140, D141)

Au démarrage, le serveur tire les questions et note l'heure, `demarre_le`. Tout l'horaire en
découle :

| étape | durée | début |
|---|---|---|
| annonce | 3 s | `demarre_le` |
| question k | D (la durée réglée) | `demarre_le` + 3 s + (k − 1) × (D + 12 s) |
| marge k | 2 s | fin de la question k |
| correction k | 10 s | fin de la marge k |
| fin | — | fin de la correction n |

- Une réponse est reçue jusqu'à la fin de la marge ; ensuite, `reponse_fermee`, et la question
  compte sans réponse.
- La question n'est envoyée qu'à son début, la correction qu'à la fin de sa marge.
- Le chrono de l'app part de la fin annoncée par le serveur, convertie dans son horloge
  monotone par l'écart mesuré à chaque réponse (`maintenant`). Elle n'utilise jamais l'heure du
  téléphone. À 0, elle n'envoie rien : l'absence de réponse suffit.
- L'horaire ne s'arrête jamais : ni pause, ni fin anticipée.
- Exemple, 10 questions de 20 s : 3 + 10 × 32 = 323 s, environ 5 min 23 s ; 40 questions de 30 s,
  environ 28 min.

### 11.4 Hôte et réglages (D145, D146)

- En attente : nombre de questions (5 à 40 par 5, 10 par défaut), durée (10, 15, 20 ou 30 s,
  20 par défaut), exclure un joueur (il ne peut plus revenir dans ce salon), démarrer (2 joueurs
  au moins), quitter, ce qui ferme le salon pour tous.
- Sans « Quitter » de l'hôte, le salon attend jusqu'à son expiration. Aucune détection d'absence,
  aucune passation.
- Après le démarrage, l'hôte est un joueur comme les autres ; son départ ne change rien.
- Premier sujet (D160) : 2 joueurs, 1 question de 20 s, rien à régler.

### 11.5 Absences (D144)

- Déconnexion, veille, app tuée : le salon continue sans le joueur ; les questions manquées
  comptent sans réponse.
- Retour : l'app redemande l'état et reprend à l'étape en cours. Une question en cours se joue
  avec le temps qu'il lui reste ; une correction en cours s'affiche.
- Quitter après le démarrage : départ définitif ; ses points restent au classement.

### 11.6 Points et classement (D147)

| niveau de la question (D126) | 1 Très facile, 2 Facile | 3 Moyen | 4 Difficile, 5 Expert | sans niveau |
|---|---|---|---|---|
| points | 1 | 2 | 3 | 1 |

- Le niveau est figé au tirage, depuis la difficulté de ce moment.
- Bonne réponse : le bon choix, reçu avant la fin de la marge. Pas de bonus de rapidité.
- Classement : points décroissants, puis bonnes réponses, puis temps cumulé des bonnes réponses
  (mesuré par le serveur, du début de la question à la réception, jamais affiché), puis ex æquo
  au même rang (1, 2, 2, 4), dans l'ordre des pseudos.
- Il ne compte que les questions déjà corrigées.

### 11.7 Tirage (D148)

- Questions actives, hors observation, toutes différentes dans le salon.
- D'abord celles qu'aucun membre n'a encore vues en salon (§ 11.9), au hasard ; puis celles vues
  il y a le plus longtemps par le membre qui les a vues le plus récemment.
- Rien n'est révélé avant son heure : ni l'énoncé avant le début de la question, ni la bonne
  réponse, l'explication ou la source avant la fin de sa marge.

### 11.8 Ce que voient les joueurs (D149)

- Pendant une question : l'énoncé, les choix, les points, le temps ; combien ont répondu, jamais
  quoi.
- À la correction : la bonne réponse, mon choix et mon verdict, mes points, l'explication et la
  source s'il y en a, puis le classement du salon.
- Des autres : pseudo, hôte ou non, a répondu ou non, points, bonnes réponses, rang. Rien
  d'autre : ni Elo, ni choix, ni temps.

### 11.9 Le salon et le solo (D139, D150 – D152)

- Points et classements de salon n'ont aucun effet sur l'Elo, le score, les classements,
  l'historique ou la courbe du solo.
- Le serveur note, pour toujours, les questions que chaque compte a vues en salon (dès qu'il en
  reçoit l'énoncé ou la correction). En solo, ces questions sont servies sans effet sur l'Elo
  (§ 8.4) ; elles ne comptent pas comme « déjà servies » pour le tirage du solo.
- Les réponses en salon ne bougent jamais la difficulté des questions (§ 8.6).

---

## 12. Géographie : drapeaux (D166 – D183)

Mode à part, pour apprendre : sans serveur, sans Elo, sans classement, sans chrono (D166). Ces
règles sont appliquées **par l'app**, sur le téléphone ; rien n'est envoyé au serveur, et rien
n'y touche l'Elo, l'historique ou la banque du solo. Partie 1 : les drapeaux.

### 12.1 Pays et données (D167, D168, D171, D176, D177)

- **195 pays** : les 193 membres de l'ONU et les 2 États observateurs (Saint-Siège, Palestine).
  Rien d'autre.
- **5 continents** : les régions M49 de l'ONU, Afrique, Amériques, Asie, Europe, Océanie, dans cet
  ordre. Les cas limites suivent la source, la table M49 de la Division de statistique de l'ONU
  copiée dans le dépôt.
- **Fichier embarqué** `assets/geo/pays.json`, jamais écrit par l'app :

  ```json
  { "version": 1, "extraitLe": "2026-12-06",
    "pays": [ { "code": "MX", "nom": "Mexique", "capitale": "Mexico", "precision": null,
                "region": "ameriques" } ] }
  ```

  `code` : ISO 3166-1 alpha-2 ; `nom` : nom usuel en français ; `region` : `afrique`,
  `ameriques`, `asie`, `europe` ou `oceanie` ; `capitale` et `precision` : texte ou `null`, jamais
  les deux `null` ; `precisionDrapeau` : facultatif, absent pour presque tous les pays, texte
  montré sur une ligne à part sous la capitale à la correction (Afghanistan : « Drapeau des
  talibans, au pouvoir depuis 2021 ») ; `nonRectangulaire` : facultatif, `true` pour un drapeau
  qui n'est pas un rectangle (Népal seul), absent sinon, écrit par le script d'après la
  transparence de l'image (D182) : ce drapeau n'a pas de contour.
- **Drapeaux** : `assets/geo/drapeaux/<code en minuscules>.webp`, un par pays, WebP sans perte
  inscrit dans 960 × 640 px, venu de Wikimedia Commons ; notice des sources dans
  `assets/licences/drapeaux.txt`.
- **Capitale à la correction** (D171) :

  | cas | `capitale` | `precision` | texte |
  |---|---|---|---|
  | une capitale | « Mexico » | `null` | « Capitale : Mexico » |
  | plusieurs, ou une capitale à préciser | la capitale officielle selon la source | « ville fédérale », « ancienne capitale : Malabo »… | « Capitale : Berne (ville fédérale) » |
  | aucune capitale officielle (Nauru) | `null` | « aucune officielle (siège du gouvernement : Yaren) » | « Capitale : aucune officielle (siège du gouvernement : Yaren) » |
  | contestée (Israël, Palestine) | `null` | « statut contesté » | « Capitale : statut contesté » |

  Sans capitale, le texte est « Capitale : » suivi de la précision, telle quelle.

  Les précisions viennent de `geo/corrections.json`, écrit à la main et relu par le mainteneur.

**Le script** `geo/drapeaux.py`, lancé par le mainteneur seul (jamais en CI), écrit ces trois
sorties, qui sont commitées. Il lit Wikidata (code, nom, capitales P36, fichier du drapeau P41),
`geo/m49.csv` (région), `geo/onu.txt` (liste de référence) et `geo/corrections.json`.

- **Choix dans Wikidata** : pour P36 et P41, chaque **déclaration** compte à part (une même valeur
  revient souvent dans d'anciennes déclarations terminées) ; le script écarte le rang déprécié et
  les déclarations qui ont une date de fin, garde les préférées s'il y en a, sinon les normales,
  puis attend une seule valeur. Quand un code ISO désigne plusieurs éléments, il garde le membre
  de l'ONU.
- **Corrections** (`geo/corrections.json`, écrit à la main et relu par le mainteneur) : une entrée
  remplace toujours Wikidata pour son pays. Clés : `nom` ; `capitale` et `precision` ; `wikidata`,
  l'élément à prendre (« Q229 »), pour Chypre (l'État et l'île), les Pays-Bas (le royaume et le
  pays constitutif) et le Danemark (le royaume et le Danemark propre) ; `drapeau`, un fichier de
  Commons (« Flag of Switzerland (Pantone).svg »), dont la licence est vérifiée comme celle des
  autres ; `precisionDrapeau`, recopiée dans `pays.json`.
- **Règle des drapeaux** : le drapeau national qu'on connaît, celui que présente l'article de
  Wikipédia en français « Drapeau de <pays> » ; le rang préféré de Wikidata ne suffit pas
  (pavillon civil, revers, proportions particulières). Si ce fichier a une licence refusée, la
  correction prend le même dessin, aux mêmes proportions, dans un fichier de Commons à licence
  acceptée (Oman : « Flag of Oman 2026.svg », CC0, au lieu de « Flag of Oman.svg », sous
  OGL-om 1.0). Une `precisionDrapeau` dit ce que montre un drapeau contesté ; son texte est
  confirmé par l'article de Wikipédia (Afghanistan : le drapeau des talibans, utilisé depuis la
  prise de Kaboul le 15 août 2021).

Il **échoue**, sans rien écrire, si :

- il n'a pas exactement 195 pays, ou si leurs codes diffèrent de `geo/onu.txt` ;
- un pays n'a pas de région dans `geo/m49.csv`, ou une région hors des 5 ;
- un pays n'a aucune capitale, ou en a plusieurs, sans entrée dans `geo/corrections.json` ;
- un code désigne plusieurs éléments Wikidata, dont aucun ou plusieurs membres de l'ONU, sans clé
  `wikidata` ;
- un drapeau manque, ou sa licence n'est ni domaine public, ni CC0, ni CC BY, ni CC BY-SA.

Il liste ensuite tous les noms et tous les drapeaux corrigés, et toutes les précisions (capitales
et drapeaux), pour relecture.

### 12.2 Maîtrise (D172)

- Chaque drapeau a une **série** : le nombre de bonnes réponses d'affilée.
- Bonne réponse : série + 1. Mauvaise réponse : série à 0.
- **Maîtrisé** : série d'au moins 3. Un drapeau maîtrisé redevient non maîtrisé à sa première
  erreur, en révision comprise, et le compteur du continent baisse.
- Compteurs : maîtrisés du continent sur ses pays (« Europe 32/44 ») ; total sur 195.

### 12.3 Session et tirage (D170, D173)

Une session : 10 drapeaux du continent choisi (chaque continent en a au moins 10).

**Catégories**, pour un continent :

| catégorie | définition | ordre dans la catégorie |
|---|---|---|
| ratés | déjà vus, série à 0 (dernière réponse fausse) | vu le plus récemment d'abord |
| jamais vus | aucune vue | au hasard |
| non maîtrisés | déjà vus, série 1 ou 2 | au hasard |
| maîtrisés | série d'au moins 3 | vu il y a le plus longtemps d'abord |

**Tirage** :

1. Si le continent a au moins un drapeau maîtrisé et au moins un non maîtrisé : une place est
   réservée au premier maîtrisé.
2. Les autres places se remplissent dans l'ordre : ratés, jamais vus, non maîtrisés.
3. S'il en manque, les maîtrisés suivants complètent la session.
4. **Révision** : si tout le continent est maîtrisé, les 10 moins revus (le moins de vues, puis vus
   il y a le plus longtemps).
5. Égalités : au hasard. Les 10 retenus sont ensuite montrés dans un ordre tiré au hasard.

Le hasard passe par une graine, fixée dans les tests.

**Choix** : le bon nom et 3 leurres, tirés au hasard parmi les autres pays du même continent ;
les 4 noms dans un ordre tiré au hasard. Un drapeau ne revient pas dans la même session.

**Réponse** : la série et le nombre de vues du drapeau changent, sa date de dernière vue devient
l'heure de la réponse, et la progression est écrite aussitôt (`donnees.md` § 1). Une session
quittée avant la fin garde donc ses réponses.

**Fin de session** : le score sur 10, les drapeaux passés à « maîtrisé » pendant la session, et
le compteur du continent après la session.
