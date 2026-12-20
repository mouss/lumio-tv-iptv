package com.lumio.tv.account

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.lumio.tv.m3u.M3uHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Background = Color(0xFF101424)
private val FieldBackground = Color(0xFF1E2A4A)
private val Accent = Color(0xFFFFB32E)
private val Muted = Color(0xFFB0B8CC)

private sealed interface AccountUiState {
    data object Idle : AccountUiState
    data object Checking : AccountUiState
    data class Failed(val message: String) : AccountUiState
    /** [message] : « Connecté, expire le … » ou « Lien M3U valide ». */
    data class Connected(val message: String) : AccountUiState
}

private enum class AccountType { XTREAM, M3U }

/**
 * Écran « Ajouter un compte » : Xtream (serveur, identifiant, mot de passe) ou lien M3U.
 * Les identifiants restent en mémoire le temps de la saisie, puis sont enregistrés chiffrés
 * si le serveur les accepte. Le compte s'ajoute aux autres (étape 16) ; « Continuer » le rend actif.
 */
@Composable
fun AccountScreen(
    /** Nombre de comptes déjà enregistrés (0 au premier lancement). */
    existingCount: Int,
    /** Enregistre le compte accepté par le serveur (appelé hors du fil principal). */
    onSave: (Account) -> Unit,
    onDone: () -> Unit,
) {
    // Volontairement pas rememberSaveable : les identifiants ne doivent pas finir dans un Bundle.
    var type by remember { mutableStateOf(AccountType.XTREAM) }
    var m3uUrl by remember { mutableStateOf("") }
    var server by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var state by remember { mutableStateOf<AccountUiState>(AccountUiState.Idle) }
    val scope = rememberCoroutineScope()

    val serverFocus = remember { FocusRequester() }
    val typeFocus = remember { FocusRequester() }
    val connectFocus = remember { FocusRequester() }
    val continueFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    fun connectM3u() {
        if (state == AccountUiState.Checking) return
        val url = m3uUrl.trim()
        if (url.isEmpty()) {
            state = AccountUiState.Failed("Saisis le lien M3U")
            return
        }
        state = AccountUiState.Checking
        scope.launch {
            val problem = M3uHttp.check(url)
            state = if (problem == null) {
                withContext(Dispatchers.IO) { onSave(M3uAccount(url)) }
                AccountUiState.Connected("Lien M3U valide")
            } else {
                AccountUiState.Failed(problem)
            }
        }
    }

    fun connect() {
        if (type == AccountType.M3U) return connectM3u()
        if (state == AccountUiState.Checking) return
        if (server.isBlank() || username.isBlank() || password.isEmpty()) {
            state = AccountUiState.Failed("Remplis les trois champs")
            return
        }
        state = AccountUiState.Checking
        scope.launch {
            state = when (val result = XtreamAuth.check(server, username.trim(), password)) {
                is AuthResult.Success -> {
                    withContext(Dispatchers.IO) { onSave(result.account) }
                    AccountUiState.Connected("Connecté, ${result.account.expiryLabel()}")
                }
                AuthResult.Refused -> AccountUiState.Failed("Identifiants refusés")
                AuthResult.Unreachable -> AccountUiState.Failed("Serveur injoignable")
                AuthResult.InvalidServer -> AccountUiState.Failed("Adresse du serveur invalide")
                is AuthResult.Inactive -> AccountUiState.Failed("Abonnement inactif (${result.status})")
                is AuthResult.BadResponse -> AccountUiState.Failed(
                    "Réponse inattendue du serveur" + (result.httpCode?.let { " (HTTP $it)" } ?: ""),
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Background),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.width(640.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Ajouter un compte", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold)
            if (existingCount > 0) {
                Text(
                    "S'ajoute ${if (existingCount == 1) "au compte déjà enregistré" else "aux $existingCount comptes déjà enregistrés"}, avec ses propres langues, favoris et reprises",
                    color = Muted,
                    fontSize = 18.sp,
                )
            }

            val current = state
            if (current is AccountUiState.Connected) {
                Text(
                    text = current.message,
                    color = Accent,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                )
                Button(onClick = onDone, modifier = Modifier.focusRequester(continueFocus)) {
                    Text("Continuer", fontSize = 20.sp)
                }
                LaunchedEffect(Unit) {
                    withFrameNanos { }
                    focusManager.clearFocus(force = true)
                    continueFocus.requestFocus()
                }
            } else {
                TypeChoice(
                    type = type,
                    onChange = {
                        type = it
                        if (state is AccountUiState.Failed) state = AccountUiState.Idle
                    },
                    xtreamFocus = typeFocus,
                )
                Spacer(Modifier.height(4.dp))
                if (type == AccountType.M3U) {
                    FieldRow(
                        label = "Lien M3U",
                        placeholder = "http://serveur/get.php?username=…",
                        value = m3uUrl,
                        onValueChange = { m3uUrl = it },
                        keyboardType = KeyboardType.Uri,
                        rowFocus = remember { FocusRequester() },
                    )
                } else {
                FieldRow(
                    label = "Serveur",
                    placeholder = "http://serveur:port",
                    value = server,
                    onValueChange = { server = it },
                    keyboardType = KeyboardType.Uri,
                    rowFocus = serverFocus,
                )
                FieldRow(
                    label = "Identifiant",
                    placeholder = "Ton identifiant",
                    value = username,
                    onValueChange = { username = it },
                    keyboardType = KeyboardType.Text,
                    rowFocus = remember { FocusRequester() },
                )
                FieldRow(
                    label = "Mot de passe",
                    placeholder = "Ton mot de passe",
                    value = password,
                    onValueChange = { password = it },
                    keyboardType = KeyboardType.Password,
                    isPassword = true,
                    rowFocus = remember { FocusRequester() },
                )
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = ::connect,
                    modifier = Modifier.focusRequester(connectFocus),
                ) {
                    Text(
                        if (current == AccountUiState.Checking) "Connexion…" else "Se connecter",
                        fontSize = 20.sp,
                    )
                }
                when (current) {
                    is AccountUiState.Failed ->
                        Text(current.message, color = Accent, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    AccountUiState.Checking ->
                        Text(
                            if (type == AccountType.M3U) "Vérification du lien…" else "Vérification auprès du serveur…",
                            color = Muted,
                            fontSize = 20.sp,
                        )
                    else -> Unit
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        focusManager.clearFocus(force = true)
        typeFocus.requestFocus()
    }
}

/** Choix du type de compte : deux boutons, celui retenu est coché. */
@Composable
private fun TypeChoice(type: AccountType, onChange: (AccountType) -> Unit, xtreamFocus: FocusRequester) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Type", color = Muted, fontSize = 18.sp)
        TypeButton("Xtream Codes", type == AccountType.XTREAM, { onChange(AccountType.XTREAM) }, Modifier.focusRequester(xtreamFocus))
        TypeButton("Lien M3U", type == AccountType.M3U, { onChange(AccountType.M3U) })
    }
}

@Composable
private fun TypeButton(label: String, checked: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(24.dp)
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (checked) Accent else FieldBackground,
            contentColor = if (checked) Background else Color.White,
            focusedContainerColor = if (checked) Accent else FieldBackground,
            focusedContentColor = if (checked) Background else Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = shape),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
    ) {
        Text(
            (if (checked) "✓ " else "") + label,
            fontSize = 20.sp,
            fontWeight = if (checked) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp),
        )
    }
}

/**
 * Champ pilotable à la télécommande : une ligne sélectionnable, OK ouvre le clavier,
 * « Terminé » ou Retour le referme et rend le focus à la ligne.
 * Sans cela, le clavier s'ouvrirait à chaque passage du D-pad sur un champ.
 */
@Composable
private fun FieldRow(
    label: String,
    placeholder: String,
    value: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType,
    rowFocus: FocusRequester,
    isPassword: Boolean = false,
) {
    var editing by remember { mutableStateOf(false) }
    // Vrai quand la saisie est fermée par « Terminé » ou Retour : le focus revient alors sur la ligne.
    // Faux quand on sort du champ au D-pad : le focus est déjà ailleurs.
    var restoreFocus by remember { mutableStateOf(false) }
    val fieldFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val shape = RoundedCornerShape(12.dp)

    if (editing) {
        BackHandler {
            restoreFocus = true
            editing = false
        }
        var fieldHadFocus by remember { mutableStateOf(false) }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 22.sp),
            cursorBrush = SolidColor(Accent),
            visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = keyboardType,
                imeAction = ImeAction.Done,
                autoCorrectEnabled = false,
                capitalization = KeyboardCapitalization.None,
            ),
            keyboardActions = KeyboardActions(onDone = {
                restoreFocus = true
                editing = false
            }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(fieldFocus)
                .onFocusChanged {
                    if (it.isFocused) fieldHadFocus = true
                    else if (fieldHadFocus && editing) editing = false
                },
            decorationBox = { inner ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(FieldBackground, shape)
                        .border(BorderStroke(3.dp, Accent), shape)
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                ) {
                    Text(label, color = Accent, fontSize = 14.sp)
                    inner()
                }
            },
        )
        LaunchedEffect(Unit) {
            fieldFocus.requestFocus()
            keyboard?.show()
        }
    } else {
        Surface(
            onClick = {
                restoreFocus = false
                editing = true
            },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(rowFocus),
            shape = ClickableSurfaceDefaults.shape(shape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = FieldBackground,
                contentColor = Color.White,
                focusedContainerColor = FieldBackground,
                focusedContentColor = Color.White,
            ),
            border = ClickableSurfaceDefaults.border(
                focusedBorder = Border(BorderStroke(3.dp, Accent), shape = shape),
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                Text(label, color = Muted, fontSize = 14.sp)
                Text(
                    text = when {
                        value.isEmpty() -> placeholder
                        isPassword -> "•".repeat(value.length)
                        else -> value
                    },
                    color = if (value.isEmpty()) Muted else Color.White,
                    fontSize = 22.sp,
                )
            }
        }
        // Après la saisie, le focus revient sur la ligne (avec sa surbrillance).
        LaunchedEffect(Unit) {
            keyboard?.hide()
            if (restoreFocus) {
                withFrameNanos { }
                focusManager.clearFocus(force = true)
                rowFocus.requestFocus()
            }
        }
    }
}
