package app.duesup

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duesup.data.Repo
import app.duesup.ui.AuthScreen
import app.duesup.ui.DuesUpTheme
import app.duesup.ui.HomeScreen
import app.duesup.ui.LedgerScreen
import app.duesup.ui.LocalSnack
import app.duesup.ui.SettingsScreen
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DuesUpTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    App()
                }
            }
        }
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    val configured = remember { FirebaseApp.getApps(ctx).isNotEmpty() }
    if (!configured) {
        NotConfigured()
        return
    }
    val snack = remember { androidx.compose.material3.SnackbarHostState() }
    LaunchedEffect(Unit) { Repo.errors.collect { snack.showSnackbar(it) } }

    val auth = remember { FirebaseAuth.getInstance() }
    var user by remember { mutableStateOf(auth.currentUser) }
    var version by remember { mutableIntStateOf(0) }
    DisposableEffect(auth) {
        val l = FirebaseAuth.AuthStateListener { user = it.currentUser; version++ }
        auth.addAuthStateListener(l)
        onDispose { auth.removeAuthStateListener(l) }
    }

    CompositionLocalProvider(LocalSnack provides snack) {
        val u = user
        if (u == null) AuthScreen()
        else key(u.uid) { SignedIn(u, version) { version++ } }
    }
}

@Composable
private fun SignedIn(user: FirebaseUser, version: Int, onUserChanged: () -> Unit) {
    val repo = remember { Repo() }
    // Reading version makes name/verification changes on the same FirebaseUser object recompose.
    if (version < 0) return
    val myName = user.displayName?.takeIf { it.isNotBlank() } ?: user.email?.substringBefore('@') ?: "Me"
    val ledgers by remember(user.uid) { repo.ledgers(user.uid) }.collectAsStateWithLifecycle(initialValue = null)
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var settings by rememberSaveable { mutableStateOf(false) }

    // A brand-new email account gets its display name a moment after the auth state changes.
    LaunchedEffect(user.uid) {
        if (user.displayName.isNullOrBlank()) {
            delay(1500)
            runCatching { user.reload().await() }
            onUserChanged()
        }
    }
    LaunchedEffect(user.uid, user.isEmailVerified) {
        if (user.isEmailVerified) repo.claimInvites(user.uid, user.email, myName)
    }

    val list = ledgers
    val open = openId?.let { id -> list?.find { it.id == id } }

    when {
        settings -> {
            BackHandler { settings = false }
            SettingsScreen(user, myName, list.orEmpty(), repo, onUserChanged, onBack = { settings = false })
        }
        open != null -> {
            BackHandler { openId = null }
            LedgerScreen(open, user.uid, myName, repo, onBack = { openId = null })
        }
        else -> HomeScreen(
            user = user,
            ledgers = list,
            onOpen = { openId = it },
            onAdd = { name, email -> openId = repo.createLedger(user.uid, myName, name, email) },
            onSettings = { settings = true },
            onUserChanged = onUserChanged,
        )
    }
}

@Composable
private fun NotConfigured() {
    Column(
        Modifier.fillMaxSize().systemBarsPadding().padding(28.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("DuesUp", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
        Text(
            "This build has no Firebase config. Add the GOOGLE_SERVICES_JSON secret to the GitHub repo and rebuild.",
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

@Composable
fun Loading() {
    Box(Modifier.fillMaxSize().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}
