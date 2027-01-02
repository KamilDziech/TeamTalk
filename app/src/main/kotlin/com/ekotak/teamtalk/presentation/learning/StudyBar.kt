package com.ekotak.teamtalk.presentation.learning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ekotak.teamtalk.data.remote.dto.LearningStudyEntryDto

/** Ikony pod planszą Nauki: komentarze oraz „Pomogło", „Zapisz" i „Częściej". */
@Composable
fun StudyBar(entry: LearningStudyEntryDto, viewModel: LearningViewModel) {
    val s = entry.social
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp).padding(top = 6.dp)) {
        BarIcon(Icons.Outlined.ChatBubbleOutline, "Komentarz", s.comments) { viewModel.openTalk(entry.itemId) }
        BarIcon(Icons.AutoMirrored.Outlined.HelpOutline, "Zapytaj") { viewModel.openTalk(entry.itemId, "question") }
        BarIcon(Icons.Outlined.Lightbulb, "Pomysł") { viewModel.openTalk(entry.itemId, "idea") }
        BarIcon(if (s.helped) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, "Pomogło", s.helpedCount, s.helped) {
            viewModel.toggleMark(entry, "helped")
        }
        BarIcon(if (s.saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder, "Zapisz", on = s.saved) {
            viewModel.toggleMark(entry, "saved")
        }
        BarIcon(Icons.Outlined.Refresh, "Częściej", on = s.often) { viewModel.toggleMark(entry, "often") }
    }
}

/** [on] = null: zwykły przycisk, a nie przełącznik. */
@Composable
private fun RowScope.BarIcon(icon: ImageVector, label: String, count: Int = 0, on: Boolean? = null, onClick: () -> Unit) {
    val color = if (on == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    val press = if (on == null) {
        Modifier.clickable(role = Role.Button, onClick = onClick)
    } else {
        Modifier.toggleable(on, role = Role.Switch, onValueChange = { onClick() })
    }
    Column(
        Modifier.weight(1f).then(press).heightIn(min = 48.dp).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
            if (count > 0) Text("$count", color = color, style = MaterialTheme.typography.labelLarge)
        }
        Text(
            label,
            color = color,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (on == true) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
