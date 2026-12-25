package com.genz.keyboard

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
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
    val map = UserVariants.map
    // null — диалог закрыт; "" — добавление; иначе — правка этой клавиши
    var editing by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SettingsSection(tr("Свои символы при удержании")) {
            ActionItem(
                Icons.Rounded.Add,
                tr("Добавить символы"),
                tr("Например: d = $ ₽ € — первый символ станет подписью на клавише"),
                onClick = { editing = "" }
            )
            map.forEach { (key, symbols) ->
                ActionItem(
                    Icons.Rounded.Edit,
                    UserVariants.formatSpec(mapOf(key to symbols)),
                    tr("Нажмите, чтобы изменить набор"),
                    onClick = { editing = key }
                )
                ActionItem(
                    Icons.Rounded.Close,
                    tr("Убрать «{0}»", key),
                    tr("Вернуть стандартные символы для этой клавиши"),
                    onClick = { UserVariants.removeKey(context, key) }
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
        if (map.isNotEmpty()) {
            ActionItem(
                Icons.Rounded.Close,
                tr("Убрать все свои наборы"),
                tr("Вернуть стандартные символы при удержании"),
                onClick = { UserVariants.save(context, emptyMap()) }
            )
        }
    }

    val open = editing
    if (open != null) {
        val existing = if (open.isNotEmpty()) map[open] else null
        TextInputDialog(
            title = if (existing != null) "Изменить набор" else "Добавить символы",
            initial = if (existing != null) UserVariants.formatSpec(mapOf(open to existing)) else "",
            hint = "d = $ ₽ €",
            onDismiss = { editing = null },
            onDone = { value ->
                when (val error = UserVariants.validate(value)) {
                    null -> {
                        val parsed = UserVariants.parseSpec(value)
                        val key = parsed.keys.firstOrNull()
                        if (key != null) {
                            // если клавишу переименовали при правке — старый набор убираем
                            if (open.isNotEmpty() && open != key) UserVariants.removeKey(context, open)
                            UserVariants.upsert(context, key, parsed.getValue(key))
                        }
                        editing = null
                    }
                    else -> {
                        Toast.makeText(context, specErrorText(error), Toast.LENGTH_LONG).show()
                        editing = null
                    }
                }
            }
        )
    }
}

private fun specErrorText(error: UserVariants.SpecError): String = when (error) {
    UserVariants.SpecError.EMPTY -> tr("Введите клавишу и символы, например: d = $ ₽ €")
    UserVariants.SpecError.NO_EQUALS -> tr("Нужен знак равно: d = $ ₽ €")
    UserVariants.SpecError.BAD_KEY -> tr("Клавиша — одна буква или цифра, например: d")
    UserVariants.SpecError.NO_SYMBOLS -> tr("Добавьте хотя бы один символ после знака равно")
}
