package dev.getmoist.unabridged.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import dev.getmoist.unabridged.R
import dev.getmoist.unabridged.library.*
import dev.getmoist.unabridged.library.State
import dev.getmoist.unabridged.playback.*
import java.text.NumberFormat

internal fun rate(speed: Float) = NumberFormat.getInstance().format(speed) + "×"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NowPlaying(
    b: Volume,
    live: Live,
    tick: androidx.compose.runtime.State<Long>,
    timer: Sleep,
    open: Open,
    dispatch: Dispatch,
    back: () -> Unit,
) {
    val playing = live.id == b.id && live.playing
    val point = b.point(live, tick.value)
    val index = b.sections.currentSection(point)
    var drag by remember { mutableStateOf<Pair<Int, Float>?>(null) }
    val chapter = drag?.first ?: index
    val section = b.sections.getOrNull(chapter)
    val start = section?.start ?: 0
    val length = (section?.duration ?: b.duration).coerceAtLeast(1)
    val absolute = b.absolute(point)
    val fraction = drag?.second ?: ((absolute - start).toFloat() / length).coerceIn(0f, 1f)
    val elapsed =
        if (drag != null) (fraction * length).toLong() else (absolute - start).coerceIn(0, length)
    fun seek(ms: Long) = dispatch(Event.Load(b, b.tracks.locate(ms)))
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = gutter)) {
        val edge =
            minOf(286.dp, maxHeight * .36f, maxWidth) /
                LocalDensity.current.fontScale.coerceAtLeast(1f)
        Column(
            Modifier.verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 69.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Tool(R.drawable.ua_back, stringResource(R.string.collapse), action = back)
                Kicker(stringResource(R.string.now))
                Tool(
                    R.drawable.ua_bookmark,
                    stringResource(R.string.marks),
                    align = Alignment.CenterEnd,
                ) {
                    open(Panel.Marks, b)
                }
            }
            Rule()
            Spacer(Modifier.height(20.dp))
            Art(b, edge)
            Spacer(Modifier.height(16.dp))
            Display(b.title, size = 36, heading = true)
            if (b.author.isNotBlank()) {
                Spacer(Modifier.height(5.dp))
                Text(b.author)
            }
            Spacer(Modifier.height(16.dp))
            Rule()
            if (live.failed && live.id == b.id)
                Text(stringResource(R.string.playback_error), color = Accent)
            if (b.sections.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth()
                        .control(stringResource(R.string.chapters)) { open(Panel.Contents, b) }
                        .padding(top = 15.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Glyph(R.drawable.ua_list, stringResource(R.string.chapters), 22)
                    Text(
                        if (section != null)
                            stringResource(R.string.chapter_title, chapter + 1, section.title)
                        else stringResource(R.string.chapters),
                        Modifier.weight(1f),
                    )
                    if (section != null)
                        Mono(stringResource(R.string.count, chapter + 1, b.sections.size))
                }
            }
            Spacer(Modifier.height(6.dp))
            val seek = stringResource(R.string.seek)
            Slider(
                value = fraction,
                onValueChange = { drag = chapter to it },
                modifier =
                    Modifier.semantics {
                        contentDescription = seek
                        stateDescription = clock(elapsed)
                    },
                onValueChangeFinished = {
                    drag?.let { seek(start + (it.second * length).toLong()) }
                    drag = null
                },
                thumb = { Box(Modifier.size(15.dp).background(Signal, CircleShape)) },
                track = {
                    Box(
                        Modifier.fillMaxWidth()
                            .height(7.dp)
                            .clip(CircleShape)
                            .background(Paper)
                            .border(1.dp, Line.copy(alpha = .6f), CircleShape)
                    ) {
                        Spacer(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Signal))
                    }
                },
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Mono(clock(elapsed))
                Mono("−" + clock(length - elapsed))
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (b.sections.isNotEmpty())
                    Tool(R.drawable.ua_prev, stringResource(R.string.previous), size = 30) {
                        seek(b.sections.getOrNull(index - 1)?.start ?: 0)
                    }
                Skip(false) { seek(absolute - 15000) }
                Box(
                    Modifier.size(76.dp).clip(CircleShape).background(Signal).control {
                        dispatch(Event.Load(b, play = !playing))
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Glyph(
                        if (playing) R.drawable.ua_pause else R.drawable.ua_play,
                        stringResource(if (playing) R.string.pause else R.string.play),
                        34,
                        Color(0xff202020),
                    )
                }
                Skip(true) { seek(absolute + 30000) }
                if (b.sections.isNotEmpty()) {
                    val next = b.sections.getOrNull(index + 1)
                    if (next != null)
                        Tool(R.drawable.ua_next, stringResource(R.string.next), size = 30) {
                            seek(next.start)
                        }
                    else Spacer(Modifier.size(48.dp))
                }
            }
            Rule()
            val speed = if (live.id == b.id) live.speed else b.shelf.position?.speed ?: 1f
            FlowRow(
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    Modifier.control { open(Panel.Speed, b) },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(stringResource(R.string.speed_value, rate(speed)))
                }
                Row(
                    Modifier.control { open(Panel.Timer, b) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Glyph(R.drawable.ua_moon, size = 22)
                    Text(
                        stringResource(if (timer == Sleep()) R.string.sleep else R.string.timer_on)
                    )
                }
                Tool(R.drawable.ua_settings, stringResource(R.string.settings)) {
                    open(Panel.Settings, null)
                }
            }
        }
    }
}

@Composable
private fun Skip(forward: Boolean, action: () -> Unit) {
    val tint = Ink
    val label = stringResource(if (forward) R.string.forward else R.string.backward)
    Box(
        Modifier.clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                onClick {
                    action()
                    true
                }
            }
            .control(action = action),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(26.dp)) {
            val w = 1.8.dp.toPx()
            val x = size.width / 2
            drawArc(tint, -90f, if (forward) -320f else 320f, false, style = Stroke(w))
            for (y in listOf(-4, 4)) drawLine(
                tint,
                Offset(x, y.dp.toPx()),
                Offset(x + if (forward) 4.dp.toPx() else -4.dp.toPx(), 0f),
                w,
            )
        }
        Text(if (forward) "30" else "15", fontSize = 10.sp)
    }
}
