package com.genz.keyboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * Экран «Свои символы при удержании»: для любой буквы задаётся свой набор символов.
 * Первый символ — главный, он и подписан на клавише.
 */
@Composable
internal fun UserVariantsPage(settings: KeyboardSettings) {
    val context = LocalContext.current
    var map by remember { mutableStateOf(UserVariants.map) }
    var adding by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SettingsSection(tr("Свои символы при удержании")) {
            ActionItem(
                Icons.Rounded.Add,
                tr("Добавить символы"),
                tr("Например: d = $ ₽ € — первый символ станет подписью на клавише"),
                onClick = { adding = true }
            )
            map.forEach { (key, symbols) ->
                ActionItem(
                    Icons.Rounded.Close,
                    "$key → ${symbols.joinToString(" ")}",
                    tr("Нажмите, чтобы убрать"),
                    onClick = {
                        val next = map - key
                        map = next
                        UserVariants.save(context, next)
                    }
                )
            }
            if (map.isEmpty()) {
                ActionItem(
                    Icons.Rounded.Add,
                    tr("Пока пусто"),
                    tr("Свои наборы важнее каталога и плагинов: удерживайте клавишу, чтобы выбрать символ"),
                    onClick = {},
                    interactive = false
                )
            }
        }
    }

    if (adding) {
        TextInputDialog(
            title = "Добавить символы",
            initial = "",
            hint = "d = $ ₽ €",
            onDismiss = { adding = false },
            onDone = { value ->
                val parsed = UserVariants.parseSpec(value)
                if (parsed.isNotEmpty()) {
                    val next = map + parsed
                    map = next
                    UserVariants.save(context, next)
                }
                adding = false
            }
        )
    }
}
