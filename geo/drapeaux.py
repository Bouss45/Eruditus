#!/usr/bin/env python3
"""Génère les données du mode Géographie (SPEC D166 – D181, spec/regles.md § 12.1).

Lit geo/onu.txt (les 195 codes), geo/m49.csv (régions), geo/corrections.json (noms, capitales,
précisions écrits à la main ; « wikidata » choisit l'élément quand un code en désigne plusieurs ;
« drapeau » force un fichier de Commons, dont la licence est vérifiée comme les autres ;
« precisionDrapeau » ajoute une ligne sous la capitale à la correction),
Wikidata (nom, capitales, drapeau P41) et Commons (licence et fichier de chaque drapeau). Écrit,
seulement si tout est bon :
  android-app/app/src/main/assets/geo/pays.json
  android-app/app/src/main/assets/geo/drapeaux/<code>.webp   (WebP sans perte, dans 960 × 640)
  android-app/app/src/main/assets/licences/drapeaux.txt      (notice des sources)
puis liste les noms corrigés, les précisions, les licences autres que le domaine public et le
poids des WebP, pour relecture.

Lancé par le mainteneur seul, jamais en CI. Python 3 (bibliothèque standard), rsvg-convert et
ImageMagick (magick). Les réponses du réseau sont gardées dans geo/.cache/ (hors commit) : un
second lancement ne refait aucune requête. Supprimer ce dossier pour repartir de données fraîches ;
la date d'extraction est celle de la réponse de Wikidata gardée.
"""
import csv
import datetime
import hashlib
import html
import http.client
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

GEO = Path(__file__).resolve().parent
ASSETS = GEO.parent / "android-app/app/src/main/assets"
CACHE = GEO / ".cache"

# Politique de Wikimedia : le projet et un contact, ici le dépôt public ; rien d'autre (SPEC D36).
UA = "Eruditus-geo/1.0 (https://github.com/Bouss45/Eruditus) Python-urllib"
PAUSE = 1.0  # secondes entre deux requêtes
ESSAIS = 6
REGIONS = {"002": "afrique", "019": "ameriques", "142": "asie", "150": "europe", "009": "oceanie"}
LARGEUR, HAUTEUR = 960, 640
# Part de pixels transparents au-delà de laquelle un drapeau est non rectangulaire (D182).
SEUIL_TRANSPARENCE = 0.05

SPARQL = """
SELECT ?code ?pays ?nom ?nomMul ?membre ?sc ?cap ?capNom ?capNomMul ?capRang ?capFin ?sd ?drapeau ?drRang ?drFin WHERE {
  VALUES ?code { %s }
  ?pays wdt:P297 ?code .
  OPTIONAL { ?pays rdfs:label ?nom FILTER(LANG(?nom) = "fr") }
  OPTIONAL { ?pays rdfs:label ?nomMul FILTER(LANG(?nomMul) = "mul") }
  OPTIONAL { ?pays wdt:P463 wd:Q1065 . BIND(true AS ?membre) }
  OPTIONAL { ?pays p:P36 ?sc . ?sc ps:P36 ?cap ; wikibase:rank ?capRang .
             OPTIONAL { ?sc pq:P582 ?capFin }
             OPTIONAL { ?cap rdfs:label ?capNom FILTER(LANG(?capNom) = "fr") }
             OPTIONAL { ?cap rdfs:label ?capNomMul FILTER(LANG(?capNomMul) = "mul") } }
  OPTIONAL { ?pays p:P41 ?sd . ?sd ps:P41 ?drapeau ; wikibase:rank ?drRang .
             OPTIONAL { ?sd pq:P582 ?drFin } }
}
"""


class Echec(Exception):
    pass


def cache_de(url, donnees=None):
    return CACHE / hashlib.sha256(f"{url}\n{donnees or ''}".encode()).hexdigest()


def telecharger(url, donnees=None, accept="*/*"):
    """Corps de la réponse, depuis le cache s'il y est ; sinon requête polie, avec reprises."""
    cache = cache_de(url, donnees)
    if cache.exists():
        return cache.read_bytes()
    for essai in range(ESSAIS):
        requete = urllib.request.Request(
            url, data=donnees.encode() if donnees else None, headers={"User-Agent": UA, "Accept": accept}
        )
        try:
            with urllib.request.urlopen(requete, timeout=120) as reponse:
                corps = reponse.read()
            break
        except urllib.error.HTTPError as e:
            if e.code not in (429, 500, 502, 503, 504):
                raise Echec(f"{url} : HTTP {e.code}") from e
            raison, demande = f"HTTP {e.code}", e.headers.get("Retry-After", "")
        except (urllib.error.URLError, TimeoutError, http.client.IncompleteRead) as e:
            raison, demande = str(e), ""
        attente = max(int(demande) if demande.isdigit() else 0, min(15 * 2**essai, 300))
        print(f"  refus ({raison}), nouvel essai dans {attente} s", file=sys.stderr)
        time.sleep(attente)
    else:
        raise Echec(f"{url} : toujours refusé après {ESSAIS} essais")
    time.sleep(PAUSE)
    CACHE.mkdir(exist_ok=True)
    provisoire = cache.with_suffix(".tmp")
    provisoire.write_bytes(corps)
    os.replace(provisoire, cache)
    return corps


def lignes_sans_commentaire(chemin):
    return [l for l in chemin.read_text(encoding="utf-8").splitlines() if l.strip() and not l.startswith("#")]


def commentaires(chemin):
    return [l[1:].strip() for l in chemin.read_text(encoding="utf-8").splitlines() if l.startswith("#")]


def meilleures(declarations):
    """Valeurs retenues comme `wdt:` : hors rang déprécié et hors date de fin, les préférées s'il y en a."""
    vivantes = {k: v for k, v in declarations.items() if v["rang"] != "DeprecatedRank" and not v["fin"]}
    preferees = {k: v for k, v in vivantes.items() if v["rang"] == "PreferredRank"}
    return preferees or vivantes


def retenues(declarations):
    """Valeurs distinctes retenues par `meilleures`, triées : un seul élément attendu."""
    return sorted({d["valeur"] for d in meilleures(declarations).values()}, key=str)


def lire_wikidata(bindings):
    """Réponse SPARQL → code → qid → élément (nom, membre de l'ONU, déclarations P36 et P41)."""
    elements = {}
    for r in bindings:
        v = lambda cle: r[cle]["value"] if cle in r else None
        qid = v("pays").rsplit("/", 1)[1]
        e = elements.setdefault(v("code"), {}).setdefault(
            qid, {"nom": v("nom") or v("nomMul"), "membre": False, "capitales": {}, "drapeaux": {}})
        e["membre"] |= v("membre") is not None
        # Une clé par déclaration : une même valeur revient dans des déclarations anciennes, terminées.
        if v("cap"):
            e["capitales"][v("sc")] = {"rang": v("capRang").rsplit("#", 1)[1], "fin": v("capFin"),
                                        "valeur": v("capNom") or v("capNomMul")}
        if v("drapeau"):
            fichier = urllib.parse.unquote(v("drapeau").rsplit("/", 1)[1])
            e["drapeaux"][v("sd")] = {"rang": v("drRang").rsplit("#", 1)[1], "fin": v("drFin"), "valeur": fichier}
    return elements


def licence(meta):
    """Nom de la licence affiché dans la notice, ou None si elle n'est pas acceptée (D177)."""
    cle = meta.get("License", {}).get("value", "").lower()
    court = meta.get("LicenseShortName", {}).get("value", "").strip()
    if cle.startswith("pd") or court.lower().startswith("public domain"):
        return "domaine public"
    if cle == "cc0":
        return "CC0"
    if re.fullmatch(r"cc-by(-sa)?-\d(\.\d)?(-[a-z]+)?", cle):
        return court or cle.upper()
    return None


def texte_brut(fragment):
    return " ".join(html.unescape(re.sub(r"<[^>]+>", " ", fragment or "")).split())


def convertir(source, nom_fichier, sortie, dossier):
    png = dossier / "rendu.png"
    if nom_fichier.lower().endswith(".svg"):
        commande = ["rsvg-convert", "-a", "-w", str(LARGEUR), "-h", str(HAUTEUR), "-f", "png", "-o", str(png), str(source)]
        subprocess.run(commande, check=True, capture_output=True)
        source = png
    # -resize garantit l'inscription dans 960 × 640 ; -strip garde le format sans perte simple (VP8L).
    commande = ["magick", str(source), "-resize", f"{LARGEUR}x{HAUTEUR}", "-strip",
                "-define", "webp:lossless=true", str(sortie)]
    subprocess.run(commande, check=True, capture_output=True)
    entete = sortie.read_bytes()[:16]
    if entete[:4] != b"RIFF" or entete[8:16] != b"WEBPVP8L":
        raise Echec(f"{sortie.name} : pas un WebP sans perte simple")


def non_rectangulaire(webp):
    """Vrai si plus de 5 % des pixels sont transparents (Népal) : les bords adoucis des drapeaux
    rectangulaires en ont moins de 1 % (D182)."""
    commande = ["magick", str(webp), "-alpha", "extract", "-threshold", "50%", "-format", "%[fx:1-mean]", "info:"]
    return float(subprocess.run(commande, check=True, capture_output=True, text=True).stdout) > SEUIL_TRANSPARENCE


def main():
    for outil in ("rsvg-convert", "magick"):
        if not shutil.which(outil):
            raise Echec(f"{outil} introuvable")
    erreurs = []

    onu = [l.split()[0] for l in lignes_sans_commentaire(GEO / "onu.txt")]
    if len(onu) != 195 or len(set(onu)) != 195:
        raise Echec(f"geo/onu.txt : {len(set(onu))} codes distincts sur {len(onu)}, 195 attendus")
    m49 = {r["ISO-alpha2 Code"]: r["Region Code"]
           for r in csv.DictReader(lignes_sans_commentaire(GEO / "m49.csv"), delimiter=";")}
    corrections = json.loads((GEO / "corrections.json").read_text(encoding="utf-8"))
    for code in sorted(set(corrections) - set(onu)):
        erreurs.append(f"{code} : correction pour un code absent de geo/onu.txt")

    # Wikidata : une seule requête SPARQL pour les 195 pays.
    print("Wikidata…")
    requete = ("https://query.wikidata.org/sparql",
               urllib.parse.urlencode({"query": SPARQL % " ".join(f'"{c}"' for c in onu)}))
    corps = telecharger(*requete, accept="application/sparql-results+json")
    extrait_le = datetime.datetime.fromtimestamp(cache_de(*requete).stat().st_mtime, datetime.UTC).date().isoformat()

    elements = lire_wikidata(json.loads(corps)["results"]["bindings"])

    pays, fichiers, wikidata_noms, wikidata_drapeaux = [], {}, {}, {}
    for code in onu:
        corr = corrections.get(code, {})
        candidats = elements.get(code, {})
        if "wikidata" in corr:
            candidats = {q: e for q, e in candidats.items() if q == corr["wikidata"]}
        elif len(candidats) > 1:
            candidats = {q: e for q, e in candidats.items() if e["membre"]} or candidats
        if len(candidats) != 1:
            erreurs.append(f"{code} : {len(candidats)} éléments Wikidata ({', '.join(elements.get(code, {})) or 'aucun'}),"
                           " choisir avec « wikidata » dans geo/corrections.json")
            continue
        (qid, e), = candidats.items()
        wikidata_noms[code] = e["nom"]
        nom = corr.get("nom", e["nom"])
        if not nom:
            erreurs.append(f"{code} ({qid}) : pas de nom en français")

        if "capitale" in corr:
            capitale, precision = corr["capitale"], corr.get("precision")
        elif "precision" in corr:
            erreurs.append(f"{code} : « precision » sans « capitale » dans geo/corrections.json")
            continue
        else:
            caps = retenues(e["capitales"])
            if len(caps) != 1:
                erreurs.append(f"{code} ({nom}) : {len(caps)} capitales ({', '.join(map(str, caps))}), "
                               "sans entrée dans geo/corrections.json")
                continue
            capitale, precision = caps[0], None
            if not capitale:
                erreurs.append(f"{code} ({nom}) : capitale sans nom en français")
        if capitale is None and precision is None:
            erreurs.append(f"{code} ({nom}) : ni capitale ni précision")

        wikidata_drapeaux[code] = retenues(e["drapeaux"])
        drapeaux = [corr["drapeau"]] if "drapeau" in corr else wikidata_drapeaux[code]
        if len(drapeaux) != 1:
            erreurs.append(f"{code} ({nom}) : {len(drapeaux)} drapeaux retenus ({', '.join(drapeaux)})")
            continue
        fichiers[code] = drapeaux[0]

        region = REGIONS.get(m49.get(code, ""))
        if not region:
            erreurs.append(f"{code} ({nom}) : pas de région M49 parmi les 5 (« {m49.get(code)} »)")
        pays.append({"code": code, "nom": nom, "capitale": capitale, "precision": precision, "region": region,
                     **({"precisionDrapeau": corr["precisionDrapeau"]} if "precisionDrapeau" in corr else {})})
    if erreurs:
        raise Echec("\n".join(erreurs))

    # Commons : licence et adresse de chaque fichier, par lots de 50.
    print("Commons…")
    infos = {}
    titres = sorted({f"File:{f}" for f in fichiers.values()})
    for i in range(0, len(titres), 50):
        parametres = {"action": "query", "prop": "imageinfo", "iiprop": "url|extmetadata",
                      "iiextmetadatafilter": "License|LicenseShortName|Artist", "titles": "|".join(titres[i:i + 50]),
                      "format": "json", "formatversion": "2"}
        reponse = json.loads(telecharger("https://commons.wikimedia.org/w/api.php?" + urllib.parse.urlencode(parametres)))
        normalises = {n["to"]: n["from"] for n in reponse["query"].get("normalized", [])}
        for page in reponse["query"]["pages"]:
            infos[normalises.get(page["title"], page["title"])] = page
    for p in pays:
        page = infos.get(f"File:{fichiers[p['code']]}", {})
        if page.get("missing") or not page.get("imageinfo"):
            erreurs.append(f"{p['code']} ({p['nom']}) : drapeau manquant sur Commons ({fichiers[p['code']]})")
            continue
        p["_info"] = page["imageinfo"][0]
        p["_licence"] = licence(p["_info"].get("extmetadata", {}))
        if not p["_licence"]:
            meta = p["_info"].get("extmetadata", {})
            erreurs.append(f"{p['code']} ({p['nom']}) : licence refusée "
                           f"({meta.get('LicenseShortName', {}).get('value', 'inconnue')}), {fichiers[p['code']]}")
    if erreurs:
        raise Echec("\n".join(erreurs))

    # Drapeaux : téléchargés (cache), convertis dans un dossier provisoire.
    CACHE.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=CACHE) as provisoire:
        provisoire = Path(provisoire)
        sortie = provisoire / "drapeaux"
        sortie.mkdir()
        for n, p in enumerate(pays, 1):
            print(f"Drapeaux {n}/195 : {p['code']}", end="\r")
            source = provisoire / "source"
            source.write_bytes(telecharger(p["_info"]["url"]))
            try:
                convertir(source, fichiers[p["code"]], sortie / f"{p['code'].lower()}.webp", provisoire)
                if non_rectangulaire(sortie / f"{p['code'].lower()}.webp"):
                    p["nonRectangulaire"] = True
            except subprocess.CalledProcessError as e:
                raise Echec(f"{p['code']} : conversion refusée : {e.stderr.decode(errors='replace')}") from e
        print()

        # Tout est bon : écriture des trois sorties.
        notice = ["Drapeaux embarqués dans Eruditus (assets/geo/drapeaux/), venus de Wikimedia Commons,",
                  f"convertis en WebP sans perte, inscrits dans {LARGEUR} × {HAUTEUR} px :", ""]
        for p in sorted(pays, key=lambda p: p["code"]):
            info = p["_info"]
            auteur = texte_brut(info.get("extmetadata", {}).get("Artist", {}).get("value")) or "non indiqué"
            notice += [f"- {p['nom']} ({p['code'].lower()}.webp) : File:{fichiers[p['code']]}", f"  auteur : {auteur}",
                       f"  licence : {p['_licence']}", f"  {info['descriptionurl']}", "  converti en WebP.", ""]
        notice += ["Pays, noms usuels, capitales et fichiers des drapeaux : Wikidata (CC0),",
                   f"https://www.wikidata.org, extraits le {extrait_le} ; quelques noms et capitales corrigés à la main.",
                   "", "Continents : table M49 de la Division de statistique de l'ONU.",
                   *commentaires(GEO / "m49.csv"), ""]
        lignes = [json.dumps({k: p[k] for k in ("code", "nom", "capitale", "precision", "region", "precisionDrapeau", "nonRectangulaire") if k in p},
                             ensure_ascii=False)
                  for p in sorted(pays, key=lambda p: p["code"])]
        contenu = (f'{{\n  "version": 1,\n  "extraitLe": "{extrait_le}",\n  "pays": [\n    '
                   + ",\n    ".join(lignes) + "\n  ]\n}\n")

        (ASSETS / "geo").mkdir(parents=True, exist_ok=True)
        cible = ASSETS / "geo/drapeaux"
        if cible.exists():
            shutil.rmtree(cible)
        shutil.move(sortie, cible)
        for chemin, texte in ((ASSETS / "geo/pays.json", contenu), (ASSETS / "licences/drapeaux.txt", "\n".join(notice))):
            chemin.with_suffix(".tmp").write_text(texte, encoding="utf-8")
            os.replace(chemin.with_suffix(".tmp"), chemin)

    # Relecture.
    print(f"\nÉcrit : 195 pays, extraits de Wikidata le {extrait_le}.")
    print("\nNoms corrigés (Wikidata → corrigé) :")
    for p in pays:
        if "nom" in corrections.get(p["code"], {}):
            print(f"  {p['code']} : {wikidata_noms[p['code']]} → {p['nom']}")
    print("\nDrapeaux corrigés (Wikidata → corrigé) :")
    for p in pays:
        if "drapeau" in corrections.get(p["code"], {}):
            print(f"  {p['code']} : {', '.join(wikidata_drapeaux[p['code']]) or 'aucun'} → {fichiers[p['code']]}")
    print("\nCapitales et précisions :")
    for p in pays:
        if p["precision"] is not None or "capitale" in corrections.get(p["code"], {}):
            print(f"  {p['code']} {p['nom']} : Capitale : "
                  + (f"{p['capitale']} ({p['precision']})" if p["capitale"] and p["precision"]
                     else p["capitale"] or p["precision"]))
    print("\nPrécisions de drapeau :")
    for p in pays:
        if "precisionDrapeau" in p:
            print(f"  {p['code']} {p['nom']} : {p['precisionDrapeau']}")
    print("\nDrapeaux non rectangulaires, sans contour :")
    for p in pays:
        if p.get("nonRectangulaire"):
            print(f"  {p['code']} {p['nom']}")
    print("\nLicences autres que le domaine public :")
    for p in pays:
        if p["_licence"] != "domaine public":
            print(f"  {p['code']} {p['nom']} : {p['_licence']}, {fichiers[p['code']]}")
    poids = sum(f.stat().st_size for f in cible.iterdir())
    print(f"\nPoids des WebP : {poids / 1e6:.2f} Mo ({poids} octets).")


if __name__ == "__main__":
    try:
        main()
    except Echec as e:
        sys.exit(f"Échec, rien n'est écrit :\n{e}")
