package com.vp.pocmeterdummyapp.protocol

/**
 * Communication protocol between Taxi Meter and KPOS Payment Terminal
 * 
 * Message Format: <MESSAGE_TYPE>:<PAYLOAD>\n
 */
object MeterProtocol {
    const val MESSAGE_TERMINATOR = "\n"
    const val MESSAGE_SEPARATOR = ":"
    
    // Message Types
    const val TRIP_END = "TRIP_END"              // Meter → KPOS: Trip ended, amount in cents
    const val PAYMENT_INIT = "PAYMENT_INIT"      // KPOS → Meter: Payment initiated
    const val PAYMENT_SUCCESS = "PAYMENT_SUCCESS" // KPOS → Meter: Payment completed
    const val PAYMENT_FAILED = "PAYMENT_FAILED"  // KPOS → Meter: Payment failed
    const val ACK = "ACK"                        // Both: Acknowledgment
    const val HEARTBEAT = "HEARTBEAT"            // Both: Connection check
    
    /**
     * Create a TRIP_END message
     * @param amountCents Amount in cents (e.g., 1250 for $12.50)
     */
    fun createTripEndMessage(amountCents: Int): String {
        return "$TRIP_END$MESSAGE_SEPARATOR$amountCents$MESSAGE_TERMINATOR"
    }
    
    /**
     * Create a PAYMENT_INIT message
     * @param amountCents Amount in cents
     */
    fun createPaymentInitMessage(amountCents: Int): String {
        return "$PAYMENT_INIT$MESSAGE_SEPARATOR$amountCents$MESSAGE_TERMINATOR"
    }
    
    /**
     * Create a PAYMENT_SUCCESS message
     * @param transactionId Transaction reference ID
     */
    fun createPaymentSuccessMessage(transactionId: String): String {
        return "$PAYMENT_SUCCESS$MESSAGE_SEPARATOR$transactionId$MESSAGE_TERMINATOR"
    }
    
    /**
     * Create a PAYMENT_FAILED message
     * @param reason Failure reason
     */
    fun createPaymentFailedMessage(reason: String): String {
        return "$PAYMENT_FAILED$MESSAGE_SEPARATOR$reason$MESSAGE_TERMINATOR"
    }
    
    /**
     * Create an ACK message
     * @param messageType The message type being acknowledged
     */
    fun createAckMessage(messageType: String): String {
        return "$ACK$MESSAGE_SEPARATOR$messageType$MESSAGE_TERMINATOR"
    }
    
    /**
     * Create a HEARTBEAT message
     */
    fun createHeartbeatMessage(): String {
        return "$HEARTBEAT$MESSAGE_TERMINATOR"
    }
    
    /**
     * Parse a received message
     * @return Pair of (messageType, payload) or null if invalid
     */
    fun parseMessage(message: String): Pair<String, String>? {
        // Remove all types of line endings, whitespace, and null characters
        val trimmed = message.trim()
            .replace("\r", "")
            .replace("\n", "")
            .replace("\u0000", "")  // Remove null bytes
            .filter { it.isLetterOrDigit() || it == ':' || it == '_' || it == '-' || it == '.' || it == ' ' }
        if (trimmed.isEmpty()) return null
        
        val parts = trimmed.split(MESSAGE_SEPARATOR, limit = 2)
        return if (parts.isNotEmpty()) {
            val type = parts[0].trim()
            val payload = if (parts.size > 1) parts[1].trim() else ""
            Pair(type, payload)
        } else {
            null
        }
    }
    
    /**
     * Format amount from cents to display string
     */
    fun formatAmount(amountCents: Int): String {
        val dollars = amountCents / 100
        val cents = amountCents % 100
        return "$${dollars}.${cents.toString().padStart(2, '0')}"
    }
    
    /**
     * Parse amount string to cents
     */
    fun parseAmountToCents(amountStr: String): Int? {
        return try {
            // Remove $ and convert to cents
            val cleaned = amountStr.replace("$", "").replace(",", "")
            val amount = cleaned.toDoubleOrNull() ?: return null
            (amount * 100).toInt()
        } catch (e: Exception) {
            null
        }
    }
}
