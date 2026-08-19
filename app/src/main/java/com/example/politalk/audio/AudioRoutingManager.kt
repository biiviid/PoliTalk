package com.example.politalk.audio

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.util.Log

class AudioRoutingManager(private val context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    fun isBluetoothEarbudConnected(): Boolean {
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return devices.any { 
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || 
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP 
        }
    }

    fun setupAudioRouting() {
        if (isBluetoothEarbudConnected()) {
            Log.d("AudioRouting", "Bluetooth earbud detected. Starting SCO link.")
            audioManager.isBluetoothScoOn = true
            audioManager.startBluetoothSco()
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        } else {
            Log.d("AudioRouting", "No Bluetooth earbud. Falling back to phone speaker.")
            audioManager.isSpeakerphoneOn = true
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        }
    }

    fun release() {
        audioManager.stopBluetoothSco()
        audioManager.isBluetoothScoOn = false
        audioManager.isSpeakerphoneOn = false
        audioManager.mode = AudioManager.MODE_NORMAL
    }
}
