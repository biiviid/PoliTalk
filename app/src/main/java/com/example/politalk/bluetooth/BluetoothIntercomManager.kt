package com.example.politalk.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.util.Log
import java.io.IOException
import java.util.*
import java.util.concurrent.atomic.AtomicBoolean
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.media.audiofx.AutomaticGainControl

@SuppressLint("MissingPermission")
class BluetoothIntercomManager(
    private val bluetoothAdapter: BluetoothAdapter?,
    private val listener: IntercomListener
) {
    interface IntercomListener {
        fun onConnected()
        fun onDisconnected()
        fun onSpeakingStateChanged(isMe: Boolean, isSpeaking: Boolean)
    }

    private val MY_UUID: UUID = UUID.fromString("fa87c0d0-afac-11de-8a39-0800200c9a66")
    private val NAME = "PoliTalkIntercom"

    private var serverSocket: BluetoothServerSocket? = null
    private var activeSocket: BluetoothSocket? = null
    private val isRunning = AtomicBoolean(false)
    private val isPassengerTalking = AtomicBoolean(false)
    private val isLocalMuted = AtomicBoolean(false)

    // Audio Config
    private val SAMPLE_RATE = 8000
    private val CHANNEL_CONFIG_IN = AudioFormat.CHANNEL_IN_MONO
    private val CHANNEL_CONFIG_OUT = AudioFormat.CHANNEL_OUT_MONO
    private val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
    private val BUFFER_SIZE = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG_IN, AUDIO_FORMAT)

    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null

    fun startServer() {
        Thread {
            try {
                serverSocket = bluetoothAdapter?.listenUsingRfcommWithServiceRecord(NAME, MY_UUID)
                Log.d("BTIntercom", "Server started, waiting for connection...")
                activeSocket = serverSocket?.accept()
                listener.onConnected()
                startIntercom()
            } catch (e: IOException) {
                Log.e("BTIntercom", "Server failed", e)
                listener.onDisconnected()
            }
        }.start()
    }

    fun connectToDevice(deviceAddress: String) {
        val device = bluetoothAdapter?.getRemoteDevice(deviceAddress)
        Thread {
            try {
                activeSocket = device?.createRfcommSocketToServiceRecord(MY_UUID)
                activeSocket?.connect()
                listener.onConnected()
                startIntercom()
            } catch (e: IOException) {
                Log.e("BTIntercom", "Connection failed", e)
                listener.onDisconnected()
            }
        }.start()
    }

    private fun startIntercom() {
        isRunning.set(true)
        Log.d("BTIntercom", "Intercom active!")

        // Init Audio
        audioRecord = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, SAMPLE_RATE, CHANNEL_CONFIG_IN, AUDIO_FORMAT, BUFFER_SIZE)
        audioTrack = AudioTrack(android.media.AudioManager.STREAM_VOICE_CALL, SAMPLE_RATE, CHANNEL_CONFIG_OUT, AUDIO_FORMAT, BUFFER_SIZE, AudioTrack.MODE_STREAM)

        // Attach Noise/Echo Cancellation
        if (audioRecord?.state == AudioRecord.STATE_INITIALIZED) {
            val sessionId = audioRecord!!.audioSessionId
            if (AcousticEchoCanceler.isAvailable()) {
                AcousticEchoCanceler.create(sessionId)?.enabled = true
                Log.d("BTIntercom", "AEC Enabled")
            }
            if (NoiseSuppressor.isAvailable()) {
                NoiseSuppressor.create(sessionId)?.enabled = true
                Log.d("BTIntercom", "NS Enabled")
            }
            if (AutomaticGainControl.isAvailable()) {
                AutomaticGainControl.create(sessionId)?.enabled = true
            }
        }

        audioRecord?.startRecording()
        audioTrack?.play()

        // Start I/O threads
        startRecordingThread()
        startPlaybackThread()
    }

    private fun startRecordingThread() {
        Thread {
            val buffer = ByteArray(BUFFER_SIZE)
            val outputStream = activeSocket?.outputStream
            var wasSpeaking = false
            while (isRunning.get()) {
                val read = audioRecord?.read(buffer, 0, BUFFER_SIZE) ?: 0
                if (read > 0) {
                    // 1. Manual Mute (Apply FIRST)
                    if (isLocalMuted.get()) {
                        for (i in 0 until read) buffer[i] = 0
                    } else {
                        // 2. Mic Gain Boost (Apply only if NOT muted)
                        for (i in 0 until read step 2) {
                            if (i + 1 < read) {
                                var sample = ((buffer[i + 1].toInt() shl 8) or (buffer[i].toInt() and 0xFF)).toShort()
                                sample = (sample * 1.5f).toInt().coerceIn(-32768, 32767).toShort()
                                buffer[i] = (sample.toInt() and 0xFF).toByte()
                                buffer[i + 1] = ((sample.toInt() shr 8) and 0xFF).toByte()
                            }
                        }
                    }

                    // 3. Voice Detection (Check AFTER potential muting)
                    val isSpeaking = isVoiceDetected(buffer, read)
                    if (isSpeaking != wasSpeaking) {
                        listener.onSpeakingStateChanged(true, isSpeaking)
                        wasSpeaking = isSpeaking
                    }
                    
                    try {
                        outputStream?.write(buffer, 0, read)
                        outputStream?.flush() // FORCE the Joiner audio out
                    } catch (e: IOException) {
                        listener.onDisconnected()
                        break
                    }
                }
            }
        }.start()
    }

    private fun startPlaybackThread() {
        Thread {
            val buffer = ByteArray(BUFFER_SIZE)
            val inputStream = activeSocket?.inputStream
            var wasSpeaking = false
            while (isRunning.get()) {
                try {
                    val read = inputStream?.read(buffer) ?: 0
                    if (read > 0) {
                        val isSpeaking = calculateRMS(buffer, read) > 500
                        
                        if (isSpeaking != wasSpeaking) {
                            listener.onSpeakingStateChanged(false, isSpeaking)
                            wasSpeaking = isSpeaking
                        }

                        audioTrack?.write(buffer, 0, read)
                    }
                } catch (e: IOException) {
                    isPassengerTalking.set(false)
                    listener.onDisconnected()
                    break
                }
            }
        }.start()
    }

    private fun calculateRMS(buffer: ByteArray, size: Int): Double {
        var sum = 0.0
        for (i in 0 until size - 1 step 2) {
            val sample = (buffer[i + 1].toInt() shl 8) or (buffer[i].toInt() and 0xFF)
            sum += sample.toDouble() * sample.toDouble()
        }
        return Math.sqrt(sum / (size / 2))
    }

    fun setMuted(muted: Boolean) {
        android.util.Log.d("BTInt", "Mute State Changed: $muted")
        isLocalMuted.set(muted)
    }

    private fun isVoiceDetected(buffer: ByteArray, size: Int): Boolean {
        return calculateRMS(buffer, size) > 150
    }

    fun stop() {
        isRunning.set(false)
        try {
            activeSocket?.close()
            serverSocket?.close()
            audioRecord?.stop()
            audioRecord?.release()
            audioTrack?.stop()
            audioTrack?.release()
        } catch (e: Exception) {
            Log.e("BTIntercom", "Cleanup failed", e)
        }
    }
}
