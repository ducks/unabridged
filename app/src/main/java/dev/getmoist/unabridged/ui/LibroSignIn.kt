package dev.getmoist.unabridged.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.getmoist.unabridged.R
import dev.getmoist.unabridged.library.app

@Composable
internal fun LibroSignIn() {
    val account = LocalContext.current.app.libro
    val state by account.state.collectAsStateWithLifecycle()
    var showForm by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.experimental), style = MaterialTheme.typography.titleMedium)
        if (state.saved) Text(stringResource(R.string.session))
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (state.message.isNotEmpty())
            Text(state.message, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        if (state.saved || state.needsReset) {
            if (state.saved)
                Button(
                    shape = androidx.compose.ui.graphics.RectangleShape,
                    onClick = account::checkAccess,
                    enabled = !state.busy,
                ) {
                    Text(stringResource(R.string.check))
                }
            OutlinedButton(
                shape = androidx.compose.ui.graphics.RectangleShape,
                onClick = account::disconnect,
                enabled = !state.busy,
            ) {
                Text(
                    if (state.needsReset) stringResource(R.string.reset)
                    else stringResource(R.string.disconnect)
                )
            }
        } else {
            Button(
                shape = androidx.compose.ui.graphics.RectangleShape,
                onClick = { showForm = true },
                enabled = !state.busy,
            ) {
                Text(stringResource(R.string.sign_in_libro))
            }
        }
    }
    if (!showForm) return
    // Deliberately exclude credentials from saved instance state.
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    AlertDialog(
        containerColor = Paper,
        shape = androidx.compose.ui.graphics.RectangleShape,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        onDismissRequest = { showForm = false },
        title = { Text(stringResource(R.string.sign_in_libro)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.notice))
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text(stringResource(R.string.email)) },
                    singleLine = true,
                    keyboardOptions =
                        KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            autoCorrectEnabled = false,
                        ),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.password)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions =
                        KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            autoCorrectEnabled = false,
                        ),
                )
            }
        },
        confirmButton = {
            Button(
                shape = androidx.compose.ui.graphics.RectangleShape,
                enabled = !state.busy && email.isNotBlank() && password.isNotEmpty(),
                onClick = {
                    account.login(email.trim(), password)
                    password = ""
                    email = ""
                    showForm = false
                },
            ) {
                Text(stringResource(R.string.login))
            }
        },
        dismissButton = {
            TextButton(onClick = { showForm = false }) { Text(stringResource(R.string.cancel)) }
        },
    )
}
