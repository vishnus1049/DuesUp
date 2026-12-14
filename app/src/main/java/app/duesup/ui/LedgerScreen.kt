package app.duesup.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.CallSplit
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duesup.data.Entry
import app.duesup.data.Ledger
import app.duesup.data.Money
import app.duesup.data.Repo
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LedgerScreen(ledger: Ledger, uid: String, myName: String, repo: Repo, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val entries by remember(ledger.id) { repo.entries(ledger.id) }.collectAsStateWithLifecycle(initialValue = null)
    val other = ledger.otherName(uid)
    val net = ledger.myNet(uid)
    val mine = ledger.slotOf(uid)
    val canEdit = uid == ledger.a && ledger.b == null
    var sheet by remember { mutableStateOf<SheetReq?>(null) }
    var menu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    fun invite() {
        val email = ledger.bEmail
        ctx.shareText(
            "I've added you on DuesUp so we can both see what we owe each other." +
                (if (email != null) " Sign in with $email to see our balance." else "") +
                "\n$PLAY_LINK"
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(other, 36.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(other, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                            Text(ledger.status(uid), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                },
                actions = {
                    if (!ledger.otherJoined && uid == ledger.a) IconButton(onClick = { invite() }) { Icon(Icons.Outlined.Share, "Invite") }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (canEdit) DropdownMenuItem(
                            text = { Text("Edit name or email") },
                            leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                            onClick = { menu = false; editing = true },
                        )
                        DropdownMenuItem(
                            text = { Text("Delete $other") },
                            leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                            onClick = { menu = false; deleting = true },
                        )
                    }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(
                        onClick = { sheet = SheetReq(Mode.GAVE, null) },
                        colors = ButtonDefaults.buttonColors(containerColor = giveColor, contentColor = Color.White),
                        modifier = Modifier.weight(1f).height(52.dp),
                    ) { Text("You gave", fontWeight = FontWeight.SemiBold) }
                    Button(
                        onClick = { sheet = SheetReq(Mode.GOT, null) },
                        colors = ButtonDefaults.buttonColors(containerColor = getColor, contentColor = Color.White),
                        modifier = Modifier.weight(1f).height(52.dp),
                    ) { Text("You got", fontWeight = FontWeight.SemiBold) }
                }
            }
        },
        snackbarHost = { SnackbarHost(LocalSnack.current) },
    ) { pad ->
        LazyColumn(contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 16.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        when {
                            net > 0 -> "$other owes you"
                            net < 0 -> "You owe $other"
                            else -> "All settled"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (net != 0L) Text(
                        Money.format(abs(net), ledger.currency),
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (net > 0) getColor else giveColor,
                    )
                    Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { sheet = SheetReq(Mode.SPLIT, null) }) {
                            Icon(Icons.AutoMirrored.Outlined.CallSplit, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Split a bill")
                        }
                        OutlinedButton(onClick = { sheet = SheetReq(Mode.SETTLE, null) }, enabled = net != 0L) {
                            Icon(Icons.Outlined.CheckCircle, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Settle up")
                        }
                    }
                    if (net > 0) TextButton(onClick = {
                        ctx.shareText("Hi $other, a gentle reminder: as per DuesUp, ${Money.format(net, ledger.currency)} is pending from you. Thanks!")
                    }) { Text("Send reminder") }
                    else if (!ledger.otherJoined && uid == ledger.a && ledger.bEmail == null) Text(
                        "Only you can see this. Add $other's email to share it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                HorizontalDivider()
            }
            val list = entries
            when {
                list == null -> item {
                    Row(Modifier.fillMaxWidth().padding(32.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() }
                }
                list.isEmpty() -> item {
                    Text(
                        "No entries yet. Tap \"You gave\" when you lend money, \"You got\" when you receive it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.padding(24.dp),
                    )
                }
                else -> {
                    val groups = list.groupBy { dayLabel(it.dateMs) }
                    groups.forEach { (label, rows) ->
                        item(key = "h$label") {
                            Text(
                                label, style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                            )
                        }
                        items(rows, key = { it.id }) { e ->
                            EntryRow(e, ledger, uid, mine) { sheet = SheetReq(modeOf(e, mine), e) }
                        }
                    }
                }
            }
        }
    }

    sheet?.let { req ->
        EntrySheet(
            req = req, ledger = ledger, uid = uid,
            onDismiss = { sheet = null },
            onSave = { giver, amount, kind, note, total, dateMs ->
                repo.saveEntry(ledger, req.entry, uid, giver, amount, kind, note, total, dateMs)
                sheet = null
            },
            onDelete = req.entry?.let { e -> { repo.deleteEntry(ledger, e); sheet = null } },
        )
    }

    if (editing) PersonDialog(
        title = "Edit $other",
        initialName = ledger.bName, initialEmail = ledger.bEmail.orEmpty(), emailEditable = true,
        onDismiss = { editing = false },
        onSave = { n, e -> editing = false; repo.updateFriend(ledger, n, e) },
    )

    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text("Delete $other?") },
        text = {
            Text(
                "This deletes every entry with $other" +
                    (if (ledger.otherJoined) ", for both of you." else ".") + " It can't be undone."
            )
        },
        confirmButton = {
            TextButton(onClick = {
                deleting = false
                scope.launch { repo.deleteLedger(ledger) }
                onBack()
            }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
    )
}

@Composable
private fun EntryRow(e: Entry, ledger: Ledger, uid: String, mine: String, onClick: () -> Unit) {
    val iGave = e.giver == mine
    val other = ledger.otherName(uid)
    val title = e.note.ifBlank {
        when (e.kind) {
            "split" -> "Split bill"
            "settle" -> "Settle up"
            else -> if (iGave) "Money given" else "Money received"
        }
    }
    val label = when (e.kind) {
        "split" -> if (iGave) "$other's share" else "Your share"
        "settle" -> if (iGave) "You paid" else "$other paid"
        else -> if (iGave) "You gave" else "You got"
    }
    val details = buildList {
        if (e.kind == "split" && e.total != null) add("${if (iGave) "You" else other} paid the ${Money.format(e.total, ledger.currency)} bill")
        if (e.createdBy.isNotEmpty() && e.createdBy != uid) add("added by $other")
    }.joinToString(" · ")
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        headlineContent = { Text(title, maxLines = 1) },
        supportingContent = if (details.isNotEmpty()) ({ Text(details, style = MaterialTheme.typography.bodySmall, maxLines = 2) }) else null,
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (e.pending) Icon(Icons.Outlined.Schedule, "Not synced yet", Modifier.size(14.dp).padding(end = 2.dp), tint = MaterialTheme.colorScheme.outline)
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        Money.format(e.amount, ledger.currency), fontWeight = FontWeight.SemiBold,
                        color = if (iGave) getColor else giveColor,
                    )
                    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                }
            }
        },
    )
}

private val dayFmt = DateTimeFormatter.ofPattern("d MMM yyyy")

private fun dayLabel(ms: Long): String {
    val d = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    return when (d) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> d.format(dayFmt)
    }
}
