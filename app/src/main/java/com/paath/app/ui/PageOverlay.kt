package com.paath.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.paath.app.CapturedPage
import com.paath.app.align.WordStatus
import kotlin.math.min

val ReadColor = Color(0xFF2E9E4F)
val MisreadColor = Color(0xFFD93A3A)
val SkippedColor = Color(0xFF8A8A8A)
private val NextWordColor = Color(0xFFF2A900)
private const val FILL_ALPHA = 0.38f

/**
 * The photographed page with every word box coloured by how it was read.
 * While listening, the next expected word gets an amber outline.
 */
@Composable
fun PageOverlay(
    page: CapturedPage,
    statuses: List<WordStatus>,
    frontier: Int,
    isListening: Boolean,
    modifier: Modifier = Modifier,
) {
    val image = remember(page.image) { page.image.asImageBitmap() }
    Canvas(modifier) {
        val scale = min(size.width / image.width, size.height / image.height)
        val left = (size.width - image.width * scale) / 2
        val top = (size.height - image.height * scale) / 2
        drawImage(
            image = image,
            dstOffset = IntOffset(left.toInt(), top.toInt()),
            dstSize = IntSize((image.width * scale).toInt(), (image.height * scale).toInt()),
        )
        page.words.forEachIndexed { index, word ->
            val box = word.box
            val topLeft = Offset(left + box.left * scale, top + box.top * scale)
            val boxSize = Size(box.width() * scale, box.height() * scale)
            val fill = when (statuses.getOrElse(index) { WordStatus.PENDING }) {
                WordStatus.CORRECT -> ReadColor
                WordStatus.MISREAD -> MisreadColor
                WordStatus.SKIPPED -> SkippedColor
                WordStatus.PENDING -> null
            }
            fill?.let { drawRect(it.copy(alpha = FILL_ALPHA), topLeft, boxSize) }
            if (isListening && index == frontier) {
                drawRect(NextWordColor, topLeft, boxSize, style = Stroke(width = 3.dp.toPx()))
            }
        }
    }
}
