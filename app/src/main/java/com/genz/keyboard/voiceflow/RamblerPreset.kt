package com.genz.keyboard.voiceflow

/**
 * Режим Rambler — пресет над уже существующей диктовкой, а не новый движок.
 *
 * Включённый режим задаёт естественную диктовку: чистка, заглавные и точка, самокоррекция,
 * точная расшифровка выключена. Ручные настройки при этом не теряются: выключил режим —
 * вернулось то, что было выбрано руками.
 */
object RamblerPreset {

    /** Что реально применяется к тексту с учётом пресета. */
    data class Effective(
        val exact: Boolean,
        val naturalPunctuation: Boolean,
        val spokenPunctuation: Boolean
    )

    fun resolve(config: VoiceFlowConfig): Effective = if (config.ramblerMode) {
        Effective(exact = false, naturalPunctuation = true, spokenPunctuation = config.spokenPunctuation)
    } else {
        Effective(
            exact = config.exactWording,
            naturalPunctuation = config.naturalPunctuation,
            spokenPunctuation = config.spokenPunctuation
        )
    }
}
