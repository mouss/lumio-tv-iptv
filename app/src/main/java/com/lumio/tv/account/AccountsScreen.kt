package com.lumio.tv.account

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text

private val Background = Color(0xFF101424)
private val RowBackground = Color(0xFF1E2A4A)
private val SelectedBackground = Color(0xFF2B3A63)
private val Accent = Color(0xFFFFB32E)
private val Muted = Color(0xFFB0B8CC)

/** Une ligne de l'écran Comptes : le compte et ce qu'on en montre (jamais d'identifiant). */
data class AccountRow(val id: String, val label: String, val detail: String, val active: Boolean)

private const val ADD_KEY = "add"

/**
 * Écran Comptes : la liste des abonnements enregistrés sur la box.
 * OK sur un compte le rend actif (accueil, catalogues, favoris et reprises changent avec lui) ;
 * appui long propose de le supprimer avec toutes ses données.
 */
@Composable
fun AccountsScreen(
    rows: List<AccountRow>,
    onUse: (String) -> Unit,
    onAdd: () -> Unit,
    onDelete: (String) -> Unit,
) {
    var confirming by remember { mutableStateOf<AccountRow?>(null) }
    // Ligne qui reçoit le focus : le compte actif à l'ouverture, la voisine après une suppression.
    var focusKey by remember { mutableStateOf(rows.firstOrNull { it.active }?.id ?: rows.firstOrNull()?.id ?: ADD_KEY) }
    val target = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    Box(Modifier.fillMaxSize().background(Background)) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 96.dp, vertical = 48.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Comptes", color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Bold)
            Text(
                "OK : utiliser ce compte · appui long sur OK : supprimer le compte et ses données",
                color = Muted,
                fontSize = 18.sp,
            )
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp),
                modifier = Modifier.width(980.dp),
            ) {
                itemsIndexed(rows, key = { _, row -> row.id }) { index, row ->
                    AccountLine(
                        title = row.label,
                        detail = row.detail,
                        active = row.active,
                        onClick = { onUse(row.id) },
                        onLongClick = { confirming = row },
                        modifier = if (row.id == focusKey) Modifier.focusRequester(target) else Modifier,
                    )
                }
                item(key = ADD_KEY) {
                    AccountLine(
                        title = "+ Ajouter un compte",
                        detail = "Xtream ou lien M3U",
                        active = false,
                        onClick = onAdd,
                        onLongClick = null,
                        modifier = if (focusKey == ADD_KEY) Modifier.focusRequester(target) else Modifier,
                    )
                }
            }
        }

        confirming?.let { row ->
            ConfirmDelete(
                row = row,
                onConfirm = {
                    val index = rows.indexOfFirst { it.id == row.id }
                    val remaining = rows.filter { it.id != row.id }
                    focusKey = remaining.getOrNull(index)?.id ?: remaining.getOrNull(index - 1)?.id ?: ADD_KEY
                    confirming = null
                    onDelete(row.id)
                },
                onCancel = {
                    focusKey = row.id
                    confirming = null
                },
            )
        }
    }

    LaunchedEffect(focusKey, rows.size, confirming == null) {
        if (confirming != null) return@LaunchedEffect
        withFrameNanos { }
        focusManager.clearFocus(force = true)
        runCatching { target.requestFocus() }
    }
}

@Composable
private fun AccountLine(
    title: String,
    detail: String,
    active: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = RowBackground,
            contentColor = Color.White,
            focusedContainerColor = SelectedBackground,
            focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, Accent), shape = shape)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 28.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(detail, color = Muted, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (active) Text("● Actif", color = Accent, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * Confirmation de suppression. « Annuler » a le focus par défaut.
 * L'appui long qui ouvre la fenêtre continue d'envoyer OK (répétitions puis relâchement) : on l'ignore,
 * sinon le bouton sélectionné serait déclenché sans que Moussa le veuille. Tout nouvel appui sur OK compte.
 */
@Composable
private fun ConfirmDelete(row: AccountRow, onConfirm: () -> Unit, onCancel: () -> Unit) {
    val cancelFocus = remember { FocusRequester() }
    var armed by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xCC000000))
            .onPreviewKeyEvent { event ->
                val ok = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
                when {
                    // Nouvel appui (pas une répétition de l'appui long) : il compte.
                    ok && event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0 -> {
                        armed = true
                        false
                    }
                    ok && !armed -> {
                        if (event.type == KeyEventType.KeyUp) armed = true
                        true
                    }
                    event.key == Key.Back && event.type == KeyEventType.KeyUp -> {
                        onCancel()
                        true
                    }
                    event.key == Key.Back -> true
                    event.key == Key.DirectionUp || event.key == Key.DirectionDown -> true
                    else -> false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(760.dp)
                .background(RowBackground, RoundedCornerShape(18.dp))
                .padding(36.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text("Supprimer « ${row.label} » ?", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text(
                "Le compte et toutes ses données sur la box seront effacés : catalogue, langues, favoris et reprises." +
                    if (row.active) " Un autre compte deviendra actif." else "",
                color = Muted,
                fontSize = 18.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Button(onClick = onCancel, modifier = Modifier.focusRequester(cancelFocus)) { Text("Annuler", fontSize = 20.sp) }
                Button(onClick = onConfirm) { Text("Supprimer", fontSize = 20.sp) }
            }
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { cancelFocus.requestFocus() }
    }
}
