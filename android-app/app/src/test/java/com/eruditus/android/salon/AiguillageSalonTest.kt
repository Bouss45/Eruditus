package com.eruditus.android.salon

import com.eruditus.android.compte.TexteErreur
import com.eruditus.android.donnees.api.ClientApi
import com.eruditus.android.donnees.api.Resultat
import com.eruditus.android.donnees.api.Route
import com.eruditus.android.donnees.api.Salon
import com.eruditus.android.donnees.api.TransportFactice
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Où va l'app d'après un salon (spec/ecrans.md § 18.2) : l'état est lu **avant** l'étape. Un salon
 * fermé ou expiré garde `etape` = `attente` ; seul `etat` dit qu'il faut retourner à l'Accueil.
 */
class AiguillageSalonTest {

    private val transport = TransportFactice()
    private val api = ClientApi(transport) { "jeton" }

    private fun lire(corps: String): Salon = runBlocking {
        transport.repondre(Route.SalonEtat, 200, SalonsFactices.enveloppe(corps))
        (api.salon(SalonsFactices.ID) as Resultat.Ok).valeur
    }

    private val etapeAttente = """{"nom":"attente","numero":null,"debut":1,"fin":2}"""

    @Test
    fun `ferme - Accueil, bien que l'etape soit attente`() {
        val s = lire(SalonsFactices.salon("ferme", code = null, etape = etapeAttente))
        assertEquals(OuSalon.Accueil(TexteErreur.SalonFerme), AiguillageSalon.ou(s))
    }

    @Test
    fun `expire - Accueil, bien que l'etape soit attente`() {
        val s = lire(SalonsFactices.salon("expire", code = null, etape = etapeAttente))
        assertEquals(OuSalon.Accueil(TexteErreur.SalonExpire), AiguillageSalon.ou(s))
    }

    @Test
    fun `attente - la salle d'attente`() {
        assertEquals(OuSalon.Attente, AiguillageSalon.ou(lire(SalonsFactices.salon("attente", etape = etapeAttente))))
    }

    @Test
    fun `demarre et fini - le salon en direct, qui suit l'etape`() {
        val d = SalonsFactices.DEMARRE_LE
        val enCours = lire(SalonsFactices.demarre(d + 5_000, SalonsFactices.etape("question", 1, d + 3_000, d + 23_000)))
        assertEquals(OuSalon.Direct, AiguillageSalon.ou(enCours))
        val fini = lire(SalonsFactices.salon("fini", code = null, demarreLe = d, etape = SalonsFactices.etape("fin", null, d + 35_000, null)))
        assertEquals(OuSalon.Direct, AiguillageSalon.ou(fini))
    }

    @Test
    fun `l'etat l'emporte sur l'etape - un salon ferme dont l'etape dirait question reste ferme`() {
        val d = SalonsFactices.DEMARRE_LE
        val s = lire(SalonsFactices.salon("ferme", code = null, demarreLe = d, etape = SalonsFactices.etape("question", 1, d, d + 20_000)))
        assertEquals(OuSalon.Accueil(TexteErreur.SalonFerme), AiguillageSalon.ou(s))
    }
}
