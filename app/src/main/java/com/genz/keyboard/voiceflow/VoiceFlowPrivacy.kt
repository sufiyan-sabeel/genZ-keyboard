package com.genz.keyboard.voiceflow

import java.net.URI

/**
 * What VoiceFlow may do in the field the keyboard is typing into right now.
 *
 * Pure rules with no Android dependency, so they are covered by plain JVM tests.
 *
 * - PASSWORD: a password field. Nothing is recorded at all, on any engine.
 * - PRIVATE: incognito (the manual switch, or a field that asked for no personalised learning).
 *   Dictation stays on the phone: no cloud recognition, no AI clean-up, nothing written to disk.
 * - OPEN: everything the user enabled in VoiceFlow settings.
 */
object VoiceFlowPrivacy {

    enum class Mode { OPEN, PRIVATE, PASSWORD }

    fun mode(isPasswordField: Boolean, isIncognito: Boolean): Mode = when {
        isPasswordField -> Mode.PASSWORD
        isIncognito -> Mode.PRIVATE
        else -> Mode.OPEN
    }

    fun allowsRecording(mode: Mode): Boolean = mode != Mode.PASSWORD

    /** Audio or text may leave the phone (cloud recognition, AI clean-up). */
    fun allowsNetwork(mode: Mode): Boolean = mode == Mode.OPEN

    /** History and the saved draft may be written to storage. */
    fun allowsPersistence(mode: Mode): Boolean = mode == Mode.OPEN

    fun effectiveCleanup(mode: Mode, requested: CleanupMode): CleanupMode =
        if (requested == CleanupMode.AI && !allowsNetwork(mode)) CleanupMode.LOCAL else requested
}

/**
 * Where a cloud recognition request may go and which key it may carry.
 *
 * A user-entered server only ever gets HTTPS, and only the key that was saved for that same
 * server. Keys saved for OpenAI, Groq or OpenRouter are never sent to any other address.
 */
object CloudEndpointRules {

    /** True for an absolute https:// URL with a host. Plain http is refused: the key and audio would travel in the clear. */
    fun isSecureBaseUrl(url: String): Boolean {
        val u = url.trim()
        if (u.isEmpty()) return false
        val uri = runCatching { URI(u) }.getOrNull() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
    }

    /** Same server: scheme, host, port and path compared without a trailing slash, host case-insensitive. */
    fun sameServer(a: String, b: String): Boolean {
        val ua = runCatching { URI(a.trim().trimEnd('/')) }.getOrNull() ?: return false
        val ub = runCatching { URI(b.trim().trimEnd('/')) }.getOrNull() ?: return false
        return ua.scheme.equals(ub.scheme, ignoreCase = true) &&
            ua.host.equals(ub.host, ignoreCase = true) &&
            ua.port == ub.port &&
            (ua.path ?: "").trimEnd('/') == (ub.path ?: "").trimEnd('/')
    }

    /**
     * The key for a user-entered server: the key of a saved custom service at the same address,
     * otherwise none (many self-hosted servers need none).
     */
    fun keyForOverride(overrideUrl: String, saved: List<Pair<String, String>>): String =
        saved.firstOrNull { (base, _) -> sameServer(base, overrideUrl) }?.second.orEmpty()
}
