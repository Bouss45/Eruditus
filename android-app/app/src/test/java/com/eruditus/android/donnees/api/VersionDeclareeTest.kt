package com.eruditus.android.donnees.api

import org.junit.Assert.assertEquals
import org.junit.Test

/** Version déclarée au serveur (D162, D164). */
class VersionDeclareeTest {
    @Test
    fun `avec un numero, le versionCode`() {
        assertEquals(1015, VersionDeclaree.de(versionCode = 1015, numeroFourni = true))
    }

    @Test
    fun `sans numero, un build local n'est jamais en retard sur le serveur`() {
        assertEquals(999_999_999, VersionDeclaree.de(versionCode = 1000, numeroFourni = false))
    }

    @Test
    fun `l'en-tete de GitHub ne porte pas la version`() {
        assertEquals(false, com.eruditus.android.misesajour.SourceGitHub.ENTETES.keys.any { it.equals("X-Eruditus-Version", ignoreCase = true) })
    }
}
