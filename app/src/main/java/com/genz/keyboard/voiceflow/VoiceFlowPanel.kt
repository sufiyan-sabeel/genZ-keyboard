package com.genz.keyboard.voiceflow

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.genz.keyboard.KeyPalette
import com.genz.keyboard.KeyboardActions
import com.genz.keyboard.VoiceInput
import com.genz.keyboard.PillButton
import com.genz.keyboard.panelSurface
import com.genz.keyboard.tr
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * Голосовая панель VoiceFlow: запись с волной и таймером, расшифровка, экран проверки текста.
 * Всё живёт внутри высоты клавиатуры — ничего не открывается поверх других приложений.
 */
@Composable
internal fun VoiceFlowPanel(
    flow: VoiceFlowController,
    palette: KeyPalette,
    font: FontFamily,
    languageTag: String,
    systemVoice: VoiceInput? = null,
    actions: KeyboardActions? = null
) {
    val levels = remember { mutableStateListOf<Float>() }
    val context = androidx.compose.ui.platform.LocalContext.current
    val edit = remember(flow) { VoiceEditSession(context, flow.aiKeys) }
    var editing by remember { mutableStateOf(false) }
    var intro by remember { mutableStateOf(!VoiceFlowPrefs.onboardingSeen(context)) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(flow.recording) {
        if (flow.recording) {
            levels.clear()
            while (true) {
                levels.add(flow.capture.level)
                if (levels.size > 48) levels.removeAt(0)
                delay(90)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .panelSurface(palette)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!editing) {
                SmallIconButton(
                    Icons.Outlined.Edit,
                    tr("Голосовая правка выделенного текста"),
                    palette,
                    font
                ) { edit.open(); editing = true }
                Spacer(Modifier.width(6.dp))
            }
            Text(
                tr("VoiceFlow"),
                color = palette.onLetter,
                fontFamily = font,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp
            )
            Spacer(Modifier.width(8.dp))
            if (flow.config.ramblerMode) {
                Spacer(Modifier.width(8.dp))
                Text(
                    tr("Rambler"),
                    color = palette.accent,
                    fontFamily = font,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 12.sp
                )
            }
            Text(
                flow.engineLabel.ifEmpty { tr("Голос") },
                color = palette.muted,
                fontFamily = font,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        when {
            intro -> IntroBody(palette, font) { intro = false; VoiceFlowPrefs.markOnboardingSeen(context) }
            editing -> EditBody(edit, palette, font, scope) { editing = false; edit.close() }
            flow.config.engine == VoiceEngineKind.SYSTEM ->
                SystemEngineBody(flow, systemVoice, actions, palette, font, languageTag)
            flow.showHistory -> HistoryBody(flow, palette, font)
            flow.phase == VoiceFlowController.Phase.RESULT -> ResultBody(flow, palette, font)
            else -> RecorderBody(flow, palette, font, levels.toList(), languageTag)
        }
    }
}

@Composable
private fun RecorderBody(
    flow: VoiceFlowController,
    palette: KeyPalette,
    font: FontFamily,
    levels: List<Float>,
    languageTag: String
) {
    val busy = flow.busy
    val recording = flow.recording

    val mode = RecordingMode.from(flow.config.recordingMode)
    val locked = mode == RecordingMode.LOCK && recording
    Box(
        modifier = Modifier
            .size(96.dp)
            .graphicsLayer {
                val s = if (recording) 1f + flow.capture.level * 0.16f else 1f
                scaleX = s
                scaleY = s
            }
            .clip(RoundedCornerShape(50))
            .background(if (recording) palette.accent else palette.func)
            .then(
                if (mode == RecordingMode.HOLD) {
                    // «держи и говори»: запись идёт, пока палец на кнопке
                    Modifier.pointerInput(flow, languageTag) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            when (RecordingGesture.onHoldStart(mode, flow.recording)) {
                                RecordingGesture.Action.START -> flow.start(languageTag)
                                else -> {}
                            }
                            val up = waitForUpOrCancellation()
                            when (RecordingGesture.onRelease(mode, flow.recording)) {
                                RecordingGesture.Action.STOP -> flow.stopAndTranscribe()
                                else -> {}
                            }
                            up?.consume()
                        }
                    }
                } else {
                    Modifier.clickable {
                        when {
                            flow.busy -> flow.cancel()
                            flow.paused -> flow.resume()
                            recording -> flow.stopAndTranscribe()
                            else -> flow.start(languageTag)
                        }
                    }
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = when {
                busy -> Icons.Outlined.Close
                recording && flow.paused -> Icons.Outlined.PlayArrow
                recording -> Icons.Outlined.Stop
                else -> Icons.Outlined.Mic
            },
            contentDescription = tr(
                when {
                    busy -> "Отменить"
                    recording && flow.paused -> "Продолжить запись"
                    recording -> "Закончить запись"
                    else -> "Начать запись"
                }
            ),
            tint = if (recording) palette.onAccent else palette.onFunc,
            modifier = Modifier.size(40.dp)
        )
    }

    if (recording || levels.isNotEmpty()) {
        Canvas(modifier = Modifier.fillMaxWidth().height(38.dp)) {
            val barWidth = size.width / 56f
            levels.forEachIndexed { i, level ->
                val h = (size.height * (0.12f + level.coerceIn(0f, 1f) * 0.88f))
                val x = i * barWidth
                drawRoundRect(
                    color = palette.accent,
                    topLeft = androidx.compose.ui.geometry.Offset(x, (size.height - h) / 2f),
                    size = androidx.compose.ui.geometry.Size(barWidth * 0.6f, h),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth * 0.3f)
                )
            }
        }
    } else {
        Spacer(Modifier.height(38.dp))
    }

    Text(
        when {
            busy -> tr("{0}%", (flow.progress * 100).toInt())
            recording -> if (flow.paused) tr("{0} · пауза", formatDuration(flow.capture.elapsedMs)) else formatDuration(flow.capture.elapsedMs)
            else -> ""
        },
        color = if (recording) palette.accent else palette.muted,
        fontFamily = font,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 18.sp
    )

    Text(
        flow.error ?: flow.status,
        color = if (flow.error != null) palette.accent else palette.muted,
        fontFamily = font,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center
    )

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        when {
            recording -> {
                PillButton(tr("Готово"), palette.accent, palette.onAccent, font) { flow.stopAndTranscribe() }
                if (flow.paused) {
                    PillButton(tr("Продолжить"), palette.func, palette.onFunc, font) { flow.resume() }
                } else {
                    PillButton(tr("Пауза"), palette.func, palette.onFunc, font) { flow.pause() }
                }
                PillButton(tr("Отмена"), palette.func, palette.onFunc, font) { flow.cancel() }
            }
            busy -> PillButton(tr("Отмена"), palette.func, palette.onFunc, font) { flow.cancel() }
            flow.error != null -> {
                PillButton(tr("Повторить"), palette.accent, palette.onAccent, font) { flow.retry() }
                PillButton(tr("Закрыть"), palette.func, palette.onFunc, font) { flow.reset() }
            }
            flow.canUndo -> {
                PillButton(tr("Вернуть как было"), palette.func, palette.onFunc, font) { flow.undoLastInsert() }
            }
            flow.hasHistory -> {
                PillButton(tr("Последняя расшифровка"), palette.func, palette.onFunc, font) { flow.restoreLast() }
                PillButton(tr("История"), palette.func, palette.onFunc, font) { flow.openHistory() }
            }
        }
    }
}

@Composable
private fun ResultBody(flow: VoiceFlowController, palette: KeyPalette, font: FontFamily) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (flow.showOriginal) tr("Как распознано") else tr("После чистки"),
                color = palette.muted,
                fontFamily = font,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
            Spacer(Modifier.width(8.dp))
            if (flow.original.isNotBlank() && flow.original.trim() != flow.cleaned.trim()) {
                Text(
                    if (flow.showOriginal) tr("показать чистый") else tr("показать исходный"),
                    color = palette.accent,
                    fontFamily = font,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    modifier = Modifier.clickable { flow.toggleOriginal() }
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(palette.panel)
                .padding(10.dp)
        ) {
            BasicTextField(
                value = flow.draft,
                onValueChange = { flow.draft = it },
                textStyle = TextStyle(color = palette.onLetter, fontFamily = font, fontSize = 14.sp),
                cursorBrush = SolidColor(palette.accent),
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            )
        }

        flow.cleanupNote?.let {
            Text(it, color = palette.muted, fontFamily = font, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PillButton(tr("Вставить"), palette.accent, palette.onAccent, font) { flow.insert() }
            SmallIconButton(Icons.Outlined.Refresh, tr("Повторить"), palette, font) { flow.retry() }
            SmallIconButton(Icons.Outlined.ContentCopy, tr("Копировать"), palette, font) { flow.copyDraft() }
            SmallIconButton(Icons.Outlined.Close, tr("Закрыть"), palette, font) { flow.reset() }
        }
    }
}

/**
 * Системный движок внутри панели VoiceFlow: запись и распознавание делает служба телефона,
 * панель показывает её состояние и даёт путь в настройки. Так голосовой ввод выглядит одинаково
 * при любом движке, а прежнее поведение не меняется.
 */
@Composable
private fun SystemEngineBody(
    flow: VoiceFlowController,
    voice: VoiceInput?,
    actions: KeyboardActions?,
    palette: KeyPalette,
    font: FontFamily,
    languageTag: String
) {
    val listening = voice?.listening == true
    Box(
        modifier = Modifier
            .size(96.dp)
            .graphicsLayer {
                val s = if (listening) 1f + (voice?.rms ?: 0f).coerceIn(0f, 10f) / 10f * 0.16f else 1f
                scaleX = s
                scaleY = s
            }
            .clip(RoundedCornerShape(50))
            .background(if (listening) palette.accent else palette.func)
            .clickable {
                if (voice?.permissionGranted == false) actions?.requestMicPermission() else actions?.toggleVoice()
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (listening) Icons.Outlined.Stop else Icons.Outlined.Mic,
            contentDescription = null,
            tint = if (listening) palette.onAccent else palette.onFunc,
            modifier = Modifier.size(40.dp)
        )
    }

    Text(
        voice?.partial?.takeIf { it.isNotEmpty() } ?: voice?.status ?: tr("Нажмите на микрофон и говорите"),
        color = if (voice?.partial?.isNotEmpty() == true) palette.accent else palette.muted,
        fontFamily = font,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center
    )

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (voice?.permissionGranted == false) {
            PillButton(tr("Разрешить микрофон"), palette.accent, palette.onAccent, font) {
                actions?.requestMicPermission()
            }
        } else if (voice?.needsFallback == true) {
            PillButton(tr("Другой голосовой ввод"), palette.func, palette.onFunc, font) {
                actions?.openVoiceFallback()
            }
        }
        if (flow.hasHistory) {
            PillButton(tr("История"), palette.func, palette.onFunc, font) { flow.openHistory() }
        }
        PillButton(tr("Настроить"), palette.func, palette.onFunc, font) { actions?.openSettings() }
    }
}

/** Список последних расшифровок: нажатие возвращает текст на экран результата, но не вставляет его. */
@Composable
private fun HistoryBody(flow: VoiceFlowController, palette: KeyPalette, font: FontFamily) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            tr("История расшифровок"),
            color = palette.onLetter,
            fontFamily = font,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 13.sp
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val items = flow.historyItems
            if (items.isEmpty()) {
                Text(
                    tr("История пуста. Включите «Помнить последнюю расшифровку» в настройках голоса"),
                    color = palette.muted,
                    fontFamily = font,
                    fontSize = 12.sp
                )
            } else {
                items.forEach { item ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.func)
                            .clickable { flow.restoreFrom(item) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            item,
                            color = palette.onFunc,
                            fontFamily = font,
                            fontSize = 13.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PillButton(tr("Закрыть"), palette.accent, palette.onAccent, font) { flow.closeHistory() }
            if (flow.historyItems.isNotEmpty()) {
                PillButton(tr("Очистить историю"), palette.func, palette.onFunc, font) { flow.clearHistory() }
            }
        }
    }
}

@Composable
private fun SmallIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    palette: KeyPalette,
    font: FontFamily,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.func)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = label, tint = palette.onFunc, modifier = Modifier.size(20.dp))
    }
}

private fun formatDuration(ms: Long): String {
    val total = (abs(ms) / 1000).toInt()
    val m = total / 60
    val s = total % 60
    return "%d:%02d".format(m, s)
}

/**
 * Экран голосовой правки: выделенный текст и кнопки-операции. ИИ запускается только по нажатию,
 * результат показывается рядом с исходным, и заменяется только по «Заменить».
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun EditBody(
    edit: VoiceEditSession,
    palette: KeyPalette,
    font: FontFamily,
    scope: CoroutineScope,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (edit.selection.isBlank()) {
            Text(
                tr("Выделите текст в поле, потом вернитесь сюда — подскажите, что с ним сделать"),
                color = palette.muted,
                fontFamily = font,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
            PillButton(tr("Закрыть"), palette.func, palette.onFunc, font, onClose)
            return@Column
        }

        Text(
            edit.selection.take(120) + if (edit.selection.length > 120) "…" else "",
            color = palette.onLetter,
            fontFamily = font,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )

        val ops = listOf(
            EditOperation.SHORTER to tr("Короче"),
            EditOperation.FIX_GRAMMAR to tr("Грамматика"),
            EditOperation.PROFESSIONAL to tr("Деловой"),
            EditOperation.FRIENDLY to tr("Дружелюбный"),
            EditOperation.BULLETS to tr("Список"),
            EditOperation.SUMMARIZE to tr("Суть")
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            ops.forEach { (op, label) ->
                val active = edit.operation == op && !edit.busy
                PillButton(
                    label,
                    if (active) palette.accent else palette.func,
                    if (active) palette.onAccent else palette.onFunc,
                    font
                ) { if (!edit.busy) scope.launch { edit.run(op) } }
            }
        }

        when {
            edit.busy -> Text(tr("Привожу в порядок…"), color = palette.muted, fontFamily = font, fontSize = 13.sp)
            edit.result?.canReplace == true -> {
                Text(
                    edit.result!!.edited,
                    color = palette.onLetter,
                    fontFamily = font,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(tr("Заменить"), palette.accent, palette.onAccent, font) {
                        if (edit.replace()) onClose()
                    }
                    PillButton(tr("Отмена"), palette.func, palette.onFunc, font, onClose)
                }
            }
            edit.error != null -> {
                Text(edit.error!!, color = palette.accent, fontFamily = font, fontSize = 12.sp, textAlign = TextAlign.Center)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(tr("Закрыть"), palette.func, palette.onFunc, font, onClose)
                }
            }
            else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(tr("Закрыть"), palette.func, palette.onFunc, font, onClose)
            }
        }
    }
}

/** Вводный экран: что такое естественная диктовка и что происходит с данными. */
@Composable
private fun IntroBody(palette: KeyPalette, font: FontFamily, onDone: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            tr("Говорите как обычно"),
            color = palette.onLetter,
            fontFamily = font,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 16.sp
        )
        listOf(
            tr("Уберу лишнее") to tr("Паузы, «э-э» и повторы слов уходят сами"),
            tr("Поправлю словами") to tr("Скажите «сделай короче» — и я поправлю выделенный текст"),
            tr("Смешивайте языки") to tr("Говорите как привыкли: русский, английский, вперемешку")
        ).forEach { (title, sub) ->
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(title, color = palette.onLetter, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(sub, color = palette.muted, fontFamily = font, fontSize = 12.sp)
            }
        }
        Text(
            tr("Распознавание идёт на телефоне. Текст уходит в интернет только если вы сами включили облачный движок или ключ ИИ"),
            color = palette.muted,
            fontFamily = font,
            fontSize = 11.sp,
            textAlign = TextAlign.Center
        )
        PillButton(tr("Начать"), palette.accent, palette.onAccent, font, onDone)
    }
}
