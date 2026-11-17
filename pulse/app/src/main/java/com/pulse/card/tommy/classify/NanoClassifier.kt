package com.pulse.card.tommy.classify

import android.content.Context
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.pulse.card.tommy.data.Priority
import kotlinx.coroutines.withTimeoutOrNull

/** Gemini Nano via AICore. Returns null whenever it can't answer so the pipeline falls back. */
class NanoClassifier(@Suppress("unused") private val ctx: Context) {
    private val model: GenerativeModel? by lazy { runCatching { Generation.getClient() }.getOrNull() }

    suspend fun available() = runCatching { model?.checkStatus() == FeatureStatus.AVAILABLE }.getOrDefault(false)

    suspend fun status(): String = runCatching {
        when (model?.checkStatus()) {
            FeatureStatus.AVAILABLE -> "Ready"
            FeatureStatus.DOWNLOADABLE -> "Model needs download"
            FeatureStatus.DOWNLOADING -> "Downloading model…"
            else -> "Not supported on this phone"
        }
    }.getOrDefault("Not supported on this phone")

    private suspend fun ask(prompt: String, timeout: Long): String? {
        val m = model ?: return null
        return runCatching {
            if (m.checkStatus() != FeatureStatus.AVAILABLE) return null
            withTimeoutOrNull(timeout) { m.generateContent(prompt).candidates.firstOrNull()?.text }
        }.getOrNull()
    }

    suspend fun classify(n: Incoming): Verdict? {
        val prompt = "Classify this phone notification as exactly one word: URGENT, IMPORTANT, LOW or SILENT.\n" +
            "URGENT: family, fraud, money movement, safety. IMPORTANT: personal messages, reminders, orders, system alerts.\n" +
            "LOW: promos, news, social. SILENT: transient status noise.\n\n" +
            "App: ${n.appName}\nTitle: ${n.title.take(120)}\nText: ${n.text.take(300)}\nAnswer:"
        return Priority.parse(ask(prompt, 4_000))?.let { Verdict(it, "Gemini Nano on-device classification.", true) }
    }

    /** Two-line summary of what was muted, for the digest. */
    suspend fun summarise(lines: List<String>): String? =
        ask("Summarise these muted phone notifications in at most 2 short sentences for a busy person. Be concrete.\n\n" +
            lines.take(25).joinToString("\n"), 8_000)?.trim()?.takeIf { it.isNotBlank() }
}
