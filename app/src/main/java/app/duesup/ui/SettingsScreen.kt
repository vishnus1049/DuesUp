package app.duesup.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.duesup.BuildConfig
import app.duesup.data.Ledger
import app.duesup.data.Repo
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

const val PRIVACY_URL = "https://github.com/vishnus1049/DuesUp/blob/main/PRIVACY.md"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    user: FirebaseUser,
    myName: String,
    ledgers: List<Ledger>,
    repo: Repo,
    onUserChanged: () -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snack = LocalSnack.current
    var name by remember { mutableStateOf(myName) }
    var confirmDelete by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(20.dp)) {
            Text("Your name", style = MaterialTheme.typography.labelLarge)
            OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
            TextButton(
                enabled = name.isNotBlank() && name.trim() != myName,
                onClick = {
                    val n = name.trim()
                    scope.launch {
                        runCatching { user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(n).build()).await() }
                        repo.updateMyName(user.uid, n, ledgers)
                        onUserChanged()
                        snack.showSnackbar("Name updated")
                    }
                },
            ) { Text("Save name") }
            Text(
                "Your friends see this name on their side.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
            )

            HorizontalDivider(Modifier.padding(vertical = 20.dp))
            Text("Signed in as", style = MaterialTheme.typography.labelLarge)
            Text(user.email ?: "Unknown", style = MaterialTheme.typography.bodyLarge)
            Text(
                if (user.isEmailVerified) "Email verified" else "Email not verified",
                style = MaterialTheme.typography.bodySmall,
                color = if (user.isEmailVerified) getColor else giveColor,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = { FirebaseAuth.getInstance().signOut() }) { Text("Sign out") }

            HorizontalDivider(Modifier.padding(vertical = 20.dp))
            TextButton(onClick = {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_URL))) }
            }) { Text("Privacy policy") }
            TextButton(onClick = { confirmDelete = true }, enabled = !busy) {
                Text("Delete my account", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
            }
            Text(
                "DuesUp ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(top = 20.dp),
            )
        }
    }

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete your account?") },
        text = {
            Text(
                "People only you can see are deleted. Shared records stay with the other person so they keep their history. " +
                    "Your sign-in is removed. This can't be undone."
            )
        },
        confirmButton = {
            TextButton(onClick = {
                confirmDelete = false
                val lastSignIn = user.metadata?.lastSignInTimestamp ?: 0L
                if (System.currentTimeMillis() - lastSignIn > 4 * 60_000L) {
                    scope.launch { snack.showSnackbar("For security, sign out, sign in again, then delete within a few minutes.") }
                    return@TextButton
                }
                busy = true
                scope.launch {
                    try {
                        repo.removeAccountData(user.uid, ledgers)
                        user.delete().await()
                    } catch (_: FirebaseAuthRecentLoginRequiredException) {
                        snack.showSnackbar("For security, sign out, sign in again, then delete.")
                    } catch (e: Exception) {
                        snack.showSnackbar(e.localizedMessage ?: "Couldn't delete account")
                    }
                    busy = false
                }
            }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
}
