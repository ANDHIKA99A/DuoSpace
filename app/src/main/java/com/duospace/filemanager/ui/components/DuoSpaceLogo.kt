package com.duospace.filemanager.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Same geometry as res/drawable/ic_launcher_foreground.xml (108-unit viewport), so the mark in
// the app matches the launcher icon and the launch animation's last frame.
private const val SOURCE =
    "M35.5,33h12a3.5,3.5 0 0 1 3.5,3.5v35a3.5,3.5 0 0 1 -3.5,3.5h-12a3.5,3.5 0 0 1 -3.5,-3.5v-35a3.5,3.5 0 0 1 3.5,-3.5z " +
        "M34.5,29.5h6a2.5,2.5 0 0 1 2.5,2.5v5a2.5,2.5 0 0 1 -2.5,2.5h-6a2.5,2.5 0 0 1 -2.5,-2.5v-5a2.5,2.5 0 0 1 2.5,-2.5z"
private const val DESTINATION =
    "M60.5,33h12a3.5,3.5 0 0 1 3.5,3.5v35a3.5,3.5 0 0 1 -3.5,3.5h-12a3.5,3.5 0 0 1 -3.5,-3.5v-35a3.5,3.5 0 0 1 3.5,-3.5z " +
        "M67.5,29.5h6a2.5,2.5 0 0 1 2.5,2.5v5a2.5,2.5 0 0 1 -2.5,2.5h-6a2.5,2.5 0 0 1 -2.5,-2.5v-5a2.5,2.5 0 0 1 2.5,-2.5z"
private const val DOCUMENT =
    "M48.5,45h8l4.5,4.5v12a1.5,1.5 0 0 1 -1.5,1.5h-11a1.5,1.5 0 0 1 -1.5,-1.5v-15a1.5,1.5 0 0 1 1.5,-1.5z"
private const val FOLD = "M56.5,45v3a1.5,1.5 0 0 0 1.5,1.5h3z"

// The mark occupies x 32..76, y 29.5..75 of the viewport; this square frames it.
private const val FRAME_X = 30f
private const val FRAME_Y = 28.25f
private const val FRAME = 48f

/**
 * Source folder (amber), destination folder (cyan) and a document crossing between them.
 * [cutout] must be the colour behind the logo: it draws the gap that frees the document.
 */
@Composable
fun DuoSpaceLogo(
    size: Dp = 28.dp,
    modifier: Modifier = Modifier,
    cutout: Color = MaterialTheme.colorScheme.background,
) {
    val source = MaterialTheme.colorScheme.primary
    val destination = MaterialTheme.colorScheme.secondary
    val paper = MaterialTheme.colorScheme.onSurface
    val fold = MaterialTheme.colorScheme.onSurfaceVariant
    val paths = remember {
        listOf(SOURCE, DESTINATION, DOCUMENT, FOLD).map { PathParser().parsePathString(it).toPath() }
    }
    Canvas(modifier.size(size)) {
        val k = this.size.minDimension / FRAME
        scale(k, k, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            translate(-FRAME_X, -FRAME_Y) {
                drawPath(paths[0], source)
                drawPath(paths[1], destination)
                drawPath(paths[2], cutout, style = Stroke(width = 3f, join = StrokeJoin.Round))
                drawPath(paths[2], paper)
                drawPath(paths[3], fold)
            }
        }
    }
}
