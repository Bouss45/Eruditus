package com.eruditus.android.ui.designsystem.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.eruditus.android.ui.designsystem.theme.Eruditus
import kotlin.math.min
import kotlin.math.roundToInt

/** Hauteur du `Drapeau` au repos (DESIGN.md § 7, maquette Geo-Drapeau). */
val HAUTEUR_DRAPEAU: Dp = 192.dp

/** Hauteur minimale du `Drapeau`, à 200 % (D178, D183) : l'image n'a plus que 62 de haut. */
val HAUTEUR_DRAPEAU_MIN: Dp = 96.dp

/**
 * `Drapeau` (DESIGN.md § 7, D179, D182) : le drapeau [code] de `assets/geo/drapeaux/`, ajusté sans
 * déformation et centré, dans une boîte `surface`, rayon 20, marge 16, de [hauteur] (192 au repos,
 * 96 au moins). Le contour 1 `separateur` suit le bord de l'image, à l'extérieur, pour qu'un
 * drapeau blanc se voie sur `surface` blanche (Japon en clair) ; aucun pour un drapeau
 * [nonRectangulaire] (Népal). TalkBack : une image, [description].
 */
@Composable
fun Drapeau(
    code: String,
    description: String,
    modifier: Modifier = Modifier,
    hauteur: Dp = HAUTEUR_DRAPEAU,
    nonRectangulaire: Boolean = false,
) {
    val c = Eruditus.couleurs
    val trait = Eruditus.tailles.contour
    val assets = LocalContext.current.assets
    // shortcut: décodé sur le fil principal (un WebP de 960 × 640, une fois par drapeau) ; à passer
    // en arrière-plan si le téléphone montre une saccade à l'arrivée d'une question.
    val image = remember(code) {
        assets.open("geo/drapeaux/${code.lowercase()}.webp").use { BitmapFactory.decodeStream(it) }.asImageBitmap()
    }
    Box(
        modifier
            .fillMaxWidth()
            .height(hauteur)
            .background(c.surface, Eruditus.rayons.groupe)
            .padding(Eruditus.espacements.groupe)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Image
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val echelle = min(size.width / image.width, size.height / image.height)
            val taille = IntSize((image.width * echelle).roundToInt(), (image.height * echelle).roundToInt())
            val coin = IntOffset((size.width.roundToInt() - taille.width) / 2, (size.height.roundToInt() - taille.height) / 2)
            drawImage(image, dstOffset = coin, dstSize = taille, filterQuality = FilterQuality.High)
            if (!nonRectangulaire) {
                val e = trait.toPx()
                drawRect(
                    c.separateur,
                    topLeft = Offset(coin.x - e / 2, coin.y - e / 2),
                    size = Size(taille.width + e, taille.height + e),
                    style = Stroke(e),
                )
            }
        }
    }
}
