package com.paath.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.paath.app.ModelState
import com.paath.app.ReadingEvent
import com.paath.app.ReadingLanguage
import com.paath.app.ReadingState
import com.paath.app.Stage

@Composable
fun PaathApp(state: ReadingState, onEvent: (ReadingEvent) -> Unit) {
    val snackbar = remember { SnackbarHostState() }
    // Back from the coach returns to the page instead of closing the app.
    BackHandler(enabled = state.stage == Stage.COACH) { onEvent(ReadingEvent.CloseCoach) }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            onEvent(ReadingEvent.DismissMessage)
        }
    }
    Scaffold(
        topBar = { Header(state, onEvent) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (state.stage) {
                Stage.CAMERA -> CameraCapture(
                    onCaptured = { onEvent(ReadingEvent.PhotoCaptured(it)) },
                    onFailed = { onEvent(ReadingEvent.CaptureFailed(it)) },
                )
                Stage.PROCESSING -> Column(
                    Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text("Reading the page…")
                }
                Stage.PAGE -> PageScreen(state, onEvent)
                Stage.COACH -> CoachScreen(state, onEvent)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Header(state: ReadingState, onEvent: (ReadingEvent) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 36.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Paath", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("A reading tutor that listens", style = MaterialTheme.typography.labelMedium)
            }
            SingleChoiceSegmentedButtonRow {
                ReadingLanguage.entries.forEachIndexed { index, language ->
                    SegmentedButton(
                        selected = state.language == language,
                        onClick = { onEvent(ReadingEvent.SelectLanguage(language)) },
                        shape = SegmentedButtonDefaults.itemShape(index, ReadingLanguage.entries.size),
                        enabled = !state.isListening && state.stage != Stage.COACH,
                    ) { Text(language.label) }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        ModelStatus(state.language, state.modelState, onEvent)
    }
}

@Composable
private fun ModelStatus(language: ReadingLanguage, modelState: ModelState, onEvent: (ReadingEvent) -> Unit) {
    when (modelState) {
        ModelState.Missing -> Button(onClick = { onEvent(ReadingEvent.DownloadModel) }) {
            Text("Get ${language.label} voice model (${language.modelSizeMb} MB, once)")
        }
        is ModelState.Downloading -> Column {
            Text("Downloading voice model… ${(modelState.progress * 100).toInt()}%")
            LinearProgressIndicator(progress = { modelState.progress }, modifier = Modifier.fillMaxWidth())
        }
        ModelState.Ready -> Text(
            "Voice model ready · works offline",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        is ModelState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(modelState.reason, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
            TextButton(onClick = { onEvent(ReadingEvent.DownloadModel) }) { Text("Retry") }
        }
    }
}

@Composable
private fun PageScreen(state: ReadingState, onEvent: (ReadingEvent) -> Unit) {
    val page = state.page ?: return
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PageOverlay(
            page = page,
            statuses = state.statuses,
            frontier = state.frontier,
            isListening = state.isListening,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
        ScorePanel(state.score, totalWords = page.words.size, isListening = state.isListening)
        val score = state.score
        if (!state.isListening && score != null && score.errorWords.isNotEmpty()) {
            FilledTonalButton(
                onClick = { onEvent(ReadingEvent.OpenCoach) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) { Text("Practise these words with the coach") }
        }
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                onClick = { onEvent(ReadingEvent.Retake) },
                enabled = !state.isListening,
                modifier = Modifier.weight(1f),
            ) { Text("New page") }
            if (state.isListening) {
                Button(onClick = { onEvent(ReadingEvent.StopReading) }, modifier = Modifier.weight(1f)) {
                    Text("Stop")
                }
            } else {
                Button(
                    onClick = { onEvent(ReadingEvent.StartReading) },
                    enabled = state.modelState == ModelState.Ready,
                    modifier = Modifier.weight(1f),
                ) { Text(if (state.score == null) "Start reading" else "Read again") }
            }
        }
    }
}
