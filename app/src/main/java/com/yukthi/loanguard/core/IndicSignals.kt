package com.yukthi.loanguard.core

/**
 * Sentence-level scam signals for Telugu, Hindi and Romanised Hindi/Telugu.
 * Indic languages glue words together and reorder them, so exact phrase lists miss real messages.
 * Instead each signal needs several word groups to appear in the SAME sentence.
 * The word lists are a starter set and should be reviewed by native speakers.
 */
object IndicSignals {
    private val te_inst = Regex("\u0C35\u0C46\u0C02\u0C1F\u0C28\u0C47|\u0C24\u0C15\u0C4D\u0C37\u0C23|\u0C07\u0C28\u0C4D\u0C38\u0C4D\u0C1F\u0C02\u0C1F\u0C4D|\u0C07\u0C28\u0C4D[\\u093C\\u200C]?\u0C38\u0C4D\u0C1F\u0C02\u0C1F\u0C4D")
    private val te_loan = Regex("\u0C32\u0C4B\u0C28\u0C4D|\u0C30\u0C41\u0C23|\u0C15\u0C4D\u0C2F\u0C3E\u0C37\u0C4D|\u0C21\u0C2C\u0C4D\u0C2C\u0C41")
    private val te_docA = Regex("\u0C21\u0C3E\u0C15\u0C4D\u0C2F\u0C41\u0C2E\u0C46\u0C02\u0C1F\u0C4D|\u0C2A\u0C24\u0C4D\u0C30\u0C3E\u0C32|\u0C38\u0C3F\u0C2C\u0C3F\u0C32\u0C4D")
    private val te_docB = Regex("\u0C05\u0C35\u0C38\u0C30\u0C02 \u0C32\u0C47\u0C26\u0C41|\u0C32\u0C47\u0C15\u0C41\u0C02\u0C21\u0C3E|\u0C05\u0C15\u0C4D\u0C15\u0C30\u0C4D\u0C32\u0C47\u0C26\u0C41|\u0C05\u0C35\u0C38\u0C30\u0C02 \u0C32\u0C47\u0C15\u0C41\u0C02\u0C21\u0C3E")
    private val te_advA = Regex("\u0C2E\u0C41\u0C02\u0C26\u0C41\u0C17\u0C3E|\u0C2E\u0C41\u0C02\u0C26\u0C47|\u0C05\u0C21\u0C4D\u0C35\u0C3E\u0C28\u0C4D\u0C38\u0C4D")
    private val te_pay = Regex("\u0C1A\u0C46\u0C32\u0C4D\u0C32\u0C3F\u0C02\u0C1A|\u0C15\u0C1F\u0C4D\u0C1F\u0C02\u0C21\u0C3F|\u0C15\u0C1F\u0C4D\u0C1F\u0C3E\u0C32\u0C3F|\u0C1C\u0C2E \u0C1A\u0C47\u0C2F|\u0C2A\u0C02\u0C2A\u0C02\u0C21\u0C3F|\u0C2A\u0C02\u0C2A\u0C3E\u0C32\u0C3F")
    private val te_money = Regex("\u20B9|\u0C30\u0C42|\u0C30\u0C42\u0C2A\u0C3E\u0C2F|\u0C2B\u0C40\u0C1C\u0C41|\u0C1A\u0C3E\u0C30\u0C4D\u0C1C\u0C40|\u0C1A\u0C3E\u0C30\u0C4D\u0C1C\u0C4D|\u0C30\u0C41\u0C38\u0C41\u0C2E\u0C41|\\d")
    private val te_dl = Regex("\u0C21\u0C4C\u0C28\u0C4D[\\u093C\\u200C]?\u0C32\u0C4B\u0C21\u0C4D|\u0C07\u0C28\u0C4D[\\u093C\\u200C]?\u0C38\u0C4D\u0C1F\u0C3E\u0C32\u0C4D")
    private val te_neg = Regex("\u0C35\u0C26\u0C4D\u0C26\u0C41|\u0C1A\u0C47\u0C2F\u0C15\u0C02\u0C21\u0C3F|\u0C15\u0C42\u0C21\u0C26\u0C41|\u0C1C\u0C3E\u0C17\u0C4D\u0C30\u0C24\u0C4D\u0C24")
    private val hi_inst = Regex("\u0924\u0941\u0930\u0902\u0924|\u092B[\\u093C\\u200C]?\u094C\u0930\u0928|\u0907\u0902\u0938\u094D\u091F\u0947\u0902\u091F|\u0907\u0902\u0938\u094D\u091F\u0948\u0902\u091F")
    private val hi_loan = Regex("\u0932\u094B\u0928|\u0915\u0930\u094D\u091C|\u090B\u0923|\u0915\u094D\u0930\u0947\u0921\u093F\u091F|\u0915\u0948\u0936|\u092A\u0948\u0938\u0947")
    private val hi_docA = Regex("\u0926\u0938\u094D\u0924\u093E\u0935\u0947\u091C|\u0921\u0949\u0915\u094D\u092F\u0942\u092E\u0947\u0902\u091F|\u0915\u093E\u0917\u091C|\u0938\u093F\u092C\u093F\u0932")
    private val hi_docB = Regex("\u0928\u0939\u0940\u0902 \u091A\u093E\u0939\u093F\u090F|\u091C[\\u093C\\u200C]?\u0930\u0942\u0930\u0924 \u0928\u0939\u0940\u0902|\u0915\u0947 \u092C\u093F\u0928\u093E|\u092C\u093F\u0928\u093E")
    private val hi_advA = Regex("\u092A\u0939\u0932\u0947|\u090F\u0921\u0935\u093E\u0902\u0938|\u0905\u0917\u094D\u0930\u093F\u092E|\u092A\u0947\u0936\u0917\u0940")
    private val hi_pay = Regex("\u091C\u092E\u093E|\u092D\u0947\u091C\u0947\u0902|\u092D\u0947\u091C\u093F\u090F|\u092D\u0947\u091C\u094B|\u091A\u0941\u0915\u093E\u090F\u0902|\u091A\u0941\u0915\u093E\u0913|\u0926\u0947\u0928\u093E \u0939\u094B\u0917\u093E|\u092A\u0947 \u0915\u0930\u0947\u0902|\u092D\u0930\u0947\u0902")
    private val hi_money = Regex("\u20B9|\u0930\u0941|\u0930\u0941\u092A\u092F\u0947|\u0930\u0941\u092A\u090F|\u092B\u0940\u0938|\u0936\u0941\u0932\u094D\u0915|\u091A\u093E\u0930\u094D\u091C|\\d")
    private val hi_dl = Regex("\u0921\u093E\u0909\u0928\u0932\u094B\u0921|\u0907\u0902\u0938\u094D\u091F\u0949\u0932|\u0907\u0902\u0938\u094D\u091F\u093E\u0932|\u0907\u0928\u0938\u094D\u091F\u0949\u0932")
    private val hi_neg = Regex("\u092E\u0924|\u0915\u092D\u0940 \u0928\u0939\u0940\u0902|\u0938\u093E\u0935\u0927\u093E\u0928|\u0927\u094D\u092F\u093E\u0928 \u0930\u0916\u0947\u0902")

    private val ro_advA = Regex("(?i)\\b(pehle|pahle|advance|munde|mundu)\\b")
    private val ro_pay = Regex("(?i)\\b(bhejo|bhejein|bhejiye|bhejen|jama|pay|chellinchandi|kattandi|dena hoga|de do)\\b")
    private val ro_money = Regex("(?i)(\u20B9|\\brs\\b|rupaye|rupees|fee|charge|\\d)")
    private val ro_inst = Regex("(?i)\\b(turant|foran|abhi|ventane|ventanE)\\b")
    private val ro_loan = Regex("(?i)\\b(loan|cash|paisa|paise|loanu)\\b")
    private val ro_docA = Regex("(?i)\\b(document|documents|documentlu|cibil)\\b")
    private val ro_docB = Regex("(?i)\\b(nahi chahiye|nahin chahiye|bina|avasaram ledu|lekunda|akkarledu)\\b")
    private val ro_dl = Regex("(?i)\\b(download|install|dowload)\\b")
    private val ro_neg = Regex("(?i)\\b(mat|kabhi nahi|vaddu|cheyakandi|saavdhan|savdhan)\\b")
    private val apk = Regex("(?i)\\bapk\\b")
    private val splitter = Regex("(?<![Rr][Ss])[.!?\\n\u0964]")

    private fun sentences(t: String) = t.split(splitter)
    private fun hasAll(t: String, vararg g: Regex) = sentences(t).any { s -> g.all { it.containsMatchIn(s) } }

    fun instant(t: String) =
        hasAll(t, te_inst, te_loan) || hasAll(t, hi_inst, hi_loan) || hasAll(t, ro_inst, ro_loan)

    fun noDocs(t: String) =
        hasAll(t, te_docA, te_docB) || hasAll(t, hi_docA, hi_docB) || hasAll(t, ro_docA, ro_docB)

    /** Pay money first. The caller must also confirm the text is about a loan. */
    fun advanceFee(t: String) =
        hasAll(t, te_advA, te_pay, te_money) || hasAll(t, hi_advA, hi_pay, hi_money) || hasAll(t, ro_advA, ro_pay, ro_money)

    /** An "APK" together with a download/install word in the same sentence, in any of these languages. */
    fun apkInstruction(t: String) =
        hasAll(t, apk, te_dl) || hasAll(t, apk, hi_dl) || hasAll(t, apk, ro_dl)

    /** Warning text such as "never install APK files" must not be flagged. */
    fun negated(t: String) = te_neg.containsMatchIn(t) || hi_neg_word(t) || ro_neg.containsMatchIn(t)

    private fun hi_neg_word(t: String) = Regex("(?<![\\p{L}\\p{M}])(" + hi_neg.pattern + ")(?![\\p{L}\\p{M}])").containsMatchIn(t)
}
