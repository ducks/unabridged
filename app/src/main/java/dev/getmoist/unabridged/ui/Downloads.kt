package dev.getmoist.unabridged.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import dev.getmoist.unabridged.R
import dev.getmoist.unabridged.library.*
import dev.getmoist.unabridged.library.State
import dev.getmoist.unabridged.playback.*
import dev.getmoist.unabridged.transfers.active
import java.text.NumberFormat

@Composable
internal fun bytes(n: Long): String {
    val units = listOf(R.string.bytes, R.string.kb, R.string.mb, R.string.gb)
    var amount = n.toDouble()
    var i = 0
    while (amount >= 1000 && i < units.lastIndex) {
        amount /= 1000
        i++
    }
    val format = NumberFormat.getInstance().apply { maximumFractionDigits = if (i == 3) 2 else 1 }
    return stringResource(units[i], format.format(amount))
}

private val Volume.meteredChoice
    get() =
        shelf.edition.remote &&
            attempt.state == State.Waiting &&
            attempt.unmetered &&
            attempt.retryAt == 0L

@Composable
internal fun status(b: Volume) =
    stringResource(
        when (b.attempt.state) {
            State.Ready -> if (b.ready) R.string.offline else R.string.missing
            State.Queued -> R.string.queued
            State.Resolving -> R.string.resolving
            State.Transferring ->
                if (b.shelf.edition.remote) R.string.downloading else R.string.importing
            State.Paused -> R.string.paused
            State.Verifying -> R.string.verifying
            State.Canceled -> R.string.canceled
            State.Removed -> R.string.removed
            State.Attention -> R.string.failed
            State.Waiting ->
                when {
                    b.attempt.retryAt > 0 -> R.string.retrying
                    b.meteredChoice -> R.string.wait_wifi
                    else -> R.string.wait_network
                }
        }
    )

internal fun LazyListScope.downloads(
    visible: List<Volume>,
    offline: List<Volume>,
    open: Open,
    dispatch: Dispatch,
) {
    val pending =
        visible
            .filterNot { it.ready }
            .sortedByDescending { it.attempt.updated }
            .sortedBy { it.attempt.state in setOf(State.Removed, State.Canceled) }
    item("heading") {
        Spacer(Modifier.height(18.dp))
        Display(stringResource(R.string.downloads), size = 46, heading = true)
        if (pending.isNotEmpty()) {
            Row(Modifier.heightIn(min = 42.dp), verticalAlignment = Alignment.CenterVertically) {
                Kicker(
                    stringResource(
                        if (pending.all { it.attempt.state in active })
                            R.string.transfers_in_progress
                        else R.string.transfers
                    )
                )
                Spacer(Modifier.weight(1f))
                Mono("%02d".format(pending.size))
            }
            Rule(true)
        }
    }
    items(pending, key = { it.id }) { book -> Transfer(book, open, dispatch) }
    item("offline") {
        Row(Modifier.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            Display(
                stringResource(R.string.offline),
                modifier = Modifier.weight(1f),
                heading = true,
            )
            Mono(pluralStringResource(R.plurals.books, offline.size, offline.size))
        }
        Rule(true)
        if (visible.isEmpty()) Link(stringResource(R.string.add)) { open(Panel.Add, null) }
    }
    items(offline, key = { it.id }) { b -> BookRow(b) { open(Panel.Details, b) } }
}

@Composable
private fun Transfer(b: Volume, open: Open, dispatch: Dispatch) {
    val a = b.attempt
    val fraction = a.total?.takeIf { it > 0 }?.let { (a.bytes.toDouble() / it).coerceIn(0.0, 1.0) }
    val label = status(b)
    val saved = stringResource(R.string.saved, bytes(a.bytes))
    Row(
        Modifier.fillMaxWidth()
            .control(stringResource(R.string.details)) { open(Panel.Details, b) }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Art(b, 62.dp)
        Column(Modifier.weight(1f)) {
            Display(b.title, size = 21)
            if (b.author.isNotBlank()) Text(b.author)
        }
        if (fraction != null) Display(NumberFormat.getPercentInstance().format(fraction))
    }
    Spacer(Modifier.height(12.dp))
    if (fraction != null) {
        Box(
            Modifier.fillMaxWidth()
                .height(7.dp)
                .background(Ink.copy(alpha = .16f))
                .progressSemantics(fraction.toFloat())
                .semantics { stateDescription = saved }
        ) {
            Spacer(Modifier.fillMaxWidth(fraction.toFloat()).fillMaxHeight().background(Signal))
        }
        Spacer(Modifier.height(12.dp))
    }
    Row {
        Mono(saved, Modifier.weight(1f))
        a.total?.let { Mono(bytes(it)) }
    }
    Spacer(Modifier.height(16.dp))
    Row(Modifier.height(IntrinsicSize.Min)) {
        Spacer(Modifier.width(4.dp).fillMaxHeight().background(Signal))
        Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            when {
                b.meteredChoice && b.scheduled -> Text(stringResource(R.string.automatic))
                a.state == State.Waiting && !b.scheduled && a.retryAt == 0L ->
                    Text(stringResource(R.string.unscheduled))
                a.message.isNotBlank() && a.state != State.Verifying -> Text(a.message)
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        if (b.meteredChoice) Solid(stringResource(R.string.mobile)) { open(Panel.Mobile, b) }
        if (a.state in active)
            Link(stringResource(R.string.pause)) { dispatch(Event.Stop(b.id, State.Paused)) }
        else if (a.state != State.Ready) {
            if (a.state == State.Paused || a.state == State.Attention) {
                val allowed by
                    produceState(false, a.retryAt) {
                        kotlinx.coroutines.delay(
                            (a.retryAt - System.currentTimeMillis()).coerceAtLeast(0)
                        )
                        value = true
                    }
                if (allowed)
                    Solid(
                        stringResource(
                            if (a.state == State.Paused) R.string.resume else R.string.retry
                        )
                    ) {
                        dispatch(Event.Resume(a))
                    }
            }
            Link(stringResource(R.string.reselect)) { open(Panel.Add, b) }
        }
        if (!b.meteredChoice) Link(stringResource(R.string.details)) { open(Panel.Details, b) }
    }
    Spacer(Modifier.height(18.dp))
    Rule()
}
