package com.example.politalk.service

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.politalk.MainActivity
import com.example.politalk.R
import com.example.politalk.audio.AudioRoutingManager
import com.example.politalk.bluetooth.BluetoothIntercomManager
import android.bluetooth.BluetoothManager
import android.os.Binder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class IntercomService : Service(), BluetoothIntercomManager.IntercomListener {
    private val CHANNEL_ID = "PoliTalkServiceChannel"
    private var intercomManager: BluetoothIntercomManager? = null
    private var audioRoutingManager: AudioRoutingManager? = null

    private val _isConnected = MutableStateFlow(false)
    val isConnected = _isConnected.asStateFlow()

    private val _isMeSpeaking = MutableStateFlow(false)
    val isMeSpeaking = _isMeSpeaking.asStateFlow()

    private val _isPassengerSpeaking = MutableStateFlow(false)
    val isPassengerSpeaking = _isPassengerSpeaking.asStateFlow()

    inner class IntercomBinder : Binder() {
        fun getService(): IntercomService = this@IntercomService
    }

    private val binder = IntercomBinder()

    override fun onCreate() {
        super.onCreate()
        val bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        intercomManager = BluetoothIntercomManager(bluetoothManager.adapter, this)
        audioRoutingManager = AudioRoutingManager(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val isServer = intent?.getBooleanExtra("IS_SERVER", true) ?: true
        val deviceAddress = intent?.getStringExtra("DEVICE_ADDRESS")

        val notificationIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, notificationIntent,
            PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("PoliTalk Active")
            .setContentText("Intercom link is live.")
            .setSmallIcon(android.R.drawable.stat_sys_speakerphone)
            .setContentIntent(pendingIntent)
            .build()

        startForeground(1, notification)

        // Start Audio & Bluetooth
        audioRoutingManager?.setupAudioRouting()
        if (isServer) {
            intercomManager?.startServer()
        } else {
            deviceAddress?.let { intercomManager?.connectToDevice(it) }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        intercomManager?.stop()
        audioRoutingManager?.release()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder = binder

    fun setMute(muted: Boolean) {
        intercomManager?.setMuted(muted)
    }

    override fun onConnected() {
        _isConnected.value = true
    }

    override fun onDisconnected() {
        _isConnected.value = false
    }

    override fun onSpeakingStateChanged(isMe: Boolean, isSpeaking: Boolean) {
        if (isMe) {
            _isMeSpeaking.value = isSpeaking
        } else {
            _isPassengerSpeaking.value = isSpeaking
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                CHANNEL_ID, "PoliTalk Service Channel",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(serviceChannel)
        }
    }
}
