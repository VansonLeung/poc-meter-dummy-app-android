package com.vp.pocmeterdummyapp.serial

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.util.Log
import com.hoho.android.usbserial.driver.UsbSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import com.hoho.android.usbserial.util.SerialInputOutputManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException
import java.util.concurrent.Executors

/**
 * USB Serial Manager for FTDI communication with the KPOS device via Dock
 */
class UsbSerialManager(private val context: Context) {
    
    companion object {
        private const val TAG = "UsbSerialManager"
        private const val BAUD_RATE = 115200
        private const val DATA_BITS = 8
        private const val STOP_BITS = UsbSerialPort.STOPBITS_1
        private const val PARITY = UsbSerialPort.PARITY_NONE
        private const val READ_TIMEOUT = 1000
        private const val WRITE_TIMEOUT = 1000
    }
    
    private var usbSerialPort: UsbSerialPort? = null
    private var serialIoManager: SerialInputOutputManager? = null
    private val executor = Executors.newSingleThreadExecutor()
    
    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()
    
    private val _receivedData = MutableStateFlow<String?>(null)
    val receivedData: StateFlow<String?> = _receivedData.asStateFlow()
    
    private var messageBuffer = StringBuilder()
    
    enum class ConnectionState {
        DISCONNECTED,
        CONNECTING,
        CONNECTED,
        ERROR
    }
    
    interface DataReceivedListener {
        fun onDataReceived(data: String)
        fun onError(error: String)
    }
    
    private var dataListener: DataReceivedListener? = null
    
    fun setDataReceivedListener(listener: DataReceivedListener?) {
        dataListener = listener
    }
    
    /**
     * Get available USB serial devices
     */
    fun getAvailableDevices(): List<UsbSerialDriver> {
        val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
        return UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)
    }
    
    /**
     * Connect to the first available FTDI device
     */
    fun connect(): Boolean {
        _connectionState.value = ConnectionState.CONNECTING
        
        val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
        val availableDrivers = UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)
        
        if (availableDrivers.isEmpty()) {
            Log.e(TAG, "No USB serial devices found")
            _connectionState.value = ConnectionState.ERROR
            return false
        }
        
        // Use the first available driver (typically the FTDI device)
        val driver = availableDrivers[0]
        val connection = usbManager.openDevice(driver.device)
        
        if (connection == null) {
            Log.e(TAG, "USB permission not granted or connection failed")
            _connectionState.value = ConnectionState.ERROR
            return false
        }
        
        try {
            usbSerialPort = driver.ports[0]
            usbSerialPort?.open(connection)
            usbSerialPort?.setParameters(BAUD_RATE, DATA_BITS, STOP_BITS, PARITY)
            
            // Start IO manager for reading data
            startIoManager()
            
            _connectionState.value = ConnectionState.CONNECTED
            Log.d(TAG, "Connected to USB serial device")
            return true
            
        } catch (e: IOException) {
            Log.e(TAG, "Error connecting to USB serial: ${e.message}")
            _connectionState.value = ConnectionState.ERROR
            disconnect()
            return false
        }
    }
    
    /**
     * Connect to a specific USB device
     */
    fun connectToDevice(device: UsbDevice): Boolean {
        _connectionState.value = ConnectionState.CONNECTING
        Log.d(TAG, "connectToDevice called for: ${device.deviceName}")
        
        val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
        val availableDrivers = UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)
        Log.d(TAG, "Available drivers: ${availableDrivers.size}")
        
        val driver = availableDrivers.find { it.device == device }
        if (driver == null) {
            Log.e(TAG, "Device not found in available drivers")
            _connectionState.value = ConnectionState.ERROR
            return false
        }
        Log.d(TAG, "Found driver: ${driver.javaClass.simpleName}")
        
        val connection = usbManager.openDevice(device)
        if (connection == null) {
            Log.e(TAG, "USB permission not granted or openDevice failed")
            _connectionState.value = ConnectionState.ERROR
            return false
        }
        Log.d(TAG, "USB connection opened successfully")
        
        try {
            usbSerialPort = driver.ports[0]
            Log.d(TAG, "Opening port...")
            usbSerialPort?.open(connection)
            Log.d(TAG, "Setting parameters: BAUD=$BAUD_RATE, DATA_BITS=$DATA_BITS")
            usbSerialPort?.setParameters(BAUD_RATE, DATA_BITS, STOP_BITS, PARITY)
            
            // Enable DTR/RTS for proper flow control
            usbSerialPort?.dtr = true
            usbSerialPort?.rts = true
            Log.d(TAG, "DTR/RTS enabled")
            
            startIoManager()
            
            _connectionState.value = ConnectionState.CONNECTED
            Log.d(TAG, "Connection successful!")
            return true
            
        } catch (e: IOException) {
            Log.e(TAG, "Error connecting: ${e.message}")
            e.printStackTrace()
            _connectionState.value = ConnectionState.ERROR
            disconnect()
            return false
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected error: ${e.message}")
            e.printStackTrace()
            _connectionState.value = ConnectionState.ERROR
            disconnect()
            return false
        }
    }
    
    private fun startIoManager() {
        Log.d(TAG, "Starting IO Manager...")
        serialIoManager = SerialInputOutputManager(usbSerialPort, object : SerialInputOutputManager.Listener {
            override fun onNewData(data: ByteArray) {
                val hexData = data.joinToString(" ") { String.format("%02X", it) }
                Log.d(TAG, "Received ${data.size} bytes: $hexData")
                val received = String(data)
                Log.d(TAG, "Received as string: '$received'")
                
                // Buffer the data and look for complete messages
                messageBuffer.append(received)
                processMessageBuffer()
            }
            
            override fun onRunError(e: Exception) {
                Log.e(TAG, "Serial IO error: ${e.message}")
                _connectionState.value = ConnectionState.ERROR
                dataListener?.onError(e.message ?: "Unknown error")
            }
        })
        
        executor.submit(serialIoManager)
        Log.d(TAG, "IO Manager started")
    }
    
    private fun processMessageBuffer() {
        val buffer = messageBuffer.toString()
        val lines = buffer.split("\n")
        
        // Process complete messages (all but the last, which might be incomplete)
        for (i in 0 until lines.size - 1) {
            val message = lines[i].trim()
            if (message.isNotEmpty()) {
                Log.d(TAG, "Complete message: $message")
                _receivedData.value = message
                dataListener?.onDataReceived(message)
            }
        }
        
        // Keep the incomplete part in the buffer
        messageBuffer = StringBuilder(lines.last())
    }
    
    /**
     * Send data over USB serial
     */
    fun sendData(data: String): Boolean {
        if (_connectionState.value != ConnectionState.CONNECTED) {
            Log.e(TAG, "Not connected - cannot send")
            return false
        }
        
        if (usbSerialPort == null) {
            Log.e(TAG, "USB port is null - cannot send")
            return false
        }
        
        return try {
            val bytes = data.toByteArray()
            val hexData = bytes.joinToString(" ") { String.format("%02X", it) }
            Log.d(TAG, "Sending ${bytes.size} bytes: $hexData")
            Log.d(TAG, "Sending as string: '$data'")
            usbSerialPort?.write(bytes, WRITE_TIMEOUT)
            Log.d(TAG, "Send complete")
            true
        } catch (e: IOException) {
            Log.e(TAG, "Error sending data: ${e.message}")
            e.printStackTrace()
            false
        }
    }
    
    /**
     * Disconnect from USB serial
     */
    fun disconnect() {
        try {
            serialIoManager?.listener = null
            serialIoManager?.stop()
            serialIoManager = null
            
            usbSerialPort?.close()
            usbSerialPort = null
            
            _connectionState.value = ConnectionState.DISCONNECTED
            Log.d(TAG, "Disconnected")
        } catch (e: IOException) {
            Log.e(TAG, "Error disconnecting: ${e.message}")
        }
    }
    
    /**
     * Check if currently connected
     */
    fun isConnected(): Boolean {
        return _connectionState.value == ConnectionState.CONNECTED
    }
}
