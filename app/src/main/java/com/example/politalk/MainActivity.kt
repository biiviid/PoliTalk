package com.example.politalk

import android.annotation.SuppressLint
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.politalk.ui.theme.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.viewmodel.compose.viewModel
import android.Manifest
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: PoliTalkViewModel = viewModel()
            
            // Permission Handling
            val permissions = arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.RECORD_AUDIO
            )
            
            val launcher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) { /* Handle results */ }

            LaunchedEffect(Unit) {
                launcher.launch(permissions)
            }

            PoliTalkTheme {
                PilotHUDScreen(viewModel)
            }
        }
    }
}

@Composable
fun PilotHUDScreen(viewModel: PoliTalkViewModel) {
    var showDevicePicker by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BrandDark)
    ) {
        // Subtle Gradient Background
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(BrandDeepBlue.copy(alpha = 0.3f), BrandDark)
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(48.dp))
            
            // Status Header
            StatusHeader(
                status = viewModel.connectionStatus, 
                subtitle = viewModel.earbudStatus,
                isWarning = !viewModel.isEarbudConnected
            )

            Spacer(modifier = Modifier.weight(1f))

            // The Pulse Visualizer
            PulseVisualizer(
                isMeActive = viewModel.isMeSpeaking,
                isPassengerActive = viewModel.isPassengerSpeaking,
                isMuted = viewModel.isMuted,
                onClick = { viewModel.toggleMute() }
            )
        
            if (viewModel.isIntercomActive) {
                Spacer(modifier = Modifier.height(32.dp))
                
                // Dedicated Exit Button
                Button(
                    onClick = { viewModel.stopIntercom() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.DarkGray.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("EXIT ROOM", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Glove-Friendly Controls
            ControlPanel(
                isActive = viewModel.isIntercomActive,
                viewModel = viewModel,
                onJoinClick = {
                    viewModel.updatePairedDevices()
                    showDevicePicker = true
                }
            )
            
            Spacer(modifier = Modifier.height(24.dp))
        }

        if (showDevicePicker) {
            DevicePickerDialog(
                devices = viewModel.pairedDevices,
                onDismiss = { showDevicePicker = false },
                onSelect = { device ->
                    viewModel.startIntercom(false, device.address)
                    showDevicePicker = false
                }
            )
        }
    }
}

@Composable
fun StatusHeader(status: String, subtitle: String, isWarning: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = status,
            style = MaterialTheme.typography.headlineMedium,
            color = if (isWarning && status == "READY TO RIDE") BrandPurple else BrandBlue,
            letterSpacing = 4.sp
        )
        Surface(
            modifier = Modifier.padding(top = 8.dp),
            shape = RoundedCornerShape(12.dp),
            color = if (isWarning) BrandPurple.copy(alpha = 0.1f) else GlassWhite,
            border = if (isWarning) borderStroke(BrandPurple.copy(alpha = 0.3f)) else null
        ) {
            Text(
                text = subtitle,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = if (isWarning) BrandPurple else TextSecondary
            )
        }
    }
}

@Composable
private fun borderStroke(color: Color) = androidx.compose.foundation.BorderStroke(1.dp, color)

@Composable
fun PulseVisualizer(
    isMeActive: Boolean,
    isPassengerActive: Boolean,
    isMuted: Boolean,
    onClick: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "")
    
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isMeActive || isPassengerActive) 1.2f else 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = LinearOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ), label = ""
    )

    val color = when {
        isMuted -> Color.Red
        isMeActive -> BrandBlue
        isPassengerActive -> BrandPurple
        else -> Color.Gray
    }

    Box(contentAlignment = Alignment.Center, modifier = Modifier.clickable { onClick() }) {
        // Outer Glow (Animated if anyone is active)
        Box(
            modifier = Modifier
                .size(if (isMeActive || isPassengerActive) 280.dp else 240.dp)
                .background(color.copy(alpha = 0.1f), CircleShape)
                .border(1.dp, color.copy(alpha = 0.2f), CircleShape)
        )
        
        // Secondary Ring
        Box(
            modifier = Modifier
                .size(if (isMeActive) 200.dp else 180.dp)
                .background(Color.Transparent, CircleShape)
                .border(2.dp, color.copy(alpha = 0.5f), CircleShape)
        )

        // The Core
        Box(
            modifier = Modifier
                .size(160.dp)
                .background(
                    Brush.radialGradient(colors = listOf(color, BrandDark)),
                    CircleShape
                )
                .border(2.dp, Color.White.copy(alpha = 0.2f), CircleShape)
        ) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = when {
                        isMuted -> Icons.Default.MicOff
                        isMeActive -> Icons.Default.Mic 
                        isPassengerActive -> Icons.Default.AccountCircle 
                        else -> Icons.Default.Bluetooth
                    },
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    tint = Color.White
                )
                Text(
                    text = if (isMeActive) "PILOT" else if (isPassengerActive) "PASSENGER" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.7f)
                )
            }
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
fun DevicePickerDialog(
    devices: List<android.bluetooth.BluetoothDevice>,
    onDismiss: () -> Unit,
    onSelect: (android.bluetooth.BluetoothDevice) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Passenger Phone", color = Color.White) },
        text = {
            Column {
                if (devices.isEmpty()) {
                    Text("No paired devices found. Pair in settings first.", color = TextSecondary)
                }
                devices.forEach { device ->
                    TextButton(
                        onClick = { onSelect(device) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(device.name ?: "Unknown Device", color = BrandBlue)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("CANCEL", color = BrandPurple) }
        },
        containerColor = BrandDark,
        textContentColor = Color.White
    )
}

@Composable
fun ControlPanel(isActive: Boolean, viewModel: PoliTalkViewModel, onJoinClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(GlassWhite)
            .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(24.dp))
            .padding(16.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        if (!isActive) {
            HUDButton(
                icon = Icons.Default.DirectionsBike, 
                label = "HOST", 
                onClick = { viewModel.startIntercom(true) }
            )
            HUDButton(
                icon = Icons.Default.Group, 
                label = "JOIN", 
                onClick = onJoinClick
            )
        } else {
            HUDButton(
                icon = Icons.Default.CallEnd, 
                label = "STOP", 
                color = BrandPurple, 
                onClick = { viewModel.stopIntercom() }
            )
        }
        HUDButton(icon = Icons.Default.Settings, label = "HUD")
    }
}

@Composable
fun HUDButton(icon: ImageVector, label: String, color: Color = Color.White, onClick: () -> Unit = {}) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(64.dp)
                .background(Color.White.copy(alpha = 0.05f), CircleShape)
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = color)
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
    }
}