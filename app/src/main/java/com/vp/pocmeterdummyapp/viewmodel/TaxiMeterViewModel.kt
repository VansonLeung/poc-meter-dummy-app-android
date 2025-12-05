package com.vp.pocmeterdummyapp.viewmodel

import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vp.pocmeterdummyapp.protocol.MeterProtocol
import com.vp.pocmeterdummyapp.serial.UsbSerialManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class TaxiMeterViewModel(application: Application) : AndroidViewModel(application) {
    
    companion object {
        private const val ACTION_USB_PERMISSION = "com.vp.pocmeterdummyapp.USB_PERMISSION"
    }
    
    private val usbSerialManager = UsbSerialManager(application)
    
    // Connection state
    val connectionState = usbSerialManager.connectionState
    
    // UI State
    private val _meterState = MutableStateFlow(MeterState())
    val meterState: StateFlow<MeterState> = _meterState.asStateFlow()
    
    // Logs for debugging
    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()
    
    private val usbPermissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (ACTION_USB_PERMISSION == intent?.action) {
                synchronized(this) {
                    val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                    }
                    
                    if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) {
                        device?.let {
                            addLog("USB permission granted, connecting...")
                            connectToDevice(it)
                        }
                    } else {
                        addLog("USB permission denied", LogLevel.ERROR)
                    }
                }
            }
        }
    }
    
    init {
        // Register USB permission receiver
        val filter = IntentFilter(ACTION_USB_PERMISSION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getApplication<Application>().registerReceiver(usbPermissionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            getApplication<Application>().registerReceiver(usbPermissionReceiver, filter)
        }
        
        // Setup data listener
        usbSerialManager.setDataReceivedListener(object : UsbSerialManager.DataReceivedListener {
            override fun onDataReceived(data: String) {
                handleReceivedMessage(data)
            }
            
            override fun onError(error: String) {
                addLog("Serial error: $error", LogLevel.ERROR)
            }
        })
    }
    
    override fun onCleared() {
        super.onCleared()
        try {
            getApplication<Application>().unregisterReceiver(usbPermissionReceiver)
        } catch (e: Exception) {
            // Ignore if not registered
        }
        usbSerialManager.disconnect()
    }
    
    /**
     * Scan and connect to USB serial device
     */
    fun scanAndConnect() {
        viewModelScope.launch {
            addLog("Scanning for USB devices...")
            
            val devices = usbSerialManager.getAvailableDevices()
            addLog("Found ${devices.size} USB driver(s)", if (devices.isEmpty()) LogLevel.WARNING else LogLevel.INFO)
            
            if (devices.isEmpty()) {
                addLog("No USB serial devices found. Make sure USB cable is connected.", LogLevel.ERROR)
                return@launch
            }
            
            // Log device details
            devices.forEachIndexed { index, driver ->
                val device = driver.device
                addLog("Device $index: ${device.deviceName} VID=${device.vendorId} PID=${device.productId}", LogLevel.INFO)
            }
            
            val usbManager = getApplication<Application>().getSystemService(Context.USB_SERVICE) as UsbManager
            val device = devices[0].device
            
            if (usbManager.hasPermission(device)) {
                addLog("Permission granted, connecting...", LogLevel.INFO)
                connectToDevice(device)
            } else {
                addLog("Requesting USB permission for ${device.deviceName}...", LogLevel.INFO)
                val permissionIntent = PendingIntent.getBroadcast(
                    getApplication(),
                    0,
                    Intent(ACTION_USB_PERMISSION),
                    PendingIntent.FLAG_MUTABLE
                )
                usbManager.requestPermission(device, permissionIntent)
            }
        }
    }
    
    private fun connectToDevice(device: UsbDevice) {
        viewModelScope.launch {
            addLog("Attempting to connect to ${device.deviceName}...", LogLevel.INFO)
            val success = usbSerialManager.connectToDevice(device)
            if (success) {
                addLog("Connected to USB serial device successfully!", LogLevel.SUCCESS)
                addLog("Ready to send/receive data", LogLevel.SUCCESS)
                _meterState.value = _meterState.value.copy(isConnected = true)
            } else {
                addLog("Failed to connect to USB serial device", LogLevel.ERROR)
                addLog("Check: USB cable, permissions, device compatibility", LogLevel.WARNING)
            }
        }
    }
    
    /**
     * Disconnect from USB serial
     */
    fun disconnect() {
        usbSerialManager.disconnect()
        _meterState.value = _meterState.value.copy(isConnected = false)
        addLog("Disconnected")
    }
    
    /**
     * Start a new taxi trip
     */
    fun startTrip() {
        _meterState.value = _meterState.value.copy(
            tripState = TripState.IN_PROGRESS,
            currentAmount = 0,
            paymentStatus = null
        )
        addLog("Trip started", LogLevel.INFO)
    }
    
    /**
     * Update the fare amount (simulating meter running)
     */
    fun updateFare(amountCents: Int) {
        _meterState.value = _meterState.value.copy(currentAmount = amountCents)
    }
    
    /**
     * End the trip and send amount to KPOS
     */
    fun endTripAndRequestPayment() {
        val amount = _meterState.value.currentAmount
        if (amount <= 0) {
            addLog("Invalid amount", LogLevel.ERROR)
            return
        }
        
        _meterState.value = _meterState.value.copy(
            tripState = TripState.ENDED,
            paymentStatus = PaymentStatus.PENDING
        )
        
        // Send TRIP_END message to KPOS
        val message = MeterProtocol.createTripEndMessage(amount)
        val hexData = message.toByteArray().joinToString(" ") { String.format("%02X", it) }
        addLog("TX raw: $hexData", LogLevel.INFO)
        val success = usbSerialManager.sendData(message)
        
        if (success) {
            addLog("Sent TRIP_END: ${MeterProtocol.formatAmount(amount)}", LogLevel.SUCCESS)
        } else {
            addLog("Failed to send TRIP_END message", LogLevel.ERROR)
            _meterState.value = _meterState.value.copy(paymentStatus = PaymentStatus.FAILED)
        }
    }
    
    /**
     * Handle received messages from KPOS
     */
    private fun handleReceivedMessage(rawMessage: String) {
        val hexData = rawMessage.toByteArray().joinToString(" ") { String.format("%02X", it) }
        addLog("RX raw: $hexData", LogLevel.INFO)
        addLog("Received: $rawMessage", LogLevel.INFO)
        
        val parsed = MeterProtocol.parseMessage(rawMessage)
        if (parsed == null) {
            addLog("Failed to parse message", LogLevel.ERROR)
            return
        }
        
        val (messageType, payload) = parsed
        
        when (messageType) {
            MeterProtocol.PAYMENT_INIT -> {
                addLog("Payment initiated by KPOS", LogLevel.INFO)
                _meterState.value = _meterState.value.copy(
                    paymentStatus = PaymentStatus.PROCESSING
                )
                // Send ACK
                usbSerialManager.sendData(MeterProtocol.createAckMessage(MeterProtocol.PAYMENT_INIT))
            }
            
            MeterProtocol.PAYMENT_SUCCESS -> {
                addLog("Payment SUCCESS! Transaction: $payload", LogLevel.SUCCESS)
                _meterState.value = _meterState.value.copy(
                    paymentStatus = PaymentStatus.SUCCESS,
                    lastTransactionId = payload
                )
                // Send ACK
                usbSerialManager.sendData(MeterProtocol.createAckMessage(MeterProtocol.PAYMENT_SUCCESS))
            }
            
            MeterProtocol.PAYMENT_FAILED -> {
                addLog("Payment FAILED: $payload", LogLevel.ERROR)
                _meterState.value = _meterState.value.copy(
                    paymentStatus = PaymentStatus.FAILED,
                    failureReason = payload
                )
            }
            
            MeterProtocol.ACK -> {
                addLog("ACK received for: $payload", LogLevel.INFO)
            }
            
            MeterProtocol.HEARTBEAT -> {
                // Respond to heartbeat
                usbSerialManager.sendData(MeterProtocol.createAckMessage(MeterProtocol.HEARTBEAT))
            }
            
            else -> {
                addLog("Unknown message type: $messageType", LogLevel.WARNING)
            }
        }
    }
    
    /**
     * Reset meter for new trip
     */
    fun resetMeter() {
        _meterState.value = MeterState(isConnected = _meterState.value.isConnected)
        addLog("Meter reset", LogLevel.INFO)
    }
    
    private fun addLog(message: String, level: LogLevel = LogLevel.INFO) {
        val entry = LogEntry(
            timestamp = System.currentTimeMillis(),
            message = message,
            level = level
        )
        _logs.value = listOf(entry) + _logs.value.take(99) // Keep last 100 logs
    }
}

data class MeterState(
    val isConnected: Boolean = false,
    val tripState: TripState = TripState.IDLE,
    val currentAmount: Int = 0, // in cents
    val paymentStatus: PaymentStatus? = null,
    val lastTransactionId: String? = null,
    val failureReason: String? = null
)

enum class TripState {
    IDLE,
    IN_PROGRESS,
    ENDED
}

enum class PaymentStatus {
    PENDING,
    PROCESSING,
    SUCCESS,
    FAILED
}

data class LogEntry(
    val timestamp: Long,
    val message: String,
    val level: LogLevel
)

enum class LogLevel {
    INFO,
    SUCCESS,
    WARNING,
    ERROR
}
