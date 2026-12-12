package com.nossouniverso.launcher.ime

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.MlKitException
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

data class TranslatorLanguagePair(
    val id: String,
    val sourceCode: String,
    val targetCode: String,
    val shortSource: String,
    val shortTarget: String,
    val isPrimary: Boolean = true
) {
    val compactLabel: String
        get() = "$shortSource → $shortTarget"
}

object HilmTranslatorCatalog {
    const val DEFAULT_PAIR_ID = "pt_en"

    val primaryPairs: List<TranslatorLanguagePair> = listOf(
        TranslatorLanguagePair(
            id = "pt_en",
            sourceCode = TranslateLanguage.PORTUGUESE,
            targetCode = TranslateLanguage.ENGLISH,
            shortSource = "PT",
            shortTarget = "EN",
            isPrimary = true
        ),
        TranslatorLanguagePair(
            id = "en_pt",
            sourceCode = TranslateLanguage.ENGLISH,
            targetCode = TranslateLanguage.PORTUGUESE,
            shortSource = "EN",
            shortTarget = "PT",
            isPrimary = true
        ),
        TranslatorLanguagePair(
            id = "pt_es",
            sourceCode = TranslateLanguage.PORTUGUESE,
            targetCode = TranslateLanguage.SPANISH,
            shortSource = "PT",
            shortTarget = "ES",
            isPrimary = true
        )
    )

    val extendedPairs: List<TranslatorLanguagePair> = listOf(
        TranslatorLanguagePair(
            id = "es_pt",
            sourceCode = TranslateLanguage.SPANISH,
            targetCode = TranslateLanguage.PORTUGUESE,
            shortSource = "ES",
            shortTarget = "PT",
            isPrimary = false
        ),
        TranslatorLanguagePair(
            id = "en_es",
            sourceCode = TranslateLanguage.ENGLISH,
            targetCode = TranslateLanguage.SPANISH,
            shortSource = "EN",
            shortTarget = "ES",
            isPrimary = false
        ),
        TranslatorLanguagePair(
            id = "es_en",
            sourceCode = TranslateLanguage.SPANISH,
            targetCode = TranslateLanguage.ENGLISH,
            shortSource = "ES",
            shortTarget = "EN",
            isPrimary = false
        )
    )

    val allPairs: List<TranslatorLanguagePair> = primaryPairs + extendedPairs

    fun findById(id: String?): TranslatorLanguagePair {
        val clean = id?.trim()?.lowercase()
        return allPairs.firstOrNull { it.id == clean } ?: primaryPairs.first()
    }

    fun swapPair(current: TranslatorLanguagePair): TranslatorLanguagePair {
        return allPairs.firstOrNull {
            it.sourceCode == current.targetCode && it.targetCode == current.sourceCode
        } ?: current
    }

    fun nextExtraPair(current: TranslatorLanguagePair): TranslatorLanguagePair {
        val idx = extendedPairs.indexOfFirst { it.id == current.id }
        return if (idx < 0) extendedPairs.first() else extendedPairs[(idx + 1) % extendedPairs.size]
    }
}

enum class TranslatorJobStage {
    IDLE,
    CHECKING_MODEL,
    MODEL_MISSING,
    OFFLINE_READY,
    DOWNLOADING_MODEL,
    TRANSLATING,
    PREVIEW_READY,
    ERROR
}

enum class TranslatorErrorKind {
    NO_INTERNET_FOR_FIRST_DOWNLOAD,
    DOWNLOAD_INTERRUPTED,
    INCOMPATIBLE_LANGUAGE_OR_INPUT,
    INSUFFICIENT_STORAGE,
    TRANSLATION_FAILED
}

data class TranslatorAvailabilityResult(
    val pairId: String,
    val offlineReady: Boolean
)

class HilmTranslatorManager(context: Context) {

    interface Callback {
        fun onStageChanged(stage: TranslatorJobStage, detailTag: String = "")
        fun onTranslationSuccess(pair: TranslatorLanguagePair, translatedText: String)
        fun onTranslationError(error: TranslatorErrorKind)
    }

    private val appContext = context.applicationContext
    private var activeTranslator: Translator? = null
    private var activeClientKey: String? = null
    private var activeGenerationId: Long = 0L

    fun cancelPending() {
        activeGenerationId++
    }

    fun checkPairAvailability(
        pair: TranslatorLanguagePair,
        onResult: (TranslatorAvailabilityResult) -> Unit
    ) {
        if (!isSupportedPair(pair)) {
            onResult(TranslatorAvailabilityResult(pair.id, offlineReady = false))
            return
        }
        val gen = activeGenerationId
        val modelManager = RemoteModelManager.getInstance()
        val srcModel = TranslateRemoteModel.Builder(pair.sourceCode).build()
        val tgtModel = TranslateRemoteModel.Builder(pair.targetCode).build()

        Tasks.whenAllSuccess<Boolean>(
            modelManager.isModelDownloaded(srcModel),
            modelManager.isModelDownloaded(tgtModel)
        ).addOnSuccessListener { results ->
            if (gen != activeGenerationId) return@addOnSuccessListener
            val ready = results.size >= 2 && results[0] && results[1]
            onResult(TranslatorAvailabilityResult(pair.id, offlineReady = ready))
        }.addOnFailureListener {
            if (gen != activeGenerationId) return@addOnFailureListener
            onResult(TranslatorAvailabilityResult(pair.id, offlineReady = false))
        }
    }

    fun ensureModelsDownloaded(
        pair: TranslatorLanguagePair,
        callback: Callback
    ) {
        if (!isSupportedPair(pair)) {
            callback.onTranslationError(TranslatorErrorKind.INCOMPATIBLE_LANGUAGE_OR_INPUT)
            return
        }
        val requestGen = ++activeGenerationId
        callback.onStageChanged(TranslatorJobStage.CHECKING_MODEL)

        val modelManager = RemoteModelManager.getInstance()
        val srcModel = TranslateRemoteModel.Builder(pair.sourceCode).build()
        val tgtModel = TranslateRemoteModel.Builder(pair.targetCode).build()

        Tasks.whenAllSuccess<Boolean>(
            modelManager.isModelDownloaded(srcModel),
            modelManager.isModelDownloaded(tgtModel)
        ).addOnSuccessListener { results ->
            if (requestGen != activeGenerationId) return@addOnSuccessListener
            val srcReady = results.getOrNull(0) == true
            val tgtReady = results.getOrNull(1) == true
            if (srcReady && tgtReady) {
                callback.onStageChanged(TranslatorJobStage.OFFLINE_READY)
                return@addOnSuccessListener
            }
            if (!hasInternetConnection()) {
                callback.onTranslationError(TranslatorErrorKind.NO_INTERNET_FOR_FIRST_DOWNLOAD)
                return@addOnSuccessListener
            }

            val missingTag = missingModelLabel(pair, srcReady, tgtReady)
            callback.onStageChanged(TranslatorJobStage.DOWNLOADING_MODEL, missingTag)
            val translator = getOrCreateTranslator(pair)
            val conditions = DownloadConditions.Builder().build()
            translator.downloadModelIfNeeded(conditions)
                .addOnSuccessListener {
                    if (requestGen != activeGenerationId) return@addOnSuccessListener
                    callback.onStageChanged(TranslatorJobStage.OFFLINE_READY)
                }
                .addOnFailureListener { ex ->
                    if (requestGen != activeGenerationId) return@addOnFailureListener
                    callback.onTranslationError(mapExceptionToError(ex, duringDownload = true))
                }
        }.addOnFailureListener { ex ->
            if (requestGen != activeGenerationId) return@addOnFailureListener
            callback.onTranslationError(mapExceptionToError(ex, duringDownload = true))
        }
    }

    fun translate(
        pair: TranslatorLanguagePair,
        rawText: String,
        callback: Callback
    ) {
        val text = rawText.trim()
        if (text.isEmpty() || !isSupportedPair(pair)) {
            callback.onTranslationError(TranslatorErrorKind.INCOMPATIBLE_LANGUAGE_OR_INPUT)
            return
        }

        val requestGen = ++activeGenerationId
        callback.onStageChanged(TranslatorJobStage.CHECKING_MODEL)

        val modelManager = RemoteModelManager.getInstance()
        val srcModel = TranslateRemoteModel.Builder(pair.sourceCode).build()
        val tgtModel = TranslateRemoteModel.Builder(pair.targetCode).build()

        Tasks.whenAllSuccess<Boolean>(
            modelManager.isModelDownloaded(srcModel),
            modelManager.isModelDownloaded(tgtModel)
        ).addOnSuccessListener { results ->
            if (requestGen != activeGenerationId) return@addOnSuccessListener
            val srcReady = results.getOrNull(0) == true
            val tgtReady = results.getOrNull(1) == true
            val translator = getOrCreateTranslator(pair)

            if (srcReady && tgtReady) {
                runLocalTranslation(translator, pair, text, requestGen, callback)
                return@addOnSuccessListener
            }

            if (!hasInternetConnection()) {
                callback.onTranslationError(TranslatorErrorKind.NO_INTERNET_FOR_FIRST_DOWNLOAD)
                return@addOnSuccessListener
            }

            val missingTag = missingModelLabel(pair, srcReady, tgtReady)
            callback.onStageChanged(TranslatorJobStage.DOWNLOADING_MODEL, missingTag)
            val conditions = DownloadConditions.Builder().build()
            translator.downloadModelIfNeeded(conditions)
                .addOnSuccessListener {
                    if (requestGen != activeGenerationId) return@addOnSuccessListener
                    runLocalTranslation(translator, pair, text, requestGen, callback)
                }
                .addOnFailureListener { ex ->
                    if (requestGen != activeGenerationId) return@addOnFailureListener
                    callback.onTranslationError(mapExceptionToError(ex, duringDownload = true))
                }
        }.addOnFailureListener { ex ->
            if (requestGen != activeGenerationId) return@addOnFailureListener
            callback.onTranslationError(mapExceptionToError(ex, duringDownload = false))
        }
    }

    private fun runLocalTranslation(
        translator: Translator,
        pair: TranslatorLanguagePair,
        text: String,
        requestGen: Long,
        callback: Callback
    ) {
        if (requestGen != activeGenerationId) return
        callback.onStageChanged(TranslatorJobStage.TRANSLATING)
        translator.translate(text)
            .addOnSuccessListener { translated ->
                if (requestGen != activeGenerationId) return@addOnSuccessListener
                val cleanOut = translated.trim()
                if (cleanOut.isEmpty()) {
                    callback.onTranslationError(TranslatorErrorKind.TRANSLATION_FAILED)
                } else {
                    callback.onTranslationSuccess(pair, cleanOut)
                }
            }
            .addOnFailureListener { ex ->
                if (requestGen != activeGenerationId) return@addOnFailureListener
                callback.onTranslationError(mapExceptionToError(ex, duringDownload = false))
            }
    }

    private fun getOrCreateTranslator(pair: TranslatorLanguagePair): Translator {
        val key = "${pair.sourceCode}->${pair.targetCode}"
        val existing = activeTranslator
        if (existing != null && activeClientKey == key) {
            return existing
        }
        closeActiveTranslatorOnly()
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(pair.sourceCode)
            .setTargetLanguage(pair.targetCode)
            .build()
        return Translation.getClient(options).also {
            activeTranslator = it
            activeClientKey = key
        }
    }

    private fun closeActiveTranslatorOnly() {
        try {
            activeTranslator?.close()
        } catch (_: Exception) {
            // Ignored
        } finally {
            activeTranslator = null
            activeClientKey = null
        }
    }

    fun shutdown() {
        cancelPending()
        closeActiveTranslatorOnly()
    }

    private fun isSupportedPair(pair: TranslatorLanguagePair): Boolean {
        if (pair.sourceCode == pair.targetCode) return false
        return TranslateLanguage.fromLanguageTag(pair.sourceCode) != null &&
            TranslateLanguage.fromLanguageTag(pair.targetCode) != null
    }

    private fun missingModelLabel(
        pair: TranslatorLanguagePair,
        srcReady: Boolean,
        tgtReady: Boolean
    ): String {
        return when {
            !srcReady && !tgtReady -> pair.compactLabel
            !srcReady -> pair.shortSource
            else -> pair.shortTarget
        }
    }

    private fun hasInternetConnection(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            false
        }
    }

    private fun mapExceptionToError(
        error: Throwable,
        duringDownload: Boolean
    ): TranslatorErrorKind {
        val mlKit = error as? MlKitException
        if (mlKit != null) {
            return when (mlKit.errorCode) {
                MlKitException.NOT_ENOUGH_SPACE -> TranslatorErrorKind.INSUFFICIENT_STORAGE
                MlKitException.INVALID_ARGUMENT,
                MlKitException.NOT_FOUND -> TranslatorErrorKind.INCOMPATIBLE_LANGUAGE_OR_INPUT
                MlKitException.UNAVAILABLE,
                MlKitException.DEADLINE_EXCEEDED -> {
                    if (duringDownload) TranslatorErrorKind.DOWNLOAD_INTERRUPTED
                    else TranslatorErrorKind.TRANSLATION_FAILED
                }
                else -> {
                    if (duringDownload) TranslatorErrorKind.DOWNLOAD_INTERRUPTED
                    else TranslatorErrorKind.TRANSLATION_FAILED
                }
            }
        }
        val cause = error.cause
        return if (duringDownload ||
            error is IOException ||
            error is UnknownHostException ||
            error is SocketTimeoutException ||
            cause is IOException
        ) {
            TranslatorErrorKind.DOWNLOAD_INTERRUPTED
        } else {
            TranslatorErrorKind.TRANSLATION_FAILED
        }
    }
}
