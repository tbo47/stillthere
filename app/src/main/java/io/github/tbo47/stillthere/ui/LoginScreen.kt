package io.github.tbo47.stillthere.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * What the app shows instead of the map while no OpenStreetMap account is connected: everything
 * it does ends in an upload, so there is nothing to do without one.
 *
 * @param configured false for a build without an OAuth client id, which cannot log in at all.
 *   That is a matter for whoever built it; such a build may be looked at without an account.
 * @param busy the browser has come back from the login page and the app is fetching the token
 */
@Composable
fun LoginScreen(
    configured: Boolean,
    busy: Boolean,
    onLogin: () -> Unit,
    onSignUp: () -> Unit,
    onLookAround: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 48.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Still There", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(12.dp))
            Text(
                "Walk past the shops and cafés around you, confirm the ones that are still there " +
                    "and fix what has changed – directly in OpenStreetMap.",
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "Everything you confirm or change is saved to OpenStreetMap under your name, so the app " +
                    "needs your OpenStreetMap account before it can do anything.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(28.dp))
            when {
                busy -> {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text("Logging in…", style = MaterialTheme.typography.bodyLarge)
                }
                configured -> {
                    Button(onClick = onLogin, modifier = Modifier.widthIn(min = 260.dp)) {
                        Text("Log in to OpenStreetMap")
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onSignUp, modifier = Modifier.widthIn(min = 260.dp)) {
                        Text("Create an account")
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "New to OpenStreetMap? Create the account in the browser, confirm the e-mail " +
                            "you get, then come back here and log in.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                else -> {
                    Text(
                        LOGIN_SETUP_HELP,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(16.dp))
                    TextButton(onClick = onLookAround) { Text("Look around without logging in") }
                    Text(
                        "Nothing can be uploaded from this build.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
