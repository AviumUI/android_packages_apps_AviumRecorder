/*
 * Copyright (C) 2026 The AviumUI Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.recorder.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.avium.recorder.R
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SavedRecordingResult(
    val id: Long,
    val contentUri: Uri,
    val displayName: String,
)

class RecordingRepository(
    context: Context,
    private val metadataStore: RecordingMetadataStore,
) {
    private val appContext = context.applicationContext
    private val contentResolver = appContext.contentResolver

    suspend fun loadRecordings(): List<RecordingItem> = withContext(Dispatchers.IO) {
        val metaSnapshot = metadataStore.getAllSnapshot()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.RELATIVE_PATH,
        )

        val selection =
            "(${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ? OR ${MediaStore.MediaColumns.OWNER_PACKAGE_NAME} = ?) AND ${MediaStore.MediaColumns.IS_PENDING} = 0"
        val selectionArgs = arrayOf(
            "$RELATIVE_DIR%",
            appContext.packageName,
        )
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

        val items = mutableListOf<RecordingItem>()
        runCatching {
            contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder,
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val titleIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val durationIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIdx)
                    val displayName = cursor.getString(nameIdx) ?: continue
                    val rawTitle = cursor.getString(titleIdx)
                    val durationMs = cursor.getLong(durationIdx).coerceAtLeast(0L)
                    val sizeBytes = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    val dateAdded = cursor.getLong(dateIdx).coerceAtLeast(0L)
                    val mimeType = cursor.getString(mimeIdx) ?: "audio/mp4"
                    val uri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        id,
                    )
                    val meta = metaSnapshot[RecordingMetadataStore.idKey(id)]
                        ?: metaSnapshot[RecordingMetadataStore.nameKey(displayName)]
                        ?: RecordingMetadata()
                    val cleanTitle = rawTitle?.takeIf { it.isNotBlank() }
                        ?: displayName.substringBeforeLast('.')

                    items.add(
                        RecordingItem(
                            id = id,
                            contentUri = uri,
                            displayName = displayName,
                            title = cleanTitle,
                            durationMs = durationMs,
                            sizeBytes = sizeBytes,
                            dateAddedSeconds = dateAdded,
                            mimeType = mimeType,
                            formatLabel = RecordingFormat.fromDisplayNameOrMime(displayName, mimeType),
                            markers = meta.markers,
                            waveformPeaks = meta.waveformPeaks,
                        ),
                    )
                }
            }
        }
        items
    }

    suspend fun saveRecordingToMediaStore(
        tempFile: File,
        format: RecordingFormat,
        durationMs: Long,
        markers: List<Long>,
        waveformPeaks: List<Float>,
    ): SavedRecordingResult? = withContext(Dispatchers.IO) {
        if (!tempFile.exists() || tempFile.length() <= 0L) {
            tempFile.delete()
            return@withContext null
        }

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val prefix = appContext.getString(R.string.recording_name_prefix)
        val baseTitle = "${prefix}_$timestamp"
        val displayName = "$baseTitle.${format.extension}"

        val insertValues = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Audio.Media.TITLE, baseTitle)
            put(MediaStore.Audio.Media.MIME_TYPE, format.mimeType)
            put(MediaStore.Audio.Media.RELATIVE_PATH, RELATIVE_DIR)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
            put(MediaStore.Audio.Media.DURATION, durationMs.coerceAtLeast(0L))
            put(MediaStore.Audio.Media.DATE_ADDED, System.currentTimeMillis() / 1000L)
        }

        val uri = contentResolver.insert(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            insertValues,
        ) ?: return@withContext null

        try {
            contentResolver.openOutputStream(uri)?.use { out ->
                BufferedInputStream(FileInputStream(tempFile)).use { input ->
                    input.copyTo(out, bufferSize = 16 * 1024)
                }
                out.flush()
            } ?: error("Unable to open output stream for MediaStore URI")

            val finalValues = ContentValues().apply {
                put(MediaStore.Audio.Media.IS_PENDING, 0)
                put(MediaStore.Audio.Media.DURATION, durationMs.coerceAtLeast(0L))
                put(MediaStore.Audio.Media.SIZE, tempFile.length())
            }
            contentResolver.update(uri, finalValues, null, null)

            val id = ContentUris.parseId(uri)
            val resolvedDisplayName = queryDisplayName(uri) ?: displayName
            metadataStore.saveMetadata(
                id = id,
                displayName = resolvedDisplayName,
                markers = markers,
                waveformPeaks = waveformPeaks,
            )

            SavedRecordingResult(
                id = id,
                contentUri = uri,
                displayName = resolvedDisplayName,
            )
        } catch (_: Exception) {
            runCatching { contentResolver.delete(uri, null, null) }
            null
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    suspend fun renameRecording(item: RecordingItem, rawNewBaseName: String): Boolean =
        withContext(Dispatchers.IO) {
            val sanitized = rawNewBaseName
                .trim()
                .replace(Regex("[/\\\\:*?\"<>|\\r\\n]"), "")
                .trim()
            if (sanitized.isEmpty()) return@withContext false

            val ext = item.extensionWithDot
            val newDisplayName = "$sanitized$ext"
            if (newDisplayName == item.displayName) return@withContext true

            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, newDisplayName)
                put(MediaStore.Audio.Media.TITLE, sanitized)
            }

            val updated = runCatching {
                contentResolver.update(item.contentUri, values, null, null)
            }.getOrDefault(0)

            if (updated > 0) {
                val resolvedName = queryDisplayName(item.contentUri) ?: newDisplayName
                metadataStore.renameEntry(item.id, item.displayName, resolvedName)
                true
            } else {
                false
            }
        }

    suspend fun deleteRecordings(items: List<RecordingItem>): Int = withContext(Dispatchers.IO) {
        var deletedCount = 0
        for (item in items) {
            val rows = runCatching {
                contentResolver.delete(item.contentUri, null, null)
            }.getOrDefault(0)
            if (rows > 0) {
                metadataStore.removeEntry(item.id, item.displayName)
                deletedCount++
            }
        }
        deletedCount
    }

    fun createShareIntent(items: List<RecordingItem>): Intent? {
        if (items.isEmpty()) return null
        return if (items.size == 1) {
            val item = items.first()
            Intent(Intent.ACTION_SEND).apply {
                type = item.mimeType.ifBlank { "audio/*" }
                putExtra(Intent.EXTRA_STREAM, item.contentUri)
                putExtra(Intent.EXTRA_SUBJECT, item.title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            val uris = ArrayList<Uri>(items.map { it.contentUri })
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "audio/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    fun createFileProviderUri(file: File): Uri =
        FileProvider.getUriForFile(appContext, FILE_PROVIDER_AUTHORITY, file)

    fun registerMediaObserver(onChanged: () -> Unit): ContentObserver {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                onChanged()
            }
        }
        contentResolver.registerContentObserver(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            true,
            observer,
        )
        return observer
    }

    fun unregisterMediaObserver(observer: ContentObserver) {
        runCatching { contentResolver.unregisterContentObserver(observer) }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        contentResolver.query(
            uri,
            arrayOf(MediaStore.Audio.Media.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

    companion object {
        val RELATIVE_DIR: String = "${Environment.DIRECTORY_RECORDINGS}/AviumRecorder"
        const val FILE_PROVIDER_AUTHORITY = "org.avium.recorder.fileprovider"
    }
}
