package app.duesup.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.duesup.data.Entry
import app.duesup.data.Ledger
import app.duesup.data.Money
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.abs

enum class Mode(val label: String) { GAVE("You gave"), GOT("You got"), SPLIT("Split bill"), SETTLE("Settle up") }

data class SheetReq(val mode: Mode, val entry: Entry?)

fun modeOf(e: Entry, mine: String): Mode = when (e.kind) {
    "split" -> Mode.SPLIT
    "settle" -> Mode.SETTLE
    else -> if (e.giver == mine) Mode.GAVE else Mode.GOT
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntrySheet(
    req: SheetReq,
    ledger: Ledger,
    uid: String,
    onDismiss: () -> Unit,
    onSave: (giver: String, amount: Long, kind: String, note: String, total: Long?, dateMs: Long) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val e = req.entry
    val mine = ledger.slotOf(uid)
    val theirs = ledger.otherSlot(uid)
    val other = ledger.otherName(uid)
    val net = ledger.myNet(uid)
    val cur = ledger.currency

    var mode by remember { mutableStateOf(req.mode) }
    var amountText by remember {
        mutableStateOf(
            when {
                e != null && e.kind != "split" -> Money.plain(e.amount)
                e == null && req.mode == Mode.SETTLE && net != 0L -> Money.plain(abs(net))
                else -> ""
            }
        )
    }
    var note by remember { mutableStateOf(e?.note.orEmpty()) }
    var dateMs by remember { mutableLongStateOf(e?.dateMs ?: System.currentTimeMillis()) }
    var picking by remember { mutableStateOf(false) }
    // Split
    var payerMe by remember { mutableStateOf(e?.let { it.giver == mine } ?: true) }
    var totalText by remember { mutableStateOf(e?.total?.let { Money.plain(it) }.orEmpty()) }
    var equal by remember { mutableStateOf(e == null || e.total == null || e.amount == Money.half(e.total)) }
    var shareText by remember { mutableStateOf(if (e != null && e.kind == "split") Money.plain(e.amount) else "") }
    // Settle: who paid
    var theyPaid by remember { mutableStateOf(e?.let { it.giver == theirs } ?: (net > 0)) }

    val amount = Money.parse(amountText)
    val total = Money.parse(totalText)
    val share = if (equal) total?.let { Money.half(it) }?.takeIf { it > 0 } else Money.parse(shareText)
    val valid = when (mode) {
        Mode.SPLIT -> total != null && share != null && share <= total
        else -> amount != null
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding()
                .padding(horizontal = 20.dp).padding(bottom = 16.dp),
        ) {
            Text(
                if (e == null) "New entry with $other" else "Edit entry",
                style = MaterialTheme.typography.titleLarge,
            )
            if (e == null) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Mode.entries.forEach { m ->
                        FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(m.label) })
                    }
                }
            } else Spacer(Modifier.height(12.dp))

            when (mode) {
                Mode.GAVE, Mode.GOT -> {
                    Text(
                        if (mode == Mode.GAVE) "Money you gave to $other. They'll owe you this."
                        else "Money you got from $other. You'll owe them this.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (mode == Mode.GAVE) getColor else giveColor,
                    )
                    AmountField(amountText, { amountText = it }, "Amount")
                }
                Mode.SPLIT -> {
                    AmountField(totalText, { totalText = it }, "Total bill")
                    Text("Who paid?", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = payerMe, onClick = { payerMe = true }, label = { Text("You") })
                        FilterChip(selected = !payerMe, onClick = { payerMe = false }, label = { Text(other) })
                    }
                    Text("Split", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = equal, onClick = { equal = true }, label = { Text("Equally") })
                        FilterChip(selected = !equal, onClick = { equal = false }, label = { Text("Custom share") })
                    }
                    val owerLabel = if (payerMe) "$other's share" else "Your share"
                    if (!equal) AmountField(shareText, { shareText = it }, owerLabel)
                    if (share != null && total != null) Text(
                        if (share > total) "Share can't be more than the bill"
                        else if (payerMe) "$other will owe you ${Money.format(share, cur)}"
                        else "You'll owe $other ${Money.format(share, cur)}",
                        color = if (share > total) MaterialTheme.colorScheme.error else if (payerMe) getColor else giveColor,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                Mode.SETTLE -> {
                    Text("Who paid?", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = theyPaid, onClick = { theyPaid = true }, label = { Text("$other paid you") })
                        FilterChip(selected = !theyPaid, onClick = { theyPaid = false }, label = { Text("You paid $other") })
                    }
                    AmountField(amountText, { amountText = it }, "Amount paid")
                    if (e == null && net != 0L) Text(
                        "Outstanding: ${Money.format(abs(net), cur)} (${if (net > 0) "$other owes you" else "you owe $other"})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }

            OutlinedTextField(
                note, { note = it },
                label = { Text(if (mode == Mode.SPLIT) "What was it for?" else "Note (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            OutlinedButton(onClick = { picking = true }, modifier = Modifier.padding(top = 8.dp)) {
                Icon(Icons.Outlined.CalendarMonth, null)
                Spacer(Modifier.padding(start = 6.dp))
                Text(Instant.ofEpochMilli(dateMs).atZone(ZoneId.systemDefault()).toLocalDate().format(DateTimeFormatter.ofPattern("d MMM yyyy")))
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Button(
                    enabled = valid,
                    onClick = {
                        when (mode) {
                            Mode.GAVE -> onSave(mine, amount!!, "money", note, null, dateMs)
                            Mode.GOT -> onSave(theirs, amount!!, "money", note, null, dateMs)
                            Mode.SPLIT -> onSave(if (payerMe) mine else theirs, share!!, "split", note, total, dateMs)
                            Mode.SETTLE -> onSave(if (theyPaid) theirs else mine, amount!!, "settle", note, null, dateMs)
                        }
                    },
                ) { Text("Save", fontWeight = FontWeight.SemiBold) }
            }
        }
    }

    if (picking) {
        val zone = ZoneId.systemDefault()
        val localDay = Instant.ofEpochMilli(dateMs).atZone(zone).toLocalDate()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = localDay.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { utc ->
                        val day = Instant.ofEpochMilli(utc).atZone(ZoneOffset.UTC).toLocalDate()
                        dateMs = if (day == LocalDate.now(zone)) System.currentTimeMillis()
                        else day.atTime(LocalTime.NOON).atZone(zone).toInstant().toEpochMilli()
                    }
                    picking = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        ) { DatePicker(state = state) }
    }
}

@Composable
private fun AmountField(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() || it == '.' || it == ',' }) },
        label = { Text(label) },
        prefix = { Text("₹ ") },
        singleLine = true,
        isError = value.isNotEmpty() && Money.parse(value) == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        textStyle = MaterialTheme.typography.headlineSmall,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
}
