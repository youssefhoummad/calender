package com.temzit.calender.shots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.skia.EncodedImageFormat
import java.io.File

/**
 * Her icon: a square, a red band across the top taking a quarter of the height with «شتنبر»
 * in white Noto Naskh Arabic Bold, and «26» in black on the white below.
 *
 * Adaptive icons are drawn on a 108dp canvas whose visible square is the central 72dp, so the
 * band sits at the top of that visible square and every glyph stays inside the safe zone.
 */
enum class IconLayer { Background, Foreground, Both }

private val IconRed = Color(0xFFFF3B30)
private val IconInk = Color(0xFF1C1C1E)

fun naskhBold(): FontFamily =
    FontFamily(Font(resource = "fonts/noto_naskh_arabic_bold.ttf", weight = FontWeight.Bold))

/**
 * The band is a third of the icon height rather than a quarter, at her request. Everything
 * else about the design is unchanged: the band is full width, «شتنبر» keeps air above and
 * below it inside the band, and «26» is centred in what is left.
 */
const val BAND_FRACTION = 0.34f

@Composable
fun IconArt(canvasDp: Float, visibleDp: Float, layer: IconLayer, naskh: FontFamily = naskhBold()) {
    val offset = ((canvasDp - visibleDp) / 2f).dp
    val bandHeight = (visibleDp * BAND_FRACTION).dp

    Box(Modifier.fillMaxSize()) {
        if (layer != IconLayer.Foreground) {
            Box(Modifier.fillMaxSize().background(Color.White))
            Box(Modifier.fillMaxWidth().height(bandHeight).offset(y = offset).background(IconRed))
        }
        if (layer != IconLayer.Background) {
            Box(
                Modifier.fillMaxWidth().height(bandHeight).offset(y = offset),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "شتنبر",
                    style = TextStyle(
                        fontFamily = naskh,
                        fontWeight = FontWeight.Bold,
                        fontSize = (visibleDp * 0.155f).sp,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    ),
                )
            }
            Box(
                Modifier.fillMaxWidth().height((visibleDp * (1f - BAND_FRACTION)).dp).offset(y = offset + bandHeight),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "26",
                    style = TextStyle(
                        fontFamily = naskh,
                        fontWeight = FontWeight.Bold,
                        fontSize = (visibleDp * 0.38f).sp,
                        color = IconInk,
                        textAlign = TextAlign.Center,
                    ),
                )
            }
        }
    }
}

enum class Mask { Square, Round, Squircle }

/** Renders the icon at an exact pixel size; density is derived from the canvas size. */
fun renderIcon(
    file: File,
    sizePx: Int,
    canvasDp: Float,
    visibleDp: Float,
    layer: IconLayer,
    mask: Mask = Mask.Square,
) {
    val density = sizePx / canvasDp
    val scene = ImageComposeScene(width = sizePx, height = sizePx, density = Density(density)) {
        val shape = when (mask) {
            Mask.Square -> RoundedCornerShape(0.dp)
            Mask.Round -> CircleShape
            Mask.Squircle -> RoundedCornerShape(28.dp)
        }
        Box(Modifier.fillMaxSize().clip(shape)) {
            IconArt(canvasDp = canvasDp, visibleDp = visibleDp, layer = layer)
        }
    }
    val image = scene.render()
    file.parentFile.mkdirs()
    file.writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
    scene.close()
}

fun renderIconSet(root: File, previewDir: File) {
    val densities = mapOf("mdpi" to 1f, "hdpi" to 1.5f, "xhdpi" to 2f, "xxhdpi" to 3f, "xxxhdpi" to 4f)
    for ((name, scale) in densities) {
        val adaptivePx = (108 * scale).toInt()
        val legacyPx = (48 * scale).toInt()
        val dir = File(root, "mipmap-$name")
        renderIcon(File(dir, "ic_launcher_background.png"), adaptivePx, 108f, 72f, IconLayer.Background)
        renderIcon(File(dir, "ic_launcher_foreground.png"), adaptivePx, 108f, 72f, IconLayer.Foreground)
        renderIcon(File(dir, "ic_launcher.png"), legacyPx, 48f, 48f, IconLayer.Both, Mask.Square)
        renderIcon(File(dir, "ic_launcher_round.png"), legacyPx, 48f, 48f, IconLayer.Both, Mask.Round)
    }
    // Previews render the 72dp visible square, which is what a launcher shows.
    renderIcon(File(previewDir, "icon-square-512.png"), 512, 72f, 72f, IconLayer.Both, Mask.Square)
    renderIcon(File(previewDir, "icon-round-512.png"), 512, 72f, 72f, IconLayer.Both, Mask.Round)
    renderIcon(File(previewDir, "icon-squircle-512.png"), 512, 72f, 72f, IconLayer.Both, Mask.Squircle)
    renderIcon(File(previewDir, "icon-square-192.png"), 192, 72f, 72f, IconLayer.Both, Mask.Square)
    renderIcon(File(previewDir, "icon-round-192.png"), 192, 72f, 72f, IconLayer.Both, Mask.Round)
    println("icons written to ${root.absolutePath} and ${previewDir.absolutePath}")
}
