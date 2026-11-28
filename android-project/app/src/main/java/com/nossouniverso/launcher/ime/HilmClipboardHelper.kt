package com.nossouniverso.launcher.ime

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import com.nossouniverso.launcher.data.ShortcutStorage
import org.json.JSONArray
import org.json.JSONObject

data class HilmClipboardEntry(
    val id: String,
    val text: String,
    val pinned: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

class HilmClipboardHelper(
    private val context: Context,
    private val storage: ShortcutStorage
) {
    private val clipboardManager: ClipboardManager? =
        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

    private val entries = ArrayList<HilmClipboardEntry>(MAX_ENTRIES)
    private var transientSensitiveText: String? = null
    private var lastCapturedText: String? = null

    init {
        loadFromStorage()
    }

    fun getEntries(): List<HilmClipboardEntry> {
        val transient = transientSensitiveText
        val list = ArrayList<HilmClipboardEntry>(entries.size + 1)
        if (!transient.isNullOrBlank()) {
            list.add(
                HilmClipboardEntry(
                    id = SENSITIVE_TEMP_ID,
                    text = transient,
                    pinned = false,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
        list.addAll(entries)
        return list
    }

    fun captureCurrentClip(): Boolean {
        val cm = clipboardManager ?: return false
        val clip = try {
            cm.primaryClip
        } catch (_: Exception) {
            null
        } ?: return false
        if (clip.itemCount <= 0) return false

        val isSensitive = if (Build.VERSION.SDK_INT >= 33) {
            clip.description?.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true
        } else {
            false
        }

        val rawText = try {
            clip.getItemAt(0)?.coerceToText(context)?.toString()
        } catch (_: Exception) {
            null
        } ?: return false

        val cleaned = rawText.trim()
        if (cleaned.isEmpty()) return false
        val bounded = if (cleaned.length > MAX_CLIP_LENGTH) {
            cleaned.substring(0, MAX_CLIP_LENGTH)
        } else {
            cleaned
        }

        if (isSensitive) {
            // Keep sensitive clips (e.g. copied passwords) strictly in RAM for immediate paste, never on disk
            if (transientSensitiveText == bounded) return false
            transientSensitiveText = bounded
            return true
        }

        transientSensitiveText = null
        if (bounded == lastCapturedText && entries.any { it.text == bounded }) {
            return false
        }
        lastCapturedText = bounded

        val existingIdx = entries.indexOfFirst { it.text == bounded }
        if (existingIdx >= 0) {
            val existing = entries.removeAt(existingIdx)
            entries.add(0, existing.copy(timestamp = System.currentTimeMillis()))
        } else {
            val id = "${System.currentTimeMillis()}_${entries.size}"
            entries.add(0, HilmClipboardEntry(id = id, text = bounded, pinned = false))
        }

        sortAndTrim()
        persist()
        return true
    }

    fun togglePin(id: String): Boolean {
        if (id == SENSITIVE_TEMP_ID) return false
        val idx = entries.indexOfFirst { it.id == id }
        if (idx < 0) return false
        val current = entries[idx]
        entries[idx] = current.copy(pinned = !current.pinned)
        sortAndTrim()
        persist()
        return true
    }

    fun removeEntry(id: String): Boolean {
        if (id == SENSITIVE_TEMP_ID) {
            transientSensitiveText = null
            return true
        }
        val removed = entries.removeAll { it.id == id }
        if (removed) {
            persist()
        }
        return removed
    }

    fun clearUnpinned(): Boolean {
        val hadTransient = transientSensitiveText != null
        transientSensitiveText = null
        val removed = entries.removeAll { !it.pinned }
        if (removed) {
            persist()
        }
        return hadTransient || removed
    }

    private fun sortAndTrim() {
        entries.sortWith(
            compareByDescending<HilmClipboardEntry> { it.pinned }
                .thenByDescending { it.timestamp }
        )
        while (entries.size > MAX_ENTRIES) {
            val lastUnpinned = entries.indexOfLast { !it.pinned }
            if (lastUnpinned >= 0) {
                entries.removeAt(lastUnpinned)
            } else {
                entries.removeAt(entries.lastIndex)
            }
        }
    }

    private fun loadFromStorage() {
        entries.clear()
        val raw = storage.getClipboardHistoryJson()
        if (raw.isBlank()) return
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val text = obj.optString("text")
                if (text.isBlank()) continue
                entries.add(
                    HilmClipboardEntry(
                        id = obj.optString("id").ifBlank { "clip_$i" },
                        text = text,
                        pinned = obj.optBoolean("pinned", false),
                        timestamp = obj.optLong("timestamp", 0L)
                    )
                )
            }
            sortAndTrim()
        } catch (_: Exception) {
            entries.clear()
        }
    }

    private fun persist() {
        val arr = JSONArray()
        entries.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("text", item.text)
                    put("pinned", item.pinned)
                    put("timestamp", item.timestamp)
                }
            )
        }
        storage.saveClipboardHistoryJson(arr.toString())
    }

    companion object {
        private const val MAX_ENTRIES = 16
        private const val MAX_CLIP_LENGTH = 1500
        private const val SENSITIVE_TEMP_ID = "sensitive_temp_clip"
    }
}
