package com.tommy.app.classify

import android.content.Context
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.tommy.app.data.Priority
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Gemini Nano through AICore / ML Kit GenAI Prompt API. Runs fully on-device on supported
 * phones (Pixel 9+, recent Galaxy S, etc.). Returns null whenever it can't answer, so the
 * pipeline silently falls back to the keyword heuristics.
 */
class NanoClassifier(@Suppress("unused") private val ctx: Context) {
    private val model: GenerativeModel? by lazy { runCatching { Generation.getClient() }.getOrNull() }

    suspend fun status(): String = runCatching {
        when (model?.checkStatus()) {
            FeatureStatus.AVAILABLE -> "Ready"
            FeatureStatus.DOWNLOADABLE -> "Model needs download"
            FeatureStatus.DOWNLOADING -> "Downloading model…"
            else -> "Not supported on this device"
        }
    }.getOrDefault("Not supported on this device")

    suspend fun classify(n: Incoming): Verdict? {
        val m = model ?: return null
        return runCatching {
            if (m.checkStatus() != FeatureStatus.AVAILABLE) return null
            val prompt = buildString {
                append("Classify this phone notification as exactly one word: URGENT, IMPORTANT, LOW or SILENT.\n")
                append("URGENT: family, fraud alerts, money movement, safety.\n")
                append("IMPORTANT: personal messages, calendar/work reminders, order status, system alerts.\n")
                append("LOW: promos, news, social media, newsletters.\n")
                append("SILENT: transient status messages and noise.\n\n")
                append("App: ${n.appName}\nTitle: ${n.title.take(120)}\nText: ${n.text.take(300)}\nAnswer:")
            }
            val out = withTimeoutOrNull(4_000) {
                m.generateContent(prompt).candidates.firstOrNull()?.text
            } ?: return null
            Priority.parse(out)?.let { Verdict(it, "Gemini Nano on-device classification.", true) }
        }.getOrNull()
    }
}
