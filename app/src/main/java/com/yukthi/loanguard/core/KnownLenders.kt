package com.yukthi.loanguard.core

/** Major Indian banks and NBFCs. A name in a message proves nothing about who sent it. */
object KnownLenders {
    private val names = listOf(
        "SBI", "State Bank of India", "HDFC", "ICICI", "Axis Bank", "Kotak", "PNB", "Punjab National Bank",
        "Bank of Baroda", "Canara Bank", "Union Bank", "IDFC First", "IndusInd", "Yes Bank", "Bank of India",
        "Indian Bank", "Federal Bank", "Bajaj Finance", "Bajaj Finserv", "Tata Capital", "Mahindra Finance",
        "Muthoot Finance", "Shriram Finance", "LIC Housing Finance", "Aditya Birla Capital"
    )

    fun find(normalizedText: String): String? = names.firstOrNull { TextNorm.containsPhrase(normalizedText, it) }
}
