package app.dinle.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dinle.R
import app.dinle.core.tts.PlaybackStatus
import app.dinle.playback.PlaybackEngine
import app.dinle.ui.common.BookCover
import app.dinle.ui.theme.CardShape
import app.dinle.ui.theme.TABULAR_NUMS

/**
 * Spec §10.1.3: the book being listened to, or the one read last. Pause/resume only: starting playback needs the
 * reader's viewport (PlayStart), so Play stays in the reader.
 */
@Composable
fun ContinueCard(item: ContinueItem, onOpen: () -> Unit, onPause: () -> Unit, onResume: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val active = item.status in PlaybackEngine.ACTIVE
    val paused = item.status == PlaybackStatus.PAUSED
    Surface(onClick = onOpen, color = colors.surfaceContainerLow, shape = CardShape, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            BookCover(item.book, Modifier.size(width = 56.dp, height = 84.dp))
            Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(
                        when {
                            active -> R.string.library_now_listening
                            paused -> R.string.library_paused
                            else -> R.string.library_continue
                        },
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
                Text(item.book.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val chapterTitle = item.book.chapters.getOrNull(item.chapterIndex)?.title.orEmpty()
                Text(
                    chapterTitle.ifBlank { stringResource(R.string.chapter_number, item.chapterIndex + 1) },
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val fraction = item.percent / 100f
                    Box(
                        Modifier
                            .weight(1f)
                            .height(3.dp)
                            .clearAndSetSemantics {}
                            .drawBehind {
                                drawRect(colors.outlineVariant)
                                drawRect(colors.primary, size = Size(size.width * fraction, size.height))
                            },
                    )
                    Text(
                        stringResource(R.string.percent_value, item.percent),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
            if (active || paused) {
                FilledTonalIconButton(
                    onClick = if (active) onPause else onResume,
                    modifier = Modifier.padding(start = 8.dp).size(48.dp),
                ) {
                    Icon(
                        painterResource(if (active) R.drawable.ic_pause else R.drawable.ic_play),
                        contentDescription = stringResource(if (active) R.string.cd_pause else R.string.cd_resume),
                    )
                }
            }
        }
    }
}
