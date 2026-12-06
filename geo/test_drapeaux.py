"""Tests du choix des valeurs Wikidata de geo/drapeaux.py (spec/regles.md § 12.1).

Depuis la racine du dépôt : python3 -B -m unittest discover -s geo
"""
import itertools
import unittest

import drapeaux

ENTITE = "http://www.wikidata.org/entity/"
RANG = "http://wikiba.se/ontology#"
FICHIER = "http://commons.wikimedia.org/wiki/Special:FilePath/"


def ligne(code, qid, **valeurs):
    """Une ligne de réponse SPARQL, comme `query.wikidata.org` la donne."""
    return {"code": {"value": code}, "pays": {"value": ENTITE + qid}, **{k: {"value": v} for k, v in valeurs.items()}}


def drapeau(n, fichier, rang, fin=None):
    return ligne("FR", "Q142", sd=f"{ENTITE}statement/Q142-d{n}", drapeau=FICHIER + fichier.replace(" ", "%20"),
                 drRang=RANG + rang, **({"drFin": fin} if fin else {}))


def capitale(n, qid, nom, rang, fin=None):
    return ligne("ID", "Q252", sc=f"{ENTITE}statement/Q252-c{n}", cap=ENTITE + qid, capNom=nom,
                 capRang=RANG + rang, **({"capFin": fin} if fin else {}))


class ChoixParDeclaration(unittest.TestCase):
    """Un même fichier ou une même ville peut revenir dans plusieurs déclarations : anciennes,
    terminées, puis actuelle. Le choix ne dépend pas de l'ordre des lignes de la réponse."""

    def test_france_le_drapeau_actuel_quel_que_soit_l_ordre(self):
        lignes = [
            drapeau(1, "Flag of France.svg", "NormalRank", "1814-01-01T00:00:00Z"),
            drapeau(2, "Flag of France.svg", "NormalRank", "1958-10-04T00:00:00Z"),
            drapeau(3, "Flag of France (1976–2020).svg", "NormalRank", "2020-07-13T00:00:00Z"),
            drapeau(4, "Flag of France.svg", "PreferredRank"),
        ]
        for ordre in itertools.permutations(lignes):
            with self.subTest(ordre=[l["sd"]["value"][-2:] for l in ordre]):
                (element,) = drapeaux.lire_wikidata(ordre)["FR"].values()
                self.assertEqual(["Flag of France.svg"], drapeaux.retenues(element["drapeaux"]))

    def test_indonesie_la_capitale_actuelle_quel_que_soit_l_ordre(self):
        lignes = [
            capitale(1, "Q3630", "Jakarta", "NormalRank", "1946-01-04T00:00:00Z"),
            capitale(2, "Q3630", "Jakarta", "PreferredRank"),
            capitale(3, "Q7568", "Yogyakarta", "NormalRank", "1948-12-22T00:00:00Z"),
            capitale(4, "Q7248", "Bukittinggi", "NormalRank", "1950-08-17T00:00:00Z"),
            capitale(5, "Q110601629", "Nusantara", "DeprecatedRank"),
        ]
        for ordre in itertools.permutations(lignes):
            with self.subTest(ordre=[l["sc"]["value"][-2:] for l in ordre]):
                (element,) = drapeaux.lire_wikidata(ordre)["ID"].values()
                self.assertEqual(["Jakarta"], drapeaux.retenues(element["capitales"]))


if __name__ == "__main__":
    unittest.main()
