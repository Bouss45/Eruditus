package com.eruditus.android.salon

/**
 * Les réponses de `/salons` du serveur (spec/serveur.md § 5.7), en JSON, pour les tests : salon de
 * 2 joueurs sur 1 question de 20 s (premier sujet, D160). Les heures sont en ms depuis l'epoch du
 * serveur ; [DEMARRE_LE] fixe l'horaire (annonce 3 s, question 20 s, marge 2 s, correction 10 s).
 */
object SalonsFactices {
    const val ID = "s4l0n00000abcde"
    const val DEMARRE_LE = 1_800_000_000_000L

    const val ANNONCE = 3_000L
    const val QUESTION = 20_000L
    const val MARGE = 2_000L
    const val CORRECTION = 10_000L

    fun joueur(pseudo: String, hote: Boolean = false, moi: Boolean = false, parti: Boolean = false, repondu: Boolean? = null) =
        """{"pseudo":"$pseudo","hote":$hote,"moi":$moi,"parti":$parti,"repondu":$repondu}"""

    fun place(rang: Int, pseudo: String, points: Int, bonnes: Int = points, moi: Boolean = false, parti: Boolean = false) =
        """{"rang":$rang,"pseudo":"$pseudo","points":$points,"bonnes":$bonnes,"moi":$moi,"parti":$parti}"""

    val JOUEURS = listOf(joueur("Hibou_42", hote = true, moi = true), joueur("Hypatie"))

    /** L'objet `salon` ; [extra] : des champs en plus, que l'app ignore (D22). */
    fun salon(
        etat: String = "attente",
        code: String? = "K7M4QX",
        estHote: Boolean = true,
        joueursMax: Int = 2,
        nombreQuestions: Int = 1,
        demarreLe: Long? = null,
        etape: String = """{"nom":"attente","numero":null,"debut":1799999999000,"fin":1800001800000}""",
        maintenant: Long = DEMARRE_LE - 1_000,
        joueurs: List<String> = JOUEURS,
        classement: List<String> = emptyList(),
        extra: String = "",
    ) = """{"id":"$ID","etat":"$etat","code":${code?.let { "\"$it\"" }},"hote":"Hibou_42","estHote":$estHote,""" +
        """"joueursMax":$joueursMax,"nombreQuestions":$nombreQuestions,""" +
        """"horaire":{"demarreLe":$demarreLe,"annonceMs":$ANNONCE,"questionMs":$QUESTION,"margeMs":$MARGE,"correctionMs":$CORRECTION},""" +
        """"etape":$etape,"maintenant":$maintenant,"joueurs":[${joueurs.joinToString(",")}],"classement":[${classement.joinToString(",")}]$extra}"""

    fun etape(nom: String, numero: Int?, debut: Long?, fin: Long?) = """{"nom":"$nom","numero":$numero,"debut":$debut,"fin":$fin}"""

    /** Un salon démarré à [DEMARRE_LE], vu à l'heure [maintenant] du serveur (l'étape est celle du serveur). */
    fun demarre(maintenant: Long, etape: String, classement: List<String> = emptyList(), joueurs: List<String> = JOUEURS) =
        salon("demarre", code = null, demarreLe = DEMARRE_LE, etape = etape, maintenant = maintenant, classement = classement, joueurs = joueurs)

    fun enveloppe(salon: String) = """{"salon":$salon}"""

    /** `question` de `POST /salons/{id}/question` : début, `fin` du chrono (20 s) ; 3 points. */
    fun question(numero: Int = 1, debut: Long = DEMARRE_LE + ANNONCE, maintenant: Long = debut + 100, extra: String = "") =
        """{"question":{"numero":$numero,"total":1,"enonce":"Qui a peint La Joconde ?","choix":["Léonard","Michel-Ange","Raphaël","Botticelli"],""" +
            """"points":3,"debut":$debut,"fin":${debut + QUESTION},"maintenant":$maintenant$extra}}"""

    /** `enonce` et `choixTextes` d'une correction : ceux de [question] (D149) ; `""` pour un ancien serveur (D22). */
    const val TEXTES = """"enonce":"Qui a peint La Joconde ?","choixTextes":["Léonard","Michel-Ange","Raphaël","Botticelli"],"""

    fun correction(numero: Int = 1, choix: Int? = 0, correcte: Boolean = true, points: Int = 3, bonne: Int = 0, salon: String = demarre(0, etape("correction", 1, 0, 0)), textes: String = TEXTES) =
        """{"correction":{"numero":$numero,$textes"choix":$choix,"correcte":$correcte,"points":$points,"bonneReponse":$bonne,""" +
            """"explication":"Léonard de Vinci, vers 1503.","source":null},"salon":$salon}"""
}
