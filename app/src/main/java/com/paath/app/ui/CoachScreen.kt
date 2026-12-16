package com.paath.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paath.app.CoachModelState
import com.paath.app.CoachPhase
import com.paath.app.CoachState
import com.paath.app.ReadingEvent
import com.paath.app.ReadingState
import com.paath.app.align.WordStatus
import com.paath.app.coach.CoachSource

/** Practise the missed words: feedback, a practice story to read aloud, then the re-score. */
@Composable
fun CoachScreen(state: ReadingState, onEvent: (ReadingEvent) -> Unit) {
    val coach = state.coach ?: return
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StepRow(coach.phase)
            if (coach.targets.isNotEmpty()) TargetWords(coach.targets, coach.phase != CoachPhase.LISTENING, onEvent)
            if (coach.phase == CoachPhase.PREPARING) {
                Preparing(usesModel = state.coachModel.hasModel())
            } else {
                coach.plan?.let { plan ->
                    Feedback(
                        plan.feedback,
                        canHear = coach.phase != CoachPhase.LISTENING,
                        onHear = { onEvent(ReadingEvent.HearFeedback) },
                    )
                    Story(coach, plan.source)
                }
                if (coach.phase == CoachPhase.DONE) Result(coach)
            }
            CoachModelCard(state.coachModel, onEvent)
        }
        CoachButtons(coach.phase, onEvent)
    }
}

@Composable
private fun StepRow(phase: CoachPhase) {
    val current = when (phase) {
        CoachPhase.PREPARING, CoachPhase.READY, CoachPhase.LISTENING -> 1
        CoachPhase.DONE -> 2
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Assess ✓", "Practise", "Reassess").forEachIndexed { index, label ->
            val active = index <= current
            Surface(
                shape = RoundedCornerShape(50),
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Text(
                    label,
                    Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TargetWords(targets: List<String>, enabled: Boolean, onEvent: (ReadingEvent) -> Unit) {
    Column {
        Text("Words to practise · tap to hear", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            targets.forEach { word ->
                AssistChip(
                    onClick = { onEvent(ReadingEvent.HearWord(word)) },
                    enabled = enabled,
                    label = { Text("🔊 $word", fontSize = 18.sp) },
                )
            }
        }
    }
}

@Composable
private fun Preparing(usesModel: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.padding(end = 12.dp))
        Text(if (usesModel) "Paath is writing practice on this phone…" else "Getting practice ready…")
    }
}

@Composable
private fun Feedback(text: String, canHear: Boolean, onHear: () -> Unit) {
    Surface(shape = RoundedCornerShape(12.dp), tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = onHear, enabled = canHear) { Text("🔊") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Story(coach: CoachState, source: CoachSource) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            when (source) {
                CoachSource.AI -> "Read this story aloud · written on this phone by AI"
                CoachSource.BUILT_IN -> "Read this aloud · built-in practice"
            },
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            coach.story.forEachIndexed { index, word ->
                val status = coach.statuses.getOrNull(index) ?: WordStatus.PENDING
                val isNext = coach.phase == CoachPhase.LISTENING && index == coach.frontier
                val isTarget = word.normalized in coach.targets
                Text(
                    word.display,
                    fontSize = 26.sp,
                    fontWeight = if (isTarget) FontWeight.Bold else FontWeight.Normal,
                    color = if (status == WordStatus.PENDING) Color.Unspecified else Color.White,
                    modifier = Modifier
                        .background(storyBackground(status, isNext), RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        coach.score?.let {
            Text(
                "${it.wordsCorrect} / ${coach.story.size} words correct · ${it.accuracyPercent}% · ${it.wcpm} WCPM",
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

private fun storyBackground(status: WordStatus, isNext: Boolean): Color = when (status) {
    WordStatus.CORRECT -> ReadColor
    WordStatus.MISREAD -> MisreadColor
    WordStatus.SKIPPED -> SkippedColor
    WordStatus.PENDING -> if (isNext) Color(0x33F2A900) else Color.Transparent
}

@Composable
private fun Result(coach: CoachState) {
    Surface(shape = RoundedCornerShape(12.dp), tonalElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "Before: 0 of ${coach.targets.size} · Now: ${coach.fixed.size} of ${coach.targets.size} words right",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            coach.targets.forEach { word ->
                val fixed = word in coach.fixed
                Text(
                    (if (fixed) "✓ " else "✗ ") + word,
                    color = if (fixed) ReadColor else MisreadColor,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            coach.plan?.question?.let {
                Spacer(Modifier.height(4.dp))
                Text("Ask: $it", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            }
        }
    }
}

private fun CoachModelState.hasModel() =
    this == CoachModelState.Ready || (this is CoachModelState.Missing && voiceOnly)

@Composable
private fun CoachModelCard(modelState: CoachModelState, onEvent: (ReadingEvent) -> Unit) {
    when (modelState) {
        CoachModelState.Unsupported, CoachModelState.Ready -> Unit
        is CoachModelState.Missing -> OutlinedButton(
            onClick = { onEvent(ReadingEvent.DownloadCoachModel) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            val what = if (modelState.voiceOnly) "the coach's natural voice" else "the AI coach and its voice"
            Text("Get $what (${modelState.sizeMb} MB, once, on Wi-Fi)")
        }
        is CoachModelState.Downloading -> Column {
            Text("Downloading the AI coach… ${(modelState.progress * 100).toInt()}%")
            LinearProgressIndicator(progress = { modelState.progress }, modifier = Modifier.fillMaxWidth())
        }
        is CoachModelState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(modelState.reason, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
            TextButton(onClick = { onEvent(ReadingEvent.DownloadCoachModel) }) { Text("Retry") }
        }
    }
}

@Composable
private fun CoachButtons(phase: CoachPhase, onEvent: (ReadingEvent) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(
            onClick = { onEvent(ReadingEvent.CloseCoach) },
            enabled = phase != CoachPhase.LISTENING,
            modifier = Modifier.weight(1f),
        ) { Text("Back to page") }
        when (phase) {
            CoachPhase.PREPARING -> Button(onClick = {}, enabled = false, modifier = Modifier.weight(1f)) {
                Text("Start practice")
            }
            CoachPhase.LISTENING -> Button(onClick = { onEvent(ReadingEvent.StopPractice) }, modifier = Modifier.weight(1f)) {
                Text("Stop")
            }
            CoachPhase.READY, CoachPhase.DONE -> Button(
                onClick = { onEvent(ReadingEvent.StartPractice) },
                modifier = Modifier.weight(1f),
            ) { Text(if (phase == CoachPhase.DONE) "Practise again" else "Start practice") }
        }
    }
}
