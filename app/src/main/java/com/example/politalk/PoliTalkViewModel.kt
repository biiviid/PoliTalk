package com.example.politalk

import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.example.politalk.audio.AudioRoutingManager
import com.example.politalk.bluetooth.BluetoothIntercomManager

import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.lifecycle.viewModelScope
import com.example.politalk.service.IntercomService
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class PoliTalkViewModel(application: Application) : AndroidViewModel(application) {
    private val bluetoothManager = application.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager.adapter
    private val audioRoutingManager = AudioRoutingManager(application)

    var connectionStatus by mutableStateOf("READY TO RIDE")
    var earbudStatus by mutableStateOf("Checking...")
    var isEarbudConnected by mutableStateOf(false)
    var isIntercomActive by mutableStateOf(false)
    var isMeSpeaking by mutableStateOf(false)
    var isPassengerSpeaking by mutableStateOf(false)
    var isMuted by mutableStateOf(false)
    var pairedDevices by mutableStateOf<List<android.bluetooth.BluetoothDevice>>(emptyList())

    private var intercomService: IntercomService? = null
    private var isBound = false

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: android.content.ComponentName?, service: IBinder?) {
            val binder = service as IntercomService.IntercomBinder
            intercomService = binder.getService()
            isBound = true
            
            // Sync initial mute state
            intercomService?.setMute(isMuted)
            
            observeServiceState()
        }

        override fun onServiceDisconnected(name: android.content.ComponentName?) {
            isBound = false
            intercomService = null
        }
    }

    init {
        checkEarbuds()
    }

    @SuppressLint("MissingPermission")
    fun updatePairedDevices() {
        pairedDevices = bluetoothAdapter?.bondedDevices?.toList() ?: emptyList()
    }

    fun checkEarbuds() {
        isEarbudConnected = audioRoutingManager.isBluetoothEarbudConnected()
        earbudStatus = if (isEarbudConnected) "Earbud: Connected" else "Phone Speaker Mode"
    }

    fun startIntercom(isServer: Boolean, deviceAddress: String? = null) {
        val intent = Intent(getApplication(), IntercomService::class.java).apply {
            putExtra("IS_SERVER", isServer)
            putExtra("DEVICE_ADDRESS", deviceAddress)
        }
        
        getApplication<Application>().startService(intent)
        getApplication<Application>().bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)

        isIntercomActive = true
        connectionStatus = if (isServer) "WAITING FOR PASSENGER" else "CONNECTING..."
    }

    private fun observeServiceState() {
        intercomService?.let { service ->
            viewModelScope.launch {
                service.isConnected.collectLatest { connected ->
                    connectionStatus = if (connected) "CONNECTED" else "READY TO RIDE"
                    if (!connected) {
                        isMeSpeaking = false
                        isPassengerSpeaking = false
                    }
                }
            }
            viewModelScope.launch {
                service.isMeSpeaking.collectLatest { isMeSpeaking = it }
            }
            viewModelScope.launch {
                service.isPassengerSpeaking.collectLatest { isPassengerSpeaking = it }
            }
        }
    }

    fun toggleMute() {
        isMuted = !isMuted
        if (intercomService != null) {
            intercomService?.setMute(isMuted)
        } else {
            // If service isn't bound yet, it will pick up the state when it binds
            android.util.Log.e("PoliTalkVM", "Mute toggled but service not bound")
        }
    }

    fun stopIntercom() {
        if (isBound) {
            getApplication<Application>().unbindService(serviceConnection)
            isBound = false
        }
        
        val intent = Intent(getApplication(), IntercomService::class.java)
        getApplication<Application>().stopService(intent)
        
        isIntercomActive = false
        isMeSpeaking = false
        isPassengerSpeaking = false
        connectionStatus = "READY TO RIDE"
    }
}
