package com.genz.keyboard.voiceflow

import com.genz.keyboard.tr

/**
 * Правило выбора движка в режиме «Авто».
 *
 * Чистая логика без Android: контроллер собирает список кандидатов (что установлено и где хватает
 * памяти), а решение принимает эта функция. Так его можно покрыть тестом.
 *
 * Порядок: sherpa-onnx, затем whisper.cpp, внутри движка — модели по порядку каталога (от лёгкой к
 * тяжёлой). Ничего не скачивается и в облако не уходит: если готового кандидата нет, возвращается null
 * и пользователь видит причину.
 */
object EngineAutoSelect {

    data class Candidate(
        val engine: VoiceEngineKind,
        val modelId: String,
        val installed: Boolean,
        val enoughMemory: Boolean,
        /** Модель знает запрошенный язык (или язык не задан). */
        val supportsLanguage: Boolean = true,
        /** Движок есть в этой сборке для этого ABI. */
        val supportedAbi: Boolean = true
    ) {
        val usable: Boolean get() = installed && enoughMemory && supportsLanguage && supportedAbi
    }

    fun choose(candidates: List<Candidate>): Candidate? =
        candidates.firstOrNull { it.usable }

    /** Человеческая причина, когда ничего не готово. */
    fun explain(candidates: List<Candidate>): String {
        if (candidates.isEmpty()) return tr("Нет ни одной поддерживаемой модели")
        val installedAny = candidates.any { it.installed }
        return when {
            candidates.none { it.supportedAbi } -> tr("Движки недоступны на этом устройстве")
            !installedAny -> tr("Ни одна модель не скачана")
            candidates.filter { it.installed }.none { it.supportsLanguage } ->
                tr("Скачанные модели не поддерживают выбранный язык")
            candidates.filter { it.installed }.none { it.enoughMemory } ->
                tr("Для скачанных моделей не хватает памяти")
            else -> tr("Нет готового движка")
        }
    }
}
