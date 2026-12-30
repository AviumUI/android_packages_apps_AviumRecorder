/*
 * Copyright (C) 2026 The AviumUI Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.recorder.engine

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Uncompressed 16-bit mono PCM WAV recorder built on [AudioRecord].
 * Supports pause/resume, live normalized amplitude sampling, and atomic RIFF/WAVE header patching.
 */
class WavAudioRecorder(
    private val outputFile: File,
    private val sampleRateHz: Int,
    private val audioSource: Int,
) {
    private val isRecording = AtomicBoolean(false)
    private val isPaused = AtomicBoolean(false)
    private val pauseLock = Object()

    @Volatile
    private var latestAmplitude: Float = 0f

    @Volatile
    private var totalPcmBytes: Long = 0L

    private var audioRecord: AudioRecord? = null
    private var workerThread: Thread? = null

    val currentAmplitude: Float
        get() = if (isPaused.get() || !isRecording.get()) 0f else latestAmplitude

    @SuppressLint("MissingPermission")
    fun start() {
        val minBufSize = AudioRecord.getMinBufferSize(
            sampleRateHz,
            CHANNEL_CONFIG,
            AUDIO_ENCODING,
        )
        require(minBufSize > 0) { "Unsupported AudioRecord buffer configuration ($sampleRateHz Hz)" }
        val bufferSizeBytes = maxOf(minBufSize * 2, 4096)

        val record = createAudioRecord(audioSource, bufferSizeBytes)
            ?: createAudioRecord(MediaRecorder.AudioSource.MIC, bufferSizeBytes)
            ?: error("Unable to initialize AudioRecord")

        audioRecord = record
        totalPcmBytes = 0L
        latestAmplitude = 0f
        isPaused.set(false)
        isRecording.set(true)

        val fos = FileOutputStream(outputFile)
        val bos = BufferedOutputStream(fos, 16 * 1024)
        // Reserve 44 bytes for the RIFF/WAVE header patched atomically on stop.
        bos.write(ByteArray(WAV_HEADER_SIZE))

        val thread = Thread(
            {
                val shortBuf = ShortArray(bufferSizeBytes / 2)
                val byteBuf = ByteArray(bufferSizeBytes)
                var recordActive = false
                try {
                    record.startRecording()
                    recordActive = true

                    while (isRecording.get()) {
                        if (isPaused.get()) {
                            if (recordActive) {
                                runCatching { record.stop() }
                                recordActive = false
                                latestAmplitude = 0f
                            }
                            synchronized(pauseLock) {
                                while (isPaused.get() && isRecording.get()) {
                                    try {
                                        pauseLock.wait(200L)
                                    } catch (_: InterruptedException) {
                                        break
                                    }
                                }
                            }
                            if (isRecording.get() && !isPaused.get()) {
                                record.startRecording()
                                recordActive = true
                            }
                            continue
                        }

                        val readShorts = record.read(shortBuf, 0, shortBuf.size)
                        if (readShorts > 0) {
                            var sumSq = 0.0
                            var peak = 0
                            var bIdx = 0
                            for (i in 0 until readShorts) {
                                val sample = shortBuf[i].toInt()
                                val a = abs(sample)
                                if (a > peak) peak = a
                                sumSq += sample.toDouble() * sample.toDouble()
                                byteBuf[bIdx++] = (sample and 0xFF).toByte()
                                byteBuf[bIdx++] = ((sample shr 8) and 0xFF).toByte()
                            }
                            bos.write(byteBuf, 0, bIdx)
                            totalPcmBytes += bIdx

                            val rms = sqrt(sumSq / readShorts) / 32768.0
                            val blended = (rms * 0.65 + (peak / 32768.0) * 0.35).coerceIn(0.0, 1.0)
                            latestAmplitude = normalizeAmplitude(blended)
                        } else if (readShorts < 0) {
                            break
                        }
                    }
                } finally {
                    latestAmplitude = 0f
                    if (recordActive) {
                        runCatching { record.stop() }
                    }
                    runCatching { bos.flush() }
                    runCatching { bos.close() }
                    runCatching { record.release() }
                }
            },
            "AviumWavRecorder",
        )
        thread.priority = Thread.MAX_PRIORITY
        workerThread = thread
        thread.start()
    }

    fun pause() {
        if (!isRecording.get()) return
        isPaused.set(true)
        latestAmplitude = 0f
    }

    fun resume() {
        if (!isRecording.get()) return
        synchronized(pauseLock) {
            isPaused.set(false)
            pauseLock.notifyAll()
        }
    }

    fun stop(): Long {
        isRecording.set(false)
        synchronized(pauseLock) {
            isPaused.set(false)
            pauseLock.notifyAll()
        }
        workerThread?.let { t ->
            runCatching { t.join(3_000L) }
        }
        workerThread = null
        audioRecord = null

        val dataLen = totalPcmBytes.coerceAtLeast(0L)
        if (outputFile.exists() && outputFile.length() >= WAV_HEADER_SIZE) {
            patchWavHeader(outputFile, dataLen, sampleRateHz, NUM_CHANNELS, BITS_PER_SAMPLE)
        }
        return dataLen
    }

    fun discard() {
        isRecording.set(false)
        synchronized(pauseLock) {
            isPaused.set(false)
            pauseLock.notifyAll()
        }
        workerThread?.let { t ->
            runCatching { t.join(3_000L) }
        }
        workerThread = null
        audioRecord = null
        runCatching { outputFile.delete() }
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(source: Int, bufferSizeBytes: Int): AudioRecord? {
        return runCatching {
            val candidate = AudioRecord(
                source,
                sampleRateHz,
                CHANNEL_CONFIG,
                AUDIO_ENCODING,
                bufferSizeBytes,
            )
            if (candidate.state == AudioRecord.STATE_INITIALIZED) {
                candidate
            } else {
                candidate.release()
                null
            }
        }.getOrNull()
    }

    private fun patchWavHeader(
        file: File,
        pcmDataSize: Long,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int,
    ) {
        val byteRate = sampleRate.toLong() * channels * (bitsPerSample / 8)
        val blockAlign = (channels * (bitsPerSample / 8)).toShort()
        val riffChunkSize = (pcmDataSize + 36L).coerceAtMost(0xFFFFFFFFL).toInt()
        val dataChunkSize = pcmDataSize.coerceAtMost(0xFFFFFFFFL).toInt()

        val header = ByteBuffer.allocate(WAV_HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(riffChunkSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM fmt chunk size
            putShort(1) // PCM format tag
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate.toInt())
            putShort(blockAlign)
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataChunkSize)
        }.array()

        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0L)
            raf.write(header)
            raf.fd.sync()
        }
    }

    companion object {
        private const val WAV_HEADER_SIZE = 44
        private const val NUM_CHANNELS = 1
        private const val BITS_PER_SAMPLE = 16
        private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        private const val AUDIO_ENCODING = AudioFormat.ENCODING_PCM_16BIT

        internal fun normalizeAmplitude(linear: Double): Float {
            if (linear <= 0.001) return 0.04f
            // Logarithmic perceptual curve for responsive voice waveforms
            val db = 20.0 * ln(linear.coerceIn(0.001, 1.0)) / ln(10.0)
            val normalized = ((db + 54.0) / 54.0).toFloat()
            return normalized.coerceIn(0.05f, 1.0f)
        }
    }
}
