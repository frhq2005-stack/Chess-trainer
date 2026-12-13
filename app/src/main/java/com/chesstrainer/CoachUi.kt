package com.chesstrainer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun CoachCard(c: CoachExplanation) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (c.headline.isNotBlank()) Text(c.headline, style = MaterialTheme.typography.titleMedium)
            CoachSection("Why the best move works", c.bestIdea)
            CoachSection("What you played", c.playedIdea)
            CoachSection("What it allows", c.allows)
            CoachSection("What it rules out", c.prevents)
            CoachSection("What comes next", c.future)
            if (c.raw.isNotBlank()) Text(c.raw)
        }
    }
}

@Composable
private fun CoachSection(title: String, body: String) {
    if (body.isBlank()) return
    Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    Text(body)
}

@Composable
fun EngineNote(f: CoachFacts) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Engine lines used for this explanation", style = MaterialTheme.typography.labelLarge)
            if (f.bestLineSan.isNotBlank()) Text("Best: ${f.bestLineSan}", fontSize = 12.sp)
            if (f.replyLineSan.isNotBlank()) Text("If ${f.playedSan}: ${f.replyLineSan}", fontSize = 12.sp)
        }
    }
}
