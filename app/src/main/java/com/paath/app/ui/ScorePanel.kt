package com.paath.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.paath.app.align.ReadingScore

/** Live numbers while reading, and the words to practise once reading stops. */
@Composable
fun ScorePanel(score: ReadingScore?, totalWords: Int, isListening: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("Words correct", score?.let { "${it.wordsCorrect} / $totalWords" } ?: "–", Modifier.weight(1f))
            Stat("Accuracy", score?.let { "${it.accuracyPercent}%" } ?: "–", Modifier.weight(1f))
            Stat("WCPM", score?.wcpm?.toString() ?: "–", Modifier.weight(1f))
        }
        Legend()
        if (!isListening && score != null && score.errorWords.isNotEmpty()) {
            Text(
                text = "Practise: " + score.errorWords.distinct().joinToString(", "),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(modifier, shape = RoundedCornerShape(12.dp), tonalElevation = 2.dp) {
        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun Legend() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Swatch(ReadColor, "read")
        Swatch(MisreadColor, "misread")
        Swatch(SkippedColor, "skipped")
    }
}

@Composable
private fun Swatch(color: Color, label: String) {
    Box(Modifier.size(12.dp).background(color, RoundedCornerShape(3.dp)))
    Spacer(Modifier.width(4.dp))
    Text(label, style = MaterialTheme.typography.labelMedium)
    Spacer(Modifier.width(12.dp))
}
