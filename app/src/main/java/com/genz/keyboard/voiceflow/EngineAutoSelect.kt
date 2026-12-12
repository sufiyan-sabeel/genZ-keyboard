package com.genz.keyboard.voiceflow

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
        val enoughMemory: Boolean
    ) {
        val usable: Boolean get() = installed && enoughMemory
    }

    fun choose(candidates: List<Candidate>): Candidate? =
        candidates.firstOrNull { it.usable }

    /** Человеческая причина, когда ничего не готово. */
    fun explain(candidates: List<Candidate>): String {
        if (candidates.isEmpty()) return "Нет ни одной поддерживаемой модели"
        val installedAny = candidates.any { it.installed }
        return when {
            !installedAny -> "Ни одна модель не скачана"
            candidates.none { it.enoughMemory } -> "Для скачанных моделей не хватает памяти"
            else -> "Нет готового движка"
        }
    }
}
