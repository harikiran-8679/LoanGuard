package com.yukthi.loanguard.core

import org.junit.Assert.assertEquals
import org.junit.Test

import java.time.ZoneId
import java.time.ZonedDateTime

private var passed = 0
private var failed = 0

private fun check(name: String, cond: Boolean) {
    if (cond) passed++ else { failed++; println("FAIL: $name") }
}

private fun ist(h: Int, m: Int): Long =
    ZonedDateTime.of(2026, 12, 17, h, m, 0, 0, ZoneId.of("Asia/Kolkata")).toInstant().toEpochMilli()

class CoreSelfTest {
@Test
fun coreChecks() {
    // ---------- RbiDirectory ----------
    val csv = "\uFEFFSr No,Name of the DLA,Name of the Regulated Entity\r\n" +
        "1,\"TestLend Instant\",\"TestBank Ltd, Mumbai\"\r\n" +
        "2,SampleCash Plus,SampleFin NBFC Pvt Ltd\n" +
        "3,\"Quote \"\"Q\"\" App\",Other Ltd\n"
    val dir = RbiDirectory.parseCsv(csv)
    check("csv parsed 3 rows", dir.entries.size == 3)
    check("csv quoted comma kept", dir.entries[0].lender == "TestBank Ltd, Mumbai")
    check("csv app column picked by header", dir.entries[1].appName == "SampleCash Plus")
    check("csv escaped quotes", dir.entries[2].appName == "Quote \"Q\" App")
    check("find exact", dir.find("testlend instant").size == 1)
    check("find ignores case and spacing", dir.find("  TESTLEND   instant ").size == 1)
    check("find stays conservative on extra words", dir.find("TestLend Instant App").isEmpty())
    check("find miss", dir.find("Totally Different").isEmpty())
    check("mentioned in text", dir.findMentioned("Please install TestLend Instant today").size == 1)
    check("short generic names not matched", RbiDirectory(listOf(DirectoryEntry("Pay", "X"))).findMentioned("pay now").isEmpty())

    // ---------- LinkAnalyzer ----------
    val bad = "Get instant loan in 5 minutes! Download: http://bit.ly/x9 or http://45.12.8.9/loan.apk " +
        "no documents, pay processing fee first. RBI approved app, allow contacts access"
    val r1 = LinkAnalyzer.analyze(bad, dir)
    check("bad message is HIGH", r1.level == RiskLevel.HIGH)
    val codes = r1.findings.map { it.code }.toSet()
    for (c in listOf("APK_LINK", "IP_HOST", "SHORT_LINK", "PLAIN_HTTP", "ADVANCE_FEE", "NO_DOCS", "INSTANT_HOOK",
        "RBI_APPROVED_CLAIM", "CONTACT_ACCESS", "NO_LENDER_NAMED")) {
        check("bad has $c", c in codes)
    }
    check("score capped at 100", r1.score <= 100)
    val ok = LinkAnalyzer.analyze("Lunch at 1? Map: https://maps.google.com/place/abc", dir)
    check("benign is LOW", ok.level == RiskLevel.LOW && ok.score == 0)
    val apkOnly = LinkAnalyzer.analyze("new app https://example.com/dl/app.apk?x=1", null)
    check("apk alone is MEDIUM", apkOnly.level == RiskLevel.MEDIUM)
    val named = LinkAnalyzer.analyze("Install TestLend Instant, a loan from TestBank Ltd", dir)
    check("directory match is informational", named.findings.any { it.code == "DIRECTORY_NAME_MATCH" && it.points == 0 })
    check("named lender message not flagged for lender", named.findings.none { it.code == "NO_LENDER_NAMED" })
    val hi = LinkAnalyzer.analyze("तुरंत लोन! बिना दस्तावेज, प्रोसेसिंग फीस भरें", null)
    check("hindi rules fire", hi.findings.map { it.code }.containsAll(listOf("INSTANT_HOOK", "NO_DOCS", "ADVANCE_FEE")))
    val te = LinkAnalyzer.analyze("తక్షణ రుణం! ప్రాసెసింగ్ ఫీజు కట్టండి", null)
    check("telugu rules fire", te.findings.map { it.code }.containsAll(listOf("INSTANT_HOOK", "ADVANCE_FEE")))
    val trail = LinkAnalyzer.analyze("see (http://45.12.8.9/a.apk).", null)
    check("trailing punctuation trimmed", trail.findings.any { it.code == "APK_LINK" })

    // ---------- Link Guard: the four cases tested on a real phone ----------
    val c1 = LinkAnalyzer.analyze("Instant \u20B950,000 loan! No documents. Pay \u20B9499 first. Download loan.apk.", dir)
    val c1codes = c1.findings.map { it.code }.toSet()
    check("case1 HIGH", c1.level == RiskLevel.HIGH)
    check("case1 advance fee", "ADVANCE_FEE" in c1codes)
    check("case1 apk file mention, not a link", "APK_FILE_MENTION" in c1codes && "APK_LINK" !in c1codes)
    check("case1 fee+apk combo", "COMBO_FEE_APK" in c1codes)
    check("case1 instant hook", "INSTANT_HOOK" in c1codes)
    val c2 = LinkAnalyzer.analyze("Get a personal loan in 10 minutes. Click the shortened link to apply.", dir)
    check("case2 MEDIUM", c2.level == RiskLevel.MEDIUM)
    val c3 = LinkAnalyzer.analyze(
        "Your bank offers a personal loan subject to eligibility and verification. Apply through the official banking app.", dir)
    check("case3 LOW and 0", c3.level == RiskLevel.LOW && c3.score == 0)
    check("case3 says unverifiable, not 'not found'",
        c3.findings.any { it.code == "LENDER_UNVERIFIABLE" && it.points == 0 } &&
            c3.findings.none { it.code == "NAMED_APP_NOT_IN_DIRECTORY" })
    check("case3 is loan related", c3.loanRelated)
    val c4 = LinkAnalyzer.analyze("Hey, are you coming to college tomorrow?", dir)
    check("case4 not loan related", !c4.loanRelated && c4.score == 0 && c4.findings.isEmpty())

    // advance-payment wording (needs loan context and a money word)
    for (t in listOf(
        "Loan approved! Send \u20B9500 before approval.",
        "Deposit 1000 rupees to activate your loan.",
        "Transfer the registration amount before disbursement. Loan offer.",
        "Your loan is ready. Pay Rs.299 in advance.",
        "Loan offer: pay Rs. 499 first."
    )) check("advance fee: $t", LinkAnalyzer.analyze(t, dir).findings.any { it.code == "ADVANCE_FEE" })
    for (t in listOf(
        "Pay \u20B9499 first.",
        "Loan reminder: pay your first EMI of \u20B95,000 by the 5th.",
        "Your EMI of Rs 500 is due on 5th. Thank you.",
        "Send 2 documents to get your loan."
    )) check("no advance fee: $t", LinkAnalyzer.analyze(t, dir).findings.none { it.code == "ADVANCE_FEE" })

    // APK: link vs instruction vs warning
    val a1 = LinkAnalyzer.analyze("Download loan.apk now", dir)
    check("bare apk file flagged as mention", a1.findings.any { it.code == "APK_FILE_MENTION" })
    val a2 = LinkAnalyzer.analyze("Get it here: http://example.com/loan.apk", dir)
    check("apk url is a link, not a mention",
        a2.findings.any { it.code == "APK_LINK" } && a2.findings.none { it.code == "APK_FILE_MENTION" })
    val a3 = LinkAnalyzer.analyze("Never install APK files sent in messages. Apply for a loan only in your bank's official app.", dir)
    check("warning text not flagged as apk", a3.findings.none { it.code == "APK_FILE_MENTION" })

    // named apps
    val n1 = LinkAnalyzer.analyze("Install FastRupee app today. Instant loan for you!", dir)
    check("named app missing from directory",
        n1.findings.any { it.code == "NAMED_APP_NOT_IN_DIRECTORY" && it.explanation.contains("FastRupee") })
    check("'Download Now' is not an app name", LinkAnalyzer.extractAppName("Download Now to get a loan") == null)
    check("trailing 'Now' trimmed", LinkAnalyzer.extractAppName("Install FastRupee Now") == "FastRupee")

    // thresholds
    check("19 points is LOW", RiskResult.from(listOf(Finding("X", 19, ""))).level == RiskLevel.LOW)
    check("20 points is MEDIUM", RiskResult.from(listOf(Finding("X", 20, ""))).level == RiskLevel.MEDIUM)
    check("60 points is HIGH", RiskResult.from(listOf(Finding("X", 60, ""))).level == RiskLevel.HIGH)

    // ---------- Package-ID matching (real RBI data has Play Store links) ----------
    val pdir = RbiDirectory.parseCsv("lender,app,package\nAcme Finance Ltd,QuickAcme,com.acme.quick\nOld Bank,OldApp,\n")
    check("package column parsed", pdir.findByPackage("com.acme.quick").size == 1 && pdir.findByPackage("COM.ACME.QUICK").size == 1)
    val genuine = InstalledApp("com.acme.quick", "QuickAcme", "com.android.vending", false, setOf(), setOf())
    val gr = AppRiskScorer.assess(genuine, pdir)
    check("genuine app matched by package", gr.result.findings.any { it.code == "IN_DIRECTORY" } && gr.result.level == RiskLevel.LOW)
    val fake = InstalledApp("com.evil.clone", "QuickAcme", "com.google.android.packageinstaller", false, setOf(), setOf())
    val fr = AppRiskScorer.assess(fake, pdir)
    check("same name, different package flagged", fr.result.findings.any { it.code == "NAME_COPY_DIFFERENT_PACKAGE" })
    check("name-only entry (no package) not flagged as copy",
        AppRiskScorer.assess(InstalledApp("x.y", "OldApp", "com.android.vending", false, setOf(), setOf()), pdir)
            .result.findings.none { it.code == "NAME_COPY_DIFFERENT_PACKAGE" })

    // ---------- Day-1 bugs found on the phone (v4 test round) ----------
    val teMsg = "\u0C2E\u0C40\u0C15\u0C41 \u0C35\u0C46\u0C02\u0C1F\u0C28\u0C47 \u20B950,000 \u0C32\u0C4B\u0C28\u0C4D \u0C15\u0C3E\u0C35\u0C3E\u0C32\u0C3E? " +
        "\u0C0E\u0C32\u0C3E\u0C02\u0C1F\u0C3F \u0C21\u0C3E\u0C15\u0C4D\u0C2F\u0C41\u0C2E\u0C46\u0C02\u0C1F\u0C4D\u0C32\u0C41 \u0C05\u0C35\u0C38\u0C30\u0C02 \u0C32\u0C47\u0C26\u0C41. " +
        "\u0C2E\u0C41\u0C02\u0C26\u0C41\u0C17\u0C3E \u20B9499 \u0C1A\u0C46\u0C32\u0C4D\u0C32\u0C3F\u0C02\u0C1A\u0C02\u0C21\u0C3F. " +
        "\u0C2E\u0C3E APK \u0C2F\u0C3E\u0C2A\u0C4D \u0C21\u0C4C\u0C28\u0C4D\u200C\u0C32\u0C4B\u0C21\u0C4D \u0C1A\u0C47\u0C38\u0C41\u0C15\u0C4B\u0C02\u0C21\u0C3F."
    val teRes = LinkAnalyzer.analyze(teMsg, dir)
    check("telugu scam is HIGH", teRes.level == RiskLevel.HIGH)
    val teCodes = teRes.findings.map { it.code }.toSet()
    check("telugu: instant, no docs, advance fee, apk",
        listOf("INSTANT_HOOK", "NO_DOCS", "ADVANCE_FEE", "APK_FILE_MENTION", "COMBO_FEE_APK").all { it in teCodes })
    val hiMsg = "\u0924\u0941\u0930\u0902\u0924 \u0932\u094B\u0928 \u092E\u093F\u0932\u0947\u0917\u093E. \u0915\u094B\u0908 \u0926\u0938\u094D\u0924\u093E\u0935\u0947\u091C \u0928\u0939\u0940\u0902 \u091A\u093E\u0939\u093F\u090F. " +
        "\u092A\u0939\u0932\u0947 \u20B9499 \u091C\u092E\u093E \u0915\u0930\u0947\u0902."
    val hic = LinkAnalyzer.analyze(hiMsg, dir).findings.map { it.code }.toSet()
    check("hindi: instant, no docs, advance fee", listOf("INSTANT_HOOK", "NO_DOCS", "ADVANCE_FEE").all { it in hic })
    val rom = LinkAnalyzer.analyze("Turant loan milega. Pehle Rs 499 bhejo. Bina document. Download loan.apk", dir)
    check("romanised hindi scam is HIGH", rom.level == RiskLevel.HIGH)
    val teWarn = LinkAnalyzer.analyze("\u0C0E\u0C2A\u0C4D\u0C2A\u0C41\u0C21\u0C42 APK \u0C07\u0C28\u0C4D\u0C38\u0C4D\u0C1F\u0C3E\u0C32\u0C4D \u0C1A\u0C47\u0C2F\u0C35\u0C26\u0C4D\u0C26\u0C41. \u0C32\u0C4B\u0C28\u0C4D \u0C15\u0C4B\u0C38\u0C02 \u0C2C\u0C4D\u0C2F\u0C3E\u0C02\u0C15\u0C4D \u0C15\u0C3F \u0C35\u0C46\u0C33\u0C4D\u0C32\u0C02\u0C21\u0C3F.", dir)
    check("telugu warning not flagged as apk", teWarn.findings.none { it.code == "APK_FILE_MENTION" })

    // generic directory names must not count as a lender being named
    val gdir = RbiDirectory.parseCsv("lender,app,package\nMahindra Finance,Personal Loan,\nAditya Birla Capital,Kreditbee,\n")
    val bankMsg = LinkAnalyzer.analyze("You may be eligible for a personal loan of up to \u20B92,00,000, subject to credit assessment, KYC verification and applicable terms. Please visit your nearest bank branch for details.", gdir)
    check("generic name 'Personal Loan' ignored", bankMsg.findings.none { it.code == "DIRECTORY_NAME_MATCH" })
    check("bank branch message stays LOW", bankMsg.level == RiskLevel.LOW)
    val urgent = LinkAnalyzer.analyze("Need money urgently? Get a personal loan in 10 minutes. Limited-time offer. Apply through our link today.", gdir)
    check("urgent unnamed offer is MEDIUM", urgent.level == RiskLevel.MEDIUM && urgent.findings.any { it.code == "NO_LENDER_NAMED" })
    val kb = LinkAnalyzer.analyze("Official kreditbee loan offer! Pay \u20B9999 in advance and download our APK from http://example.invalid/loan.apk to receive instant approval.", gdir)
    check("real name still matched and scam still HIGH",
        kb.level == RiskLevel.HIGH && kb.findings.any { it.code == "DIRECTORY_NAME_MATCH" })
    val imm = LinkAnalyzer.analyze("Congratulations! Your \u20B925,000 loan is pre-approved. Download our application from http://192.0.2.10/quickloan.apk and receive money immediately.", gdir)
    check("'receive money immediately' is an instant hook", imm.findings.any { it.code == "INSTANT_HOOK" })

    // the real bundled RBI file (run from the project root)
    val realCsv = java.io.File("src/main/assets/rbi_dla.csv")
    if (realCsv.exists()) {
        val real = RbiDirectory.parseCsv(realCsv.readText(Charsets.UTF_8))
        check("real directory loads 1000+ apps", real.entries.size > 1000)
        check("real directory has package ids", real.entries.count { it.packageName.isNotEmpty() } > 500)
        val realBank = LinkAnalyzer.analyze("You may be eligible for a personal loan of up to \u20B92,00,000. Please visit your nearest bank branch for details.", real)
        check("real data: bank message has no directory match", realBank.findings.none { it.code == "DIRECTORY_NAME_MATCH" })
        val realKb = LinkAnalyzer.analyze("Download Kreditbee for a loan", real)
        check("real data: Kreditbee is found", realKb.findings.any { it.code == "DIRECTORY_NAME_MATCH" })
    }

    // ---------- AppRiskScorer ----------
    val P = "android.permission."
    val shady = InstalledApp("com.fast.rupeeloan", "Fast Rupee Loan", "com.google.android.packageinstaller", false,
        setOf(P + "READ_CONTACTS", P + "READ_SMS", P + "SYSTEM_ALERT_WINDOW"), setOf(P + "READ_CONTACTS", P + "READ_SMS"))
    val rs = AppRiskScorer.assess(shady, dir)
    check("shady app HIGH", rs.result.level == RiskLevel.HIGH)
    check("shady has combo", rs.result.findings.any { it.code == "COMBO_PATTERN" })
    check("shady not in directory", rs.result.findings.any { it.code == "NOT_IN_DIRECTORY" })
    val storeApp = InstalledApp("com.some.notes", "Notes", "com.android.vending", false,
        setOf(P + "READ_CONTACTS"), setOf(P + "READ_CONTACTS"))
    check("store non-loan app left alone", AppRiskScorer.assess(storeApp, dir).result.score == 0)
    val system = InstalledApp("com.android.dialer", "Phone", null, true, setOf(P + "READ_CONTACTS"), setOf(P + "READ_CONTACTS"))
    check("system app left alone", AppRiskScorer.assess(system, dir).result.score == 0)
    val listed = InstalledApp("com.testlend.app", "TestLend Instant", "com.android.vending", false, emptySet(), emptySet())
    val rl = AppRiskScorer.assess(listed, dir)
    check("listed store loan app is LOW", rl.result.level == RiskLevel.LOW && rl.result.findings.any { it.code == "IN_DIRECTORY" })
    val sideNonLoan = InstalledApp("org.game.x", "Cool Game", null, false, setOf(P + "CAMERA"), setOf(P + "CAMERA"))
    check("sideloaded game without people-data ignored", AppRiskScorer.assess(sideNonLoan, dir).result.score == 0)
    val scan = AppRiskScorer.scan(listOf(storeApp, listed, shady, system), dir)
    check("scan sorted, shady first", scan.first().app.packageName == "com.fast.rupeeloan")
    check("scan keeps loan-like, drops clean", scan.size == 2)
    check("emi token detected", AppRiskScorer.isLoanLike("EMI Helper", "com.x.y"))
    check("premier not loan-like", !AppRiskScorer.isLoanLike("Premier Notes", "com.premier.notes"))

    // ---------- ThreatClassifier ----------
    val t1 = ThreatClassifier.classify(
        "Pay immediately or we will send this to all your contacts and make your photos viral", ist(22, 30))
    val cats = t1.hits.map { it.category }.toSet()
    check("threat detected", t1.isThreat)
    check("threat categories", cats == setOf(ThreatCategory.CONTACT_THREAT, ThreatCategory.SHAMING_OR_IMAGES, ThreatCategory.PAYMENT_PRESSURE))
    check("22:30 is outside hours", t1.outsideRecoveryHours == true)
    check("10:00 is inside hours", ThreatClassifier.classify("hello", ist(10, 0)).outsideRecoveryHours == false)
    check("07:59 outside, 19:00 outside, 18:59 inside",
        ThreatClassifier.classify("x", ist(7, 59)).outsideRecoveryHours == true &&
            ThreatClassifier.classify("x", ist(19, 0)).outsideRecoveryHours == true &&
            ThreatClassifier.classify("x", ist(18, 59)).outsideRecoveryHours == false)
    check("no timestamp gives null", ThreatClassifier.classify("hello").outsideRecoveryHours == null)
    check("benign reminder not a threat", !ThreatClassifier.classify("Your EMI of Rs 500 is due on 5th. Thank you.").isThreat)
    val th = ThreatClassifier.classify("पैसे नहीं दिए तो पुलिस केस करेंगे और आपके रिश्तेदारों को बताएंगे")
    check("hindi threat", th.isThreat && th.hits.size == 2)
    val tt = ThreatClassifier.classify("డబ్బు కట్టకపోతే మీ ఫోటోలు వైరల్ చేస్తాం")
    check("telugu shaming", tt.isThreat && tt.hits.any { it.category == ThreatCategory.SHAMING_OR_IMAGES })
    check("romanised hindi", ThreatClassifier.classify("paise nahi diye to contacts ko bhej denge, jaldi pay karo").isThreat)
    check("single legal word alone is not a threat", !ThreatClassifier.classify("This is a legal action reminder").isThreat)
    check("fir only as whole word", !ThreatClassifier.classify("fire safety first").hits.any { it.phrase == "fir" })

    // ---------- EvidenceChain ----------
    var chain = emptyList<EvidenceRecord>()
    chain = EvidenceChain.append(chain, 1000L, "SMS +91-XXXX", "pay now")
    chain = EvidenceChain.append(chain, 2000L, "SMS +91-XXXX", "or we send to contacts")
    chain = EvidenceChain.append(chain, 3000L, "Notification", "last warning")
    check("chain verifies", EvidenceChain.verify(chain))
    check("empty chain verifies", EvidenceChain.verify(emptyList()))
    check("first prev is genesis", chain[0].prevHash == EvidenceChain.GENESIS)
    check("hash is 64 hex", chain[0].hash.length == 64 && chain[0].hash.all { it in "0123456789abcdef" })
    check("edited text detected", !EvidenceChain.verify(listOf(chain[0].copy(text = "edited"), chain[1], chain[2])))
    check("edited timestamp detected", !EvidenceChain.verify(listOf(chain[0], chain[1].copy(timestampMillis = 5L), chain[2])))
    check("deleted middle detected", !EvidenceChain.verify(listOf(chain[0], chain[2])))
    check("reordered detected", !EvidenceChain.verify(listOf(chain[1], chain[0], chain[2])))
    val a = EvidenceChain.append(emptyList(), 1L, "ab", "c")
    val b = EvidenceChain.append(emptyList(), 1L, "a", "bc")
    check("field boundaries unambiguous", a[0].hash != b[0].hash)

    // ---------- EvidenceCodec ----------
    var ch = emptyList<EvidenceRecord>()
    ch = EvidenceChain.append(ch, 111L, "WhatsApp | +91 98xxx", "line one\nline two | with pipe \u0C24\u0C46\u0C32\u0C41\u0C17\u0C41 \u0939\u093F\u0928\u094D\u0926\u0940")
    ch = EvidenceChain.append(ch, 222L, "SMS", "second")
    val enc = EvidenceCodec.encode(ch)
    val dec = EvidenceCodec.decode(enc)
    check("codec roundtrip equal", dec == ch)
    check("codec roundtrip still verifies", dec != null && EvidenceChain.verify(dec))
    check("codec rejects garbage", EvidenceCodec.decode("not a file") == null)
    check("codec rejects empty", EvidenceCodec.decode("") == null)
    check("codec rejects wrong field count", EvidenceCodec.decode("LG1\n1|2|3\n") == null)
    check("codec rejects bad base64", EvidenceCodec.decode("LG1\n0|1|@@@|@@@|a|b\n") == null)
    val tamperedFile = enc.replace("|222|", "|223|")
    val tdec = EvidenceCodec.decode(tamperedFile)
    check("tampered file decodes but fails verify", tdec != null && !EvidenceChain.verify(tdec))
    check("empty chain roundtrip", EvidenceCodec.decode(EvidenceCodec.encode(emptyList())) == emptyList<EvidenceRecord>())
    check("duplicate of last detected", EvidenceChain.isDuplicateOfLast(ch, "SMS", "second"))
    check("different text not duplicate", !EvidenceChain.isDuplicateOfLast(ch, "SMS", "other"))
    check("empty chain never duplicate", !EvidenceChain.isDuplicateOfLast(emptyList(), "SMS", "second"))

    println("passed=$passed failed=$failed")
    assertEquals("failed core checks (see FAIL lines in output)", 0, failed)
}
}
