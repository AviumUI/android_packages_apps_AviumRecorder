/*
 * Copyright (C) 2026 The AviumUI Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.recorder.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * Lightweight atomic-written companion JSON metadata store (`filesDir/recordings_meta.json`).
 * Persists bookmark marker timestamps and downsampled waveform preview peaks keyed by
 * MediaStore ID and displayName so metadata survives app restarts and renames.
 */
class RecordingMetadataStore(context: Context) {
    private val metaFile = File(context.applicationContext.filesDir, FILE_NAME)
    private val tempFile = File(context.applicationContext.filesDir, "$FILE_NAME.tmp")

    fun getMetadata(id: Long, displayName: String): RecordingMetadata = synchronized(LOCK) {
        val root = loadRootLocked()
        val entry = root.optJSONObject(idKey(id)) ?: root.optJSONObject(nameKey(displayName))
        parseEntry(entry)
    }

    fun getAllSnapshot(): Map<String, RecordingMetadata> = synchronized(LOCK) {
        val root = loadRootLocked()
        val result = HashMap<String, RecordingMetadata>(root.length())
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            result[key] = parseEntry(root.optJSONObject(key))
        }
        result
    }

    fun saveMetadata(
        id: Long,
        displayName: String,
        markers: List<Long>,
        waveformPeaks: List<Float>,
    ) = synchronized(LOCK) {
        val root = loadRootLocked()
        val payload = encodeEntry(
            RecordingMetadata(
                markers = markers.sorted().distinct(),
                waveformPeaks = waveformPeaks.map { it.coerceIn(0f, 1f) },
            ),
        )
        root.put(idKey(id), payload)
        root.put(nameKey(displayName), JSONObject(payload.toString()))
        writeRootAtomicallyLocked(root)
    }

    fun renameEntry(id: Long, oldDisplayName: String, newDisplayName: String) = synchronized(LOCK) {
        val root = loadRootLocked()
        val existing = root.optJSONObject(idKey(id)) ?: root.optJSONObject(nameKey(oldDisplayName))
            ?: return@synchronized
        val copy = JSONObject(existing.toString())
        root.remove(nameKey(oldDisplayName))
        root.put(idKey(id), copy)
        root.put(nameKey(newDisplayName), JSONObject(copy.toString()))
        writeRootAtomicallyLocked(root)
    }

    fun removeEntry(id: Long, displayName: String) = synchronized(LOCK) {
        val root = loadRootLocked()
        var changed = false
        if (root.has(idKey(id))) {
            root.remove(idKey(id))
            changed = true
        }
        if (root.has(nameKey(displayName))) {
            root.remove(nameKey(displayName))
            changed = true
        }
        if (changed) {
            writeRootAtomicallyLocked(root)
        }
    }

    private fun loadRootLocked(): JSONObject {
        if (!metaFile.exists()) return JSONObject()
        return runCatching {
            val text = metaFile.readText(Charsets.UTF_8)
            if (text.isBlank()) JSONObject() else JSONObject(text)
        }.getOrDefault(JSONObject())
    }

    private fun writeRootAtomicallyLocked(root: JSONObject) {
        runCatching {
            val bytes = root.toString().toByteArray(Charsets.UTF_8)
            FileOutputStream(tempFile).use { fos ->
                fos.write(bytes)
                fos.flush()
                runCatching { fos.fd.sync() }
            }
            if (!tempFile.renameTo(metaFile)) {
                metaFile.writeBytes(bytes)
                tempFile.delete()
            }
        }
    }

    private fun parseEntry(obj: JSONObject?): RecordingMetadata {
        if (obj == null) return RecordingMetadata()
        val markersArray = obj.optJSONArray(FIELD_MARKERS)
        val markers = buildList {
            if (markersArray != null) {
                for (i in 0 until markersArray.length()) {
                    add(markersArray.optLong(i, 0L))
                }
            }
        }
        val peaksArray = obj.optJSONArray(FIELD_PEAKS)
        val peaks = buildList {
            if (peaksArray != null) {
                for (i in 0 until peaksArray.length()) {
                    add(peaksArray.optDouble(i, 0.0).toFloat().coerceIn(0f, 1f))
                }
            }
        }
        return RecordingMetadata(markers = markers, waveformPeaks = peaks)
    }

    private fun encodeEntry(metadata: RecordingMetadata): JSONObject {
        val markersArray = JSONArray()
        metadata.markers.forEach { markersArray.put(it) }
        val peaksArray = JSONArray()
        metadata.waveformPeaks.forEach { peak ->
            val rounded = kotlin.math.round(peak.coerceIn(0f, 1f) * 1000.0) / 1000.0
            peaksArray.put(rounded)
        }
        return JSONObject().apply {
            put(FIELD_MARKERS, markersArray)
            put(FIELD_PEAKS, peaksArray)
        }
    }

    companion object {
        private val LOCK = Any()
        private const val FILE_NAME = "recordings_meta.json"
        private const val FIELD_MARKERS = "markers"
        private const val FIELD_PEAKS = "peaks"

        fun idKey(id: Long): String = "id:$id"
        fun nameKey(displayName: String): String = "name:$displayName"
    }
}
