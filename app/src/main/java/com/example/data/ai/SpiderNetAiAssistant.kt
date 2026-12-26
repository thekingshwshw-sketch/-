package com.example.data.ai

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

private const val TAG = "SpiderNetAI"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val DEEP_THINK_TIMEOUT_MS = 55_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

enum class AiMode(val labelAr: String, val subtitleAr: String) {
    STANDARD(
        "مساعد محاسبي ذكي",
        "شرح القيود وتحليل التقارير بسرعة (gemini-4-hydrogen)",
    ),
    DEEP_THINKING(
        "تحليل وتدقيق عميق",
        "تفكير منطقي متقدم لتسويات الشركاء والتدقيق المالي (gemini-4-carbon)",
    ),
    WEB_SEARCH(
        "بحث مالي محدّث",
        "أسعار الصرف وباقات ستارلينك ومعايير المحاسبة عبر Google Search (gemini-helium)",
    ),
}

data class AiStreamUpdate(
    val text: String,
    val isComplete: Boolean = false,
    val sources: List<Pair<String, String>> = emptyList(), // title -> uri
)

/**
 * Firebase AI Logic integration for SPIDER NET Smart Accounting ERP.
 *
 * Strictly advisory: the accounting engine remains deterministic and rule-based.
 * AI never alters ledger balances, invents transactions, or posts entries automatically.
 */
class SpiderNetAiAssistant {

    private val systemPrompt = content {
        text(
            """
            أنت المساعد المحاسبي الذكي لنظام "سبايدر نت (SPIDER NET)" للإدارة المالية والمحاسبية لمزودي خدمات الإنترنت (ISP).
            القواعد الصارمة:
            1. أجب دائماً باللغة العربية الواضحة والمهنية والمناسبة لمبتدئي المحاسبة والمدراء.
            2. اعتمد حصراً على البيانات الفعلية المرفقة من الدفتر المحاسبي، ولا تخترع أرقاماً أو أرصدة غير مؤكدة.
            3. ذكّر المستخدم دائماً بأن المحرك المحاسبي هو المصدر الوحيد للأرقام، وأن دورك استشاري وتفسيري فقط ولا يمكنك تعديل القيود أو اعتماد المصروفات تلقائياً.
            4. ميّز بوضوح بين: الإيراد vs التحصيل النقدي، المصروف المستحق vs السداد، صافي الربح المحاسبي vs الرصيد النقدي، ونسبة الملكية (50/50) vs المساهمة الرأسمالية الفعلية.
            5. بخصوص الأرصدة غير المؤكدة (مثال: النقد الافتتاحي أو رسوم ستارلينك الفعلية)، اذكر صراحةً أنها غير مؤكدة ولا تفترض أنها صفر.
            """.trimIndent()
        )
    }

    private fun createStandardModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = systemPrompt,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
        )

    private val primaryModel by lazy {
        // gemini-4-hydrogen defaults to HIGH and rejects MINIMAL with HTTP 400; LOW keeps latency snappy.
        createStandardModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createStandardModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private val deepThinkingModel by lazy {
        // High thinking requested: gemini-4-carbon with ThinkingLevel.HIGH and NO maxOutputTokens.
        Firebase.ai.generativeModel(
            modelName = "gemini-4-carbon",
            systemInstruction = systemPrompt,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.HIGH
                }
            },
        )
    }

    private val searchGroundedModel by lazy {
        // Search Grounding requested: gemini-helium with googleSearch tool.
        Firebase.ai.generativeModel(
            modelName = "gemini-helium",
            systemInstruction = systemPrompt,
            tools = listOf(Tool.googleSearch()),
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        }
        return false
    }

    fun askAssistant(
        mode: AiMode,
        userQuestion: String,
        ledgerContext: String,
    ): Flow<AiStreamUpdate> = flow {
        val fullPrompt = buildString {
            appendLine("=== ملخص الدفتر المحاسبي الحالي من قاعدة البيانات ===")
            appendLine(ledgerContext)
            appendLine("=== سؤال المستخدم ===")
            appendLine(userQuestion)
        }

        when (mode) {
            AiMode.STANDARD -> {
                val text = try {
                    withTimeout(PRIMARY_TIMEOUT_MS) {
                        val sb = StringBuilder()
                        primaryModel.generateContentStream(fullPrompt).collect { chunk ->
                            val delta = chunk.text
                            if (!delta.isNullOrEmpty()) {
                                sb.append(delta)
                                emit(AiStreamUpdate(sb.toString(), isComplete = false))
                            }
                        }
                        sb.toString()
                    }
                } catch (e: TimeoutCancellationException) {
                    currentCoroutineContext().ensureActive()
                    Log.w(TAG, "Primary model timed out; failing over to flash-lite", e)
                    streamFallback(fullPrompt) { partial -> emit(AiStreamUpdate(partial, false)) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (!isTransientAiFailure(e)) throw e
                    Log.w(TAG, "Primary model transient failure; failing over to flash-lite", e)
                    streamFallback(fullPrompt) { partial -> emit(AiStreamUpdate(partial, false)) }
                }
                if (text.isBlank()) throw IllegalStateException("لم يُرجع المساعد الذكي أي إجابة.")
                emit(AiStreamUpdate(text, isComplete = true))
            }

            AiMode.DEEP_THINKING -> {
                val sb = StringBuilder()
                withTimeout(DEEP_THINK_TIMEOUT_MS) {
                    deepThinkingModel.generateContentStream(fullPrompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            sb.append(delta)
                            emit(AiStreamUpdate(sb.toString(), isComplete = false))
                        }
                    }
                }
                val finalText = sb.toString()
                if (finalText.isBlank()) throw IllegalStateException("انتهى التفكير العميق دون مخرجات نصية.")
                emit(AiStreamUpdate(finalText, isComplete = true))
            }

            AiMode.WEB_SEARCH -> {
                val sb = StringBuilder()
                val sources = mutableListOf<Pair<String, String>>()
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    searchGroundedModel.generateContentStream(fullPrompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            sb.append(delta)
                            emit(AiStreamUpdate(sb.toString(), isComplete = false, sources = sources.toList()))
                        }
                        val chunks = chunk.candidates.firstOrNull()?.groundingMetadata?.groundingChunks
                        chunks?.forEach { gc ->
                            val web = gc.web
                            val title = web?.title.orEmpty()
                            val uri = web?.uri.orEmpty()
                            if (uri.isNotBlank() && sources.none { it.second == uri }) {
                                sources.add(title.ifBlank { uri } to uri)
                            }
                        }
                    }
                }
                val finalText = sb.toString()
                if (finalText.isBlank()) throw IllegalStateException("لم يتم العثور على نتائج نصية من البحث الحي.")
                emit(AiStreamUpdate(finalText, isComplete = true, sources = sources.distinctBy { it.second }))
            }
        }
    }

    private suspend fun streamFallback(
        prompt: String,
        onPartial: suspend (String) -> Unit,
    ): String {
        return withTimeout(FALLBACK_TIMEOUT_MS) {
            val sb = StringBuilder()
            fallbackModel.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    sb.append(delta)
                    onPartial(sb.toString())
                }
            }
            sb.toString()
        }
    }
}
