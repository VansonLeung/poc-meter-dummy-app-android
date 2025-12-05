package com.vp.pocmeterdummyapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vp.pocmeterdummyapp.protocol.MeterProtocol
import com.vp.pocmeterdummyapp.serial.UsbSerialManager
import com.vp.pocmeterdummyapp.viewmodel.*
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaxiMeterScreen(
    viewModel: TaxiMeterViewModel = viewModel()
) {
    val meterState by viewModel.meterState.collectAsState()
    val connectionState by viewModel.connectionState.collectAsState()
    val logs by viewModel.logs.collectAsState()
    
    var fareInput by remember { mutableStateOf("12.50") }
    
    Scaffold(
        topBar = {
            TopAppBar(
                title = { 
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.DirectionsCar,
                            contentDescription = null,
                            tint = Color(0xFFFFD700)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Taxi Meter")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF1A1A2E)
                ),
                actions = {
                    // Connection status indicator
                    ConnectionStatusChip(connectionState)
                }
            )
        },
        containerColor = Color(0xFF16213E)
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp)
        ) {
            // Meter Display Card
            MeterDisplayCard(
                meterState = meterState,
                fareInput = fareInput,
                onFareInputChange = { fareInput = it },
                modifier = Modifier.fillMaxWidth()
            )
            
            Spacer(modifier = Modifier.height(16.dp))
            
            // Control Buttons
            ControlButtonsSection(
                meterState = meterState,
                connectionState = connectionState,
                fareInput = fareInput,
                onConnect = { viewModel.scanAndConnect() },
                onDisconnect = { viewModel.disconnect() },
                onStartTrip = { viewModel.startTrip() },
                onEndTrip = {
                    val amountCents = MeterProtocol.parseAmountToCents(fareInput)
                    if (amountCents != null) {
                        viewModel.updateFare(amountCents)
                        viewModel.endTripAndRequestPayment()
                    }
                },
                onReset = { viewModel.resetMeter() }
            )
            
            Spacer(modifier = Modifier.height(16.dp))
            
            // Payment Status Card
            if (meterState.paymentStatus != null) {
                PaymentStatusCard(
                    paymentStatus = meterState.paymentStatus!!,
                    transactionId = meterState.lastTransactionId,
                    failureReason = meterState.failureReason,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
            
            // Log Section
            LogSection(
                logs = logs,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Composable
fun ConnectionStatusChip(connectionState: UsbSerialManager.ConnectionState) {
    val (color, text) = when (connectionState) {
        UsbSerialManager.ConnectionState.CONNECTED -> Color(0xFF4CAF50) to "Connected"
        UsbSerialManager.ConnectionState.CONNECTING -> Color(0xFFFFC107) to "Connecting..."
        UsbSerialManager.ConnectionState.DISCONNECTED -> Color(0xFF9E9E9E) to "Disconnected"
        UsbSerialManager.ConnectionState.ERROR -> Color(0xFFF44336) to "Error"
    }
    
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = color.copy(alpha = 0.2f),
        modifier = Modifier.padding(end = 8.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(color, RoundedCornerShape(4.dp))
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = text,
                color = color,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
fun MeterDisplayCard(
    meterState: MeterState,
    fareInput: String,
    onFareInputChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0F3460)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Trip Status
            Text(
                text = when (meterState.tripState) {
                    TripState.IDLE -> "READY"
                    TripState.IN_PROGRESS -> "TRIP IN PROGRESS"
                    TripState.ENDED -> "TRIP ENDED"
                },
                color = when (meterState.tripState) {
                    TripState.IDLE -> Color(0xFF9E9E9E)
                    TripState.IN_PROGRESS -> Color(0xFF4CAF50)
                    TripState.ENDED -> Color(0xFFFFC107)
                },
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp
            )
            
            Spacer(modifier = Modifier.height(16.dp))
            
            // Fare Display / Input
            if (meterState.tripState == TripState.IDLE || meterState.tripState == TripState.IN_PROGRESS) {
                Text(
                    text = "FARE",
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 12.sp
                )
                OutlinedTextField(
                    value = fareInput,
                    onValueChange = onFareInputChange,
                    textStyle = LocalTextStyle.current.copy(
                        fontSize = 48.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.Center,
                        color = Color(0xFF00FF88)
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF00FF88),
                        unfocusedBorderColor = Color.Transparent,
                        cursorColor = Color(0xFF00FF88)
                    ),
                    prefix = {
                        Text(
                            text = "$",
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF00FF88)
                        )
                    }
                )
            } else {
                // Show final fare when trip ended
                Text(
                    text = "TOTAL FARE",
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 12.sp
                )
                Text(
                    text = MeterProtocol.formatAmount(meterState.currentAmount),
                    color = Color(0xFF00FF88),
                    fontSize = 56.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
fun ControlButtonsSection(
    meterState: MeterState,
    connectionState: UsbSerialManager.ConnectionState,
    fareInput: String,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onStartTrip: () -> Unit,
    onEndTrip: () -> Unit,
    onReset: () -> Unit
) {
    val isConnected = connectionState == UsbSerialManager.ConnectionState.CONNECTED
    
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Connection Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = if (isConnected) onDisconnect else onConnect,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isConnected) Color(0xFFF44336) else Color(0xFF4CAF50)
                )
            ) {
                Icon(
                    imageVector = if (isConnected) Icons.Default.Close else Icons.Default.Usb,
                    contentDescription = null
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (isConnected) "Disconnect" else "Connect USB")
            }
        }
        
        // Trip Control Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (meterState.tripState) {
                TripState.IDLE -> {
                    Button(
                        onClick = onStartTrip,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2196F3)),
                        enabled = isConnected
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Start Trip")
                    }
                }
                
                TripState.IN_PROGRESS -> {
                    Button(
                        onClick = onEndTrip,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF9800)),
                        enabled = isConnected && fareInput.isNotEmpty()
                    ) {
                        Icon(imageVector = Icons.Default.Done, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("End Trip & Request Payment")
                    }
                }
                
                TripState.ENDED -> {
                    Button(
                        onClick = onReset,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF9C27B0))
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("New Trip")
                    }
                }
            }
        }
    }
}

@Composable
fun PaymentStatusCard(
    paymentStatus: PaymentStatus,
    transactionId: String?,
    failureReason: String?,
    modifier: Modifier = Modifier
) {
    val (backgroundColor, icon, title, subtitle) = when (paymentStatus) {
        PaymentStatus.PENDING -> Quadruple(
            Color(0xFFFFC107),
            Icons.Default.HourglassEmpty,
            "Waiting for Payment",
            "Payment request sent to terminal..."
        )
        PaymentStatus.PROCESSING -> Quadruple(
            Color(0xFF2196F3),
            Icons.Default.Refresh,
            "Processing Payment",
            "Customer is completing payment..."
        )
        PaymentStatus.SUCCESS -> Quadruple(
            Color(0xFF4CAF50),
            Icons.Default.CheckCircle,
            "Payment Successful!",
            "Transaction: ${transactionId ?: "N/A"}"
        )
        PaymentStatus.FAILED -> Quadruple(
            Color(0xFFF44336),
            Icons.Default.Warning,
            "Payment Failed",
            failureReason ?: "Unknown error"
        )
    }
    
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = backgroundColor.copy(alpha = 0.15f)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = backgroundColor,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                Text(
                    text = title,
                    color = backgroundColor,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = subtitle,
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 14.sp
                )
            }
        }
    }
}

@Composable
fun LogSection(
    logs: List<LogEntry>,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0A0A0A)),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Text(
                text = "Communication Log",
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 12.sp,
                modifier = Modifier.padding(8.dp)
            )
            
            val listState = rememberLazyListState()
            
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp),
                reverseLayout = false
            ) {
                items(logs) { entry ->
                    LogEntryRow(entry)
                }
            }
        }
    }
}

@Composable
fun LogEntryRow(entry: LogEntry) {
    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val color = when (entry.level) {
        LogLevel.INFO -> Color(0xFF9E9E9E)
        LogLevel.SUCCESS -> Color(0xFF4CAF50)
        LogLevel.WARNING -> Color(0xFFFFC107)
        LogLevel.ERROR -> Color(0xFFF44336)
    }
    
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        Text(
            text = timeFormat.format(Date(entry.timestamp)),
            color = Color.White.copy(alpha = 0.4f),
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = entry.message,
            color = color,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

// Helper class for quadruple values
data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
