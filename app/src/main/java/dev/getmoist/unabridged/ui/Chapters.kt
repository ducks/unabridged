package dev.getmoist.unabridged.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.getmoist.unabridged.R
import dev.getmoist.unabridged.playback.Section

@Composable
internal fun ChapterHeading(count: Int, current: Int, jump: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (current >= 0 && count > 5) {
            Link(stringResource(R.string.jump, current + 1, count), jump)
        }
        Spacer(Modifier.weight(1f))
        Mono(stringResource(R.string.start))
    }
}

@Composable
internal fun ChapterRow(
    section: Section,
    number: Int,
    current: Boolean,
    elapsed: Long,
    divider: Boolean,
    onSeek: () -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    val accent = palette.primary
    val muted = Line
    val label = clock(section.start)
    val description = stringResource(R.string.section, number, section.title, label)
    val currentLabel = stringResource(R.string.current_chapter)
    val progress = (elapsed.toFloat() / section.duration.coerceAtLeast(1L)).coerceIn(0f, 1f)
    Box(
        Modifier.fillMaxWidth()
            .then(if (current) Modifier.background(accent.copy(alpha = .11f)) else Modifier)
            .control(stringResource(R.string.seek), onSeek)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                if (current) stateDescription = currentLabel
            }
    ) {
        Row(
            Modifier.fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .clearAndSetSemantics {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.defaultMinSize(minWidth = 30.dp, minHeight = 30.dp)
                    .then(if (current) Modifier.background(accent) else Modifier)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    number.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (current) palette.onPrimary else muted,
                )
            }
            Text(
                section.title,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                color = if (current) accent else palette.onSurface,
            )
            Text(
                label,
                fontFamily = monoFace,
                style = MaterialTheme.typography.labelMedium,
                color = if (current) accent else muted,
            )
        }
        if (current) {
            Box(
                Modifier.align(Alignment.BottomStart)
                    .fillMaxWidth(progress)
                    .height(3.dp)
                    .background(accent)
            )
        } else if (divider) {
            HorizontalDivider(
                Modifier.align(Alignment.BottomStart).padding(start = 54.dp),
                color = palette.outlineVariant.copy(alpha = .55f),
            )
        }
    }
}
