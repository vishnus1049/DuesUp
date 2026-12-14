package app.duesup.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.duesup.data.EMAIL_RE
import app.duesup.data.Ledger
import app.duesup.data.Money
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    user: FirebaseUser,
    ledgers: List<Ledger>?,
    onOpen: (String) -> Unit,
    onAdd: (String, String?) -> Unit,
    onSettings: () -> Unit,
    onUserChanged: () -> Unit,
) {
    val uid = user.uid
    var adding by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val snack = LocalSnack.current
    val needsVerify = !user.isEmailVerified && user.providerData.any { it.providerId == "password" }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("DuesUp", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) },
                actions = { IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, "Settings") } },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { adding = true },
                icon = { Icon(Icons.Filled.PersonAdd, null) },
                text = { Text("Add person") },
            )
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        LazyColumn(
            contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 96.dp),
        ) {
            item { Summary(ledgers.orEmpty(), uid) }
            if (needsVerify) item {
                Card(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Verify ${user.email}", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Open the link we emailed you. Until then, people who added you by email won't show up here.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Row {
                            TextButton(onClick = {
                                scope.launch {
                                    runCatching { user.reload().await(); user.getIdToken(true).await() }
                                    onUserChanged()
                                    if (!user.isEmailVerified) snack.showSnackbar("Not verified yet")
                                }
                            }) { Text("I've verified") }
                            TextButton(onClick = {
                                user.sendEmailVerification()
                                scope.launch { snack.showSnackbar("Verification email sent") }
                            }) { Text("Resend email") }
                        }
                    }
                }
            }
            when {
                ledgers == null -> item {
                    Row(Modifier.fillMaxWidth().padding(48.dp), horizontalArrangement = Arrangement.Center) {
                        CircularProgressIndicator()
                    }
                }
                ledgers.isEmpty() -> item {
                    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("No one here yet", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Add a friend to start tracking what you gave and got. Add their email so they see the same balance on their phone.",
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
                else -> {
                    if (ledgers.size > 6) item {
                        OutlinedTextField(
                            query, { query = it },
                            placeholder = { Text("Search people") },
                            leadingIcon = { Icon(Icons.Outlined.Search, null) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                    val shown = ledgers.filter { query.isBlank() || it.otherName(uid).contains(query.trim(), ignoreCase = true) }
                    items(shown, key = { it.id }) { l ->
                        PersonRow(l, uid) { onOpen(l.id) }
                        HorizontalDivider(Modifier.padding(start = 76.dp))
                    }
                }
            }
        }
    }

    if (adding) PersonDialog(
        title = "Add person",
        initialName = "", initialEmail = "", emailEditable = true,
        onDismiss = { adding = false },
        onSave = { n, e -> adding = false; onAdd(n, e) },
    )
}

@Composable
private fun Summary(ledgers: List<Ledger>, uid: String) {
    val get = ledgers.sumOf { maxOf(0L, it.myNet(uid)) }
    val give = ledgers.sumOf { maxOf(0L, -it.myNet(uid)) }
    Card(
        Modifier.fillMaxWidth().padding(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Row(Modifier.padding(vertical = 20.dp)) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("You'll get", style = MaterialTheme.typography.labelLarge)
                Text(Money.format(get), style = MaterialTheme.typography.headlineSmall, color = getColor, fontWeight = FontWeight.SemiBold)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("You'll give", style = MaterialTheme.typography.labelLarge)
                Text(Money.format(give), style = MaterialTheme.typography.headlineSmall, color = giveColor, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun PersonRow(l: Ledger, uid: String, onClick: () -> Unit) {
    val net = l.myNet(uid)
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { Avatar(l.otherName(uid)) },
        headlineContent = { Text(l.otherName(uid), fontWeight = FontWeight.Medium) },
        supportingContent = { Text(l.status(uid), style = MaterialTheme.typography.bodySmall, maxLines = 1) },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                if (net == 0L) {
                    Text("Settled", color = MaterialTheme.colorScheme.outline)
                } else {
                    Text(
                        Money.format(abs(net), l.currency), fontWeight = FontWeight.SemiBold,
                        color = if (net > 0) getColor else giveColor,
                    )
                    Text(
                        if (net > 0) "you'll get" else "you'll give",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (net > 0) getColor else giveColor,
                    )
                }
            }
        },
    )
}

@Composable
fun PersonDialog(
    title: String,
    initialName: String,
    initialEmail: String,
    emailEditable: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String?) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var email by remember { mutableStateOf(initialEmail) }
    val emailOk = email.isBlank() || EMAIL_RE.matches(email.trim())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    email, { email = it }, label = { Text("Their email (optional)") }, singleLine = true,
                    enabled = emailEditable,
                    isError = !emailOk,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    supportingText = {
                        Text("When they sign in to DuesUp with this email, they'll see the same balance and entries.")
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name.trim(), email.trim().ifEmpty { null }) },
                enabled = name.isNotBlank() && emailOk,
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
