package com.yukthi.loanguard.core

/**
 * Link Guard: analyses a pasted/shared message as plain text. It never opens a link or downloads anything.
 * All checks are explainable heuristics; "no findings" never means "safe".
 */
object LinkAnalyzer {
    /** The screen checks at most this many characters and says so. */
    const val MAX_INPUT = 20_000

    /** Site endings a bare site name may have (urlRegex). Day 10: also read by [OcrUrlRepair]; the text is unchanged. */
    internal val siteEndings = listOf(
        "com", "in", "net", "org", "co", "info", "biz", "online", "site", "app", "link", "live", "io", "me", "xyz", "top",
        "click", "icu", "buzz", "loan", "cfd", "sbs", "rest", "cyou"
    )

    private val urlRegex = Regex(
        "(?i)(https?://[^\\s<>\"']+|www\\.[^\\s<>\"']+|\\b(?:bit\\.ly|tinyurl\\.com|t\\.co|cutt\\.ly|rb\\.gy|is\\.gd|shorturl\\.at)/[^\\s<>\"']+)|" +
            // Day 7: a bare site name with no http or www, such as "pay-kyc.top/login". Lower case only, so a missing
            // space after a full stop ("loan.Click here") is not read as a link; e-mail addresses are skipped.
            "(?-i:(?<![@\\w.-])(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+" +
            "(?:" + siteEndings.joinToString("|") + ")" +
            "(?![\\w-])(?:/[^\\s<>\"']*)?)"
    )
    internal val shorteners = setOf("bit.ly", "tinyurl.com", "t.co", "cutt.ly", "rb.gy", "is.gd", "shorturl.at")

    /**
     * Day 10: true when [token] (minus trailing punctuation) is one whole link as this analyser reads links: http(s)://
     * or www. or a shortener or bare site name, with a host that has a dot and a letter ending. Used by the picture
     * quality gate only; it never changes what is analysed.
     */
    internal fun isWellFormedUrl(token: String): Boolean {
        val t = token.trimEnd('.', ',', ')', ';', '!', '?', ']')
        if (urlRegex.matchEntire(t) == null) return false
        val host = UrlParts.parse(t).host
        val labels = host.split('.')
        return labels.size >= 2 && labels.all { it.isNotEmpty() } && labels.last().length >= 2 && labels.last().all { it in 'a'..'z' }
    }
    private val riskyTlds = setOf("xyz", "top", "click", "icu", "buzz", "loan", "cfd", "sbs", "rest", "cyou")
    private val ipv4 = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")

    // Day 7 URL checklist: a site name that puts a bank, payment or government brand next to an action word, as
    // look-alike sites do ("sbi-kyc-verify.in.net"). Official sites seldom name themselves this way.
    private val brandParts = setOf(
        "sbi", "hdfc", "icici", "axis", "kotak", "pnb", "canara", "idfc", "indusind", "yesbank", "bob", "paytm",
        "phonepe", "gpay", "googlepay", "bhim", "npci", "rbi", "uidai", "aadhaar", "aadhar", "bajaj", "lic", "irctc"
    )
    private val actionParts = setOf(
        "verify", "verification", "kyc", "update", "secure", "login", "claim", "reward", "rewards", "refund", "unlock",
        "activate", "support", "helpdesk", "bonus", "offer", "loan", "loans", "credit", "limit", "pan"
    )
    // "Limited-time offer" is urgency wording, not a company suffix.
    private val lenderWord = Regex("(?i)\\b(nbfc|bank|ltd|pvt)\\b|\\blimited\\b(?![\\s-]+(time|period|offer|deal|stock|seats|validity))")

    // "Instant 50,000 loan", "instant cash", "loan in 10 minutes"
    private val instantRegex = Regex(
        "(?i)(\\binstant\\b[^.!?\\n]{0,25}\\b(loan|cash|credit)\\b|\\bloan\\b[^.!?\\n]{0,15}\\b(in|within)\\s+\\d+\\s*(min|mins|minutes)\\b|" +
            "\\b(receive|get)\\s+(the\\s+)?(money|cash|loan)\\s+(immediately|instantly)\\b)"
    )

    // A payment verb, then an amount or fee word, then a "before you get anything" trigger. Needs loan context (checked in analyze).
    // "Pay your first EMI of 5,000 by the 5th" must NOT match, hence the negative look-ahead after "first".
    private val advanceRegex = Regex(
        "(?i)\\b(pay|send|deposit|transfer|remit)\\b[^.!?\\n]{0,40}?" +
            "(\u20B9|\\brs\\b\\.?|\\binr\\b|\\brupees?\\b|\\bfees?\\b|\\bcharges?\\b|\\bamount\\b)[^.!?\\n]{0,40}?" +
            "(\\bfirst\\b(?!\\s+(emi|installment|instalment|month|payment))|\\bin advance\\b|\\bupfront\\b|" +
            "\\bbefore\\s+(approval|disbursal|disbursement|the loan|loan|release|processing|you get)\\b|" +
            "\\bto\\s+(activate|release|unlock|process|get|receive|claim|avail)\\b|\\bfor approval\\b)|" +
            // "a file charge of Rs 350 must be paid before ..."
            "\\b(fee|charge|deposit|amount|duty)\\b[^.!?\\n]{0,40}?\\b(must|has to|have to|needs to|should) be paid\\b[^.!?\\n]{0,30}?\\bbefore\\b"
    )

    // A bare file name like "loan.apk", or "download/install ... apk". Warning sentences are removed first.
    private val apkMention = Regex("(?i)(\\b[\\w\\-]{1,40}\\.apk\\b|\\b(download|install|get|open|click|tap)\\b[^.!?\\n]{0,30}\\bapk\\b)")

    // Names a specific app: "download FastRupee", "install Cash Now app", or a "quoted name".
    private val namedAppRegex = Regex(
        "\\b(?i:download|install|get|apply (?:on|in|via|using|with|through))\\s+(?:the\\s+)?" +
            "([A-Z][A-Za-z0-9]{2,}(?:\\s+[A-Z][A-Za-z0-9]{2,}){0,2})"
    )
    // "on Navi app"
    private val appSuffixName = Regex("\\b(?i:on|from|in|via|using)\\s+(?:the\\s+)?([A-Z][A-Za-z0-9]{2,})\\s+(?i:app)\\b")
    private val quotedName = Regex("[\"\u201C]([A-Za-z0-9][A-Za-z0-9 ]{2,30})[\"\u201D]")
    private val nameStop = setOf(
        "now", "the", "our", "this", "that", "app", "apk", "from", "here", "today", "link", "it", "your",
        "my", "play", "google", "store", "official", "free", "new"
    )

    private const val ADVANCE_FEE_TEXT =
        "Asks for a fee or payment before the loan is paid out. This is the most common loan scam pattern."

    private class Rule(
        val code: String,
        val points: Int,
        val explanation: String,
        val phrases: List<String>,
        val regex: Regex? = null
    )

    // Starter lexicon (English, Romanised Hindi/Telugu, Hindi and Telugu script). Review with native speakers.
    private val rules = listOf(
        Rule("ADVANCE_FEE", 25, ADVANCE_FEE_TEXT,
            listOf("pay first")),
        Rule("OTP_REQUEST", 20,
            "Asks you to share an OTP. A genuine lender never needs your OTP in a message.",
            listOf("share otp", "send otp", "share your otp", "send your otp", "otp batao",
                "\u0913\u091F\u0940\u092A\u0940 \u092C\u0924\u093E\u090F\u0902")),
        Rule("RBI_APPROVED_CLAIM", 15,
            "Claims an app is \"RBI approved\". RBI does not approve or certify apps, so this claim is a red flag. Check the lender in RBI's public directory instead.",
            listOf("rbi approved", "approved by rbi", "rbi certified", "certified by rbi")),
        // Information only: anyone can write it, so it neither adds to nor takes from the score.
        Rule("RBI_REGULATED_CLAIM", 0,
            "Says it is RBI regulated or registered. Anyone can write that. Look up the lender in RBI's public directory.",
            listOf("rbi regulated", "rbi registered", "regulated by rbi", "registered with rbi")),
        Rule("CONTACT_ACCESS", 15,
            "Talks about getting access to your contacts or gallery. Legitimate lenders do not need them.",
            listOf("access to your contacts", "allow contacts", "contact list access", "allow access to contacts",
                "contacts permission", "gallery access", "allow gallery", "access to your gallery")),
        Rule("NO_DOCS", 10,
            "Promises a loan with no documents or credit check, a common hook for predatory apps.",
            listOf("no documents", "without documents", "no cibil", "no credit check", "bina document",
                "bina documents", "bina cibil", "\u092C\u093F\u0928\u093E \u0926\u0938\u094D\u0924\u093E\u0935\u0947\u091C",
                "\u092C\u093F\u0928\u093E \u0915\u093E\u0917\u091C",
                "\u0C21\u0C3E\u0C15\u0C4D\u0C2F\u0C41\u0C2E\u0C46\u0C02\u0C1F\u0C4D\u0C38\u0C4D \u0C32\u0C47\u0C15\u0C41\u0C02\u0C21\u0C3E")),
        Rule("INSTANT_HOOK", 10,
            "Uses instant-cash wording typical of predatory loan ads.",
            listOf("instant approval", "turant loan", "\u0924\u0941\u0930\u0902\u0924 \u0932\u094B\u0928",
                "\u0C24\u0C15\u0C4D\u0C37\u0C23 \u0C30\u0C41\u0C23\u0C02",
                "\u0C24\u0C15\u0C4D\u0C37\u0C23\u0C2E\u0C47 \u0C32\u0C4B\u0C28\u0C4D"),
            instantRegex),
        Rule("REMOTE_ACCESS", 25,
            "Asks you to install or open a screen-sharing app. Anyone who can see your screen can see your OTPs and PINs.",
            emptyList()),
        Rule("PIN_REQUEST", 20,
            "Asks for your UPI PIN, card PIN or CVV. You never need to share a PIN to receive money.",
            emptyList()),
        Rule("KYC_PHISH", 10,
            "Mentions KYC update or expiry, a common phishing hook.",
            listOf("update kyc", "kyc expired", "kyc pending", "kyc update")),
        Rule("URGENCY", 8,
            "Creates artificial urgency to rush your decision.",
            listOf("limited time", "last chance", "act now", "expires today", "today only", "offer ends", "hurry up",
                "\u0C1A\u0C3F\u0C35\u0C30\u0C3F \u0C05\u0C35\u0C15\u0C3E\u0C36\u0C02",
                "\u0905\u0902\u0924\u093F\u092E \u092E\u094C\u0915\u093E"))
    )
    // Wording that makes a mention of a loan read like an offer, not like friends talking about one.
    private val offerWords = Regex(
        "(?i)\\b(approv\\w*|sanction\\w*|disburs\\w*|offer\\w*|appl(y|ication)|instant|eligib\\w*|pre-?approved|releas\\w*|" +
            "activat\\w*|unlock\\w*|ready|credited|limit|loan (of|amount|file|account|app|pass|ready|ke|kosam))\\b|" +
            "(\u20B9|\\brs\\b\\.?)\\s*[\\d,]{4,}|मंज[ूु]र|पास|ऑफर|आवेदन|जारी|రుణం|మంజూర|విడుదల|పాస్|పొంద"
    )

    // Phrases for OTP and contact demands that the fixed lists miss. Read only outside warning sentences.
    private val otpRequest = Regex(
        "(?i)(?<!\\bwill )(?<!'ll )\\b(share|send|tell|give|forward|reply with)\\b[^.!?\\n]{0,25}?\\botp\\b|" +
            "\\botp\\b[^.!?\\n]{0,20}?\\b(batao|bataiye|bhejo|bhejiye|cheppandi|pampandi|share kar\\w*)\\b|" +
            "ओटीपी[^.!?\u0964\\n]{0,20}?(भेज|बता)|ఓటీపీ[^.!?\\n]{0,20}?(చెప్పండి|పంపండి)|" +
            // Mixed messages: the word OTP in Latin letters with a Hindi, Telugu or Romanised request.
            "(\\botp\\b|ओटीपी|ఓటీపీ)[^.!?\u0964\\n]{0,30}?(भेजें|भेजो|भेजिए|बताएं|बताएँ|बताओ|बताइए|दीजिए|दें|చెప్పండి|పంపండి|share చేయండి|" +
            "\\bbhejein\\b|\\bbatayein\\b|\\bde do\\b|\\bdijiye\\b)|" +
            "(भेजें|भेजो|बताएं|बताओ)[^.!?\u0964\\n]{0,20}?(\\botp\\b|ओटीपी)"
    )

    // Unrequested "approved" or "credited" news, and KYC news, that push a link while naming nobody.
    private val approvalNews = Regex(
        "(?i)\\bloan\\b[^!?\\n]{0,60}?\\b(approved|sanctioned|pre-?approved)\\b|\\b(approved|sanctioned)\\b[^!?\\n]{0,40}?\\bloan\\b|" +
            "(\u20B9|\\brs\\b\\.?)\\s*[\\d,]{4,}[^!?\\n]{0,30}?\\bcredited\\b|(लोन|ऋण)[^!?\u0964\\n]{0,30}?मंज[ूु]र|(రుణం|లోన్)[^!?\\n]{0,30}?మంజూర"
    )
    private val remoteApp =
        "(anydesk|any desk|teamviewer|team viewer|quicksupport|quick support|rustdesk|airdroid|ammyy|alpemix)"
    private val remoteAccess = Regex(
        "(?i)\\b(install|download|open|start|turn on|enable)\\b[^.!?\u0964\\n]{0,30}?\\b$remoteApp\\b|" +
            "\\b$remoteApp\\b[^.!?\u0964\\n]{0,30}?(\\b(install|download|karo|kariye|cheyandi|cheyyandi)\\b|डाउनलोड|इंस्टॉल|డౌన్‌లోడ్|ఇన్‌స్టాల్)|" +
            "\\bshare (your |the )?(phone |mobile )?screen\\b|\\bscreen ?shar(e|ing)\\b|स्क्रीन शेयर|స్క్రీన్ షేర్"
    )
    private val secret = "(upi pin|upi-pin|mpin|m-pin|atm pin|card pin|debit card pin|pin number|cvv|net ?banking password)"
    private val pinRequest = Regex(
        "(?i)\\b(share|send|tell|give|reply with|provide|need|require)\\b[^.!?\u0964\\n]{0,25}?\\b$secret\\b|" +
            "\\b(enter|type)\\b[^.!?\u0964\\n]{0,20}?\\b(upi )?pin\\b[^.!?\u0964\\n]{0,30}?\\bto (receive|get|claim|credit)\\b|" +
            "\\b$secret\\b[^.!?\u0964\\n]{0,20}?(\\b(batao|bataiye|bhejo|bhejiye|dijiye|cheppandi|pampandi)\\b|बताएं|बताओ|भेजें|భేజ|చెప్పండి|పంపండి)|" +
            "पिन[^.!?\u0964\\n]{0,20}?(बताएं|बताओ|बताइए|भेजें|भेजो)|పిన్[^.!?\\n]{0,20}?(చెప్పండి|పంపండి)"
    )
    private val kycWord = Regex("(?i)\\bkyc\\b|केवाईसी|కేవైసీ")
    private val contactDemand = Regex(
        "(?i)\\bcontacts access\\b|" +
            "(कॉन्टैक्ट|गैलरी)[^.!?\u0964\\n]{0,30}?(अनुमति|इजाजत|इजाज़त|एक्सेस)|" +
            "(కాంటాక్ట్స్|గ్యాలరీ)[^.!?\\n]{0,20}?(యాక్సెస్|అనుమతి)"
    )

    private val loanWords = listOf("loan", "\u0932\u094B\u0928", "\u0C30\u0C41\u0C23\u0C02", "\u0C32\u0C4B\u0C28\u0C4D", "emi", "cash advance",
        "\u0915\u0930\u094D\u091C", "\u090B\u0923")

    private val loanInflections = listOf("loans")

    private val demandCodes = setOf("ADVANCE_FEE", "OTP_REQUEST", "CONTACT_ACCESS", "REMOTE_ACCESS", "PIN_REQUEST")

    fun analyze(raw: String, rbi: RbiDirectory? = null): RiskResult {
        // A directory that did not load says nothing about any name.
        val directory = rbi?.takeIf { it.entries.isNotEmpty() }
        val input = TextNorm.clean(raw)
        val findings = ArrayList<Finding>()
        val nt = TextNorm.normalize(input)
        val demands = Warnings.demands(input)
        val demandsNt = TextNorm.normalize(demands)
        val urls = urlRegex.findAll(input).map { it.value.trimEnd('.', ',', ')', ';', '!', '?', ']') }.toList()
        for (u in urls) findings.addAll(analyzeUrl(u))
        val loanOffer = loanWords.any { TextNorm.containsPhrase(nt, it) }

        for (r in rules) {
            val demand = r.code in demandCodes
            val words = if (demand) demandsNt else nt
            val extra = when (r.code) {
                "OTP_REQUEST" -> otpRequest
                "CONTACT_ACCESS" -> contactDemand
                "REMOTE_ACCESS" -> remoteAccess
                "PIN_REQUEST" -> pinRequest
                else -> null
            }
            val hit = r.phrases.any { TextNorm.containsPhrase(words, it) } || (r.regex?.containsMatchIn(input) == true) ||
                (extra?.containsMatchIn(demands) == true)
            if (hit) findings.add(Finding(r.code, r.points, r.explanation))
        }

        // Telugu / Hindi / Romanised wording: several word groups in one sentence (see IndicSignals).
        if (findings.none { it.code == "INSTANT_HOOK" } && IndicSignals.instant(input)) {
            findings.add(Finding("INSTANT_HOOK", 10, "Uses instant-cash wording typical of predatory loan ads."))
        }
        if (findings.none { it.code == "NO_DOCS" } && IndicSignals.noDocs(input)) {
            findings.add(Finding("NO_DOCS", 10, "Promises a loan with no documents or credit check, a common hook for predatory apps."))
        }

        // Advance payment: wording like "Pay 499 first" only counts inside a loan context.
        // "Loan me some cash" is a request between friends; "credit" counts only together with offer wording.
        val withoutLend = input.replace(Regex("(?i)\\bloan (me|us)\\b"), " ")
        val loanContext = (loanWords + "credit").any { TextNorm.containsPhrase(TextNorm.normalize(withoutLend), it) } &&
            (offerWords.containsMatchIn(withoutLend) ||
                findings.any { it.code == "INSTANT_HOOK" || it.code == "NO_DOCS" } || KnownLenders.find(nt) != null ||
                directory?.findMentioned(input).orEmpty().isNotEmpty())
        // AdvanceFee already needs a fee word, so naming a loan is enough context for it.
        val namesLoan = loanWords.any { TextNorm.containsPhrase(TextNorm.normalize(withoutLend), it) }
        // A claim about RBI is made to sell a loan, even when the word "loan" is left out.
        val claimsRbi = findings.any { it.code == "RBI_REGULATED_CLAIM" || it.code == "RBI_APPROVED_CLAIM" }
        if (findings.none { it.code == "ADVANCE_FEE" } &&
            ((loanContext && (advanceRegex.containsMatchIn(demands) || IndicSignals.advanceFee(demands))) ||
                // Day 10 (B): credit together with offer wording ("approved credit amount") is lending context too.
                ((namesLoan || claimsRbi || loanContext) && AdvanceFee.demanded(demands)))) {
            findings.add(Finding("ADVANCE_FEE", 25, ADVANCE_FEE_TEXT))
        }

        // APK: a confirmed link is stronger than an instruction that names an APK file.
        val hasApkLink = findings.any { it.code == "APK_LINK" }
        val apkWords = apkMention.containsMatchIn(demands) || IndicSignals.apkInstruction(demands)
        if (!hasApkLink && apkWords) {
            findings.add(Finding("APK_FILE_MENTION", 25,
                "The message tells you to download or install an APK file. Genuine lenders use the Play Store or their official site, not APK files sent in messages."))
        }
        val money = findings.any { it.code == "ADVANCE_FEE" }
        val apk = findings.any { it.code == "APK_LINK" || it.code == "APK_FILE_MENTION" }
        if (money && apk) {
            findings.add(Finding("COMBO_FEE_APK", 15,
                "Asking for money AND pushing an APK install in the same message is a strong scam signature."))
        } else if (money && findings.any { it.code == "SHORT_LINK" || it.code == "IP_HOST" || it.code == "ODD_TLD" }) {
            findings.add(Finding("COMBO_FEE_LINK", 15,
                "Asking for money AND sending a link that hides where it goes is a strong scam signature."))
        }

        // Lender identity: separate "nothing named" from "named but not in the directory".
        val lenderNamed = lenderWord.containsMatchIn(input)
        val mentioned = directory?.findMentioned(input).orEmpty()
        val named = if (mentioned.isEmpty()) extractAppName(input) else null
        val branded = named?.let { directory?.findByBrand(it) }.orEmpty()
        val known = KnownLenders.find(nt)
        if (mentioned.isNotEmpty() || branded.isNotEmpty()) {
            val matches = mentioned + branded
            val name = matches.first().appName
            val same = matches.filter { it.appName.equals(name, ignoreCase = true) }
            val who = (if (severalLenders(same)) "lenders: " else "lender: ") + lenderList(same)
            findings.add(Finding("DIRECTORY_NAME_MATCH", 0,
                (if (severalLenders(same)) "Name matches several lenders: " else "Name matches: ") +
                    "\"$name\" appears in the bundled RBI directory ($who). A match does not mean it is safe. " +
                    "Fake apps copy real names, so only trust it if the link goes to that lender's official page or store listing.",
                listOf(name, if (severalLenders(same)) "SEVERAL" else "ONE", lenderList(same))))
        } else if (loanOffer) {
            if (known != null) {
                findings.add(Finding("KNOWN_LENDER_NAMED", 0,
                    "Names $known. LoanGuard cannot verify who actually sent this message. " +
                        "Contact the lender through its official app, website or branch.", listOf(known)))
            } else if (named != null) {
                if (directory != null) {
                    findings.add(Finding("NAMED_APP_NOT_IN_DIRECTORY", 15,
                        "The app \"$named\" is not in the bundled RBI directory snapshot. This is a signal, not proof.",
                        listOf(named)))
                }
            } else if (!lenderNamed) {
                findings.add(Finding("NO_LENDER_NAMED", 10,
                    "Offers a loan but names no bank, NBFC or app, so it cannot be checked against RBI's directory. A genuine offer names the regulated lender behind it."))
            } else if (directory != null) {
                findings.add(Finding("LENDER_UNVERIFIABLE", 0,
                    "Mentions a bank or lender but no specific app or lender name, so it cannot be checked against RBI's directory. Ask who exactly the lender is."))
            }
        }

        val nobodyNamed = known == null && mentioned.isEmpty() && branded.isEmpty() && named == null && !lenderNamed
        if (urls.isNotEmpty() && nobodyNamed) {
            if (approvalNews.containsMatchIn(demands)) {
                findings.add(Finding("APPROVAL_LINK_UNNAMED", 15,
                    "Says money is approved or credited and pushes a link, but names no lender."))
            }
            if (kycWord.containsMatchIn(demands)) {
                findings.add(Finding("KYC_LINK_UNNAMED", 15,
                    "Talks about KYC and pushes a link, but names no bank or lender. Do not enter details there."))
            }
        }

        val result = findings.distinctBy { it.code }
        // Day 10 (E): "Personal loans available..." is about loans even though the whole-word match wants "loan". The
        // plural counts only for this flag (the "not a loan offer" explanation), not for loanOffer, so it adds no
        // finding and changes no score.
        val loanPlural = loanInflections.any { TextNorm.containsPhrase(nt, it) }
        return RiskResult.from(result, loanRelated = loanOffer || loanPlural || result.isNotEmpty())
    }

    internal fun extractAppName(text: String): String? {
        val raw = namedAppRegex.find(text)?.groupValues?.get(1) ?: appSuffixName.find(text)?.groupValues?.get(1)
            ?: quotedName.find(text)?.groupValues?.get(1)
        if (raw == null) return null
        val words = raw.trim().split(Regex("\\s+")).takeWhile { it.lowercase() !in nameStop }
        return if (words.isEmpty()) null else words.joinToString(" ")
    }

    private fun analyzeUrl(url: String): List<Finding> {
        val out = ArrayList<Finding>()
        val parts0 = UrlParts.parse(url)
        val host = parts0.host
        if (url.lowercase().startsWith("http://"))
            out.add(Finding("PLAIN_HTTP", 10, "Link \"$host\" uses plain http, so the connection is not encrypted.", listOf(host)))
        if (isApk(url))
            out.add(Finding("APK_LINK", 40,
                "Link downloads an APK file directly. Apps installed this way skip Play Store checks, and many illegal loan apps spread like this."))
        if (host in shorteners)
            out.add(Finding("SHORT_LINK", 15, "Link uses a URL shortener ($host), which hides the real destination.", listOf(host)))
        if (ipv4.matches(host))
            out.add(Finding("IP_HOST", 25, "Link points to a raw IP address ($host) instead of a normal website name.", listOf(host)))
        val tld = host.substringAfterLast('.', "")
        if (tld in riskyTlds)
            out.add(Finding("ODD_TLD", 10, "Link ends in .$tld, an ending often used by throwaway scam sites.", listOf(tld)))
        if (host.split('.').any { it.startsWith("xn--") })
            out.add(Finding("PUNYCODE_HOST", 15,
                "Link name \"$host\" is written in a special encoding that can make a fake site look like a real one.", listOf(host)))
        if (parts0.userinfo != null)
            out.add(Finding("USERINFO_LINK", 15,
                "Link has an @ sign before the site name, a trick that makes it look like a different site. The real site is \"$host\".",
                listOf(host)))
        val parts = host.split('.', '-').dropLast(1).toSet()
        if (parts.any { it in brandParts } && parts.any { it in actionParts })
            out.add(Finding("LOOKALIKE_HOST", 20,
                "Link name \"$host\" mixes a bank, payment or government name with words like verify or KYC. Look-alike sites do this; official sites seldom do.",
                listOf(host)))
        return out
    }

    private fun isApk(url: String): Boolean = UrlParts.parse(url).path.lowercase().endsWith(".apk")
}

/**
 * Day 8: one structural parser for a link found in text. The authority ends at the first '/', '?' or '#'; userinfo is
 * only what comes before the last '@' INSIDE the authority; host and port come from what remains. Handles a missing
 * scheme, IPv6 literals in brackets, a port, a trailing dot, upper case and percent-encoding in the host. Never throws;
 * never opens, resolves or fetches anything.
 */
internal data class UrlParts(val userinfo: String?, val host: String, val port: String?, val path: String) {
    companion object {
        fun parse(url: String): UrlParts {
            val schemeEnd = url.indexOf("://")
            val rest = if (schemeEnd >= 0) url.substring(schemeEnd + 3) else url
            val authEnd = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }.let { if (it < 0) rest.length else it }
            val authority = rest.substring(0, authEnd)
            val afterAuth = rest.substring(authEnd)
            val path = if (afterAuth.startsWith("/")) afterAuth.substringBefore('?').substringBefore('#') else ""
            val at = authority.lastIndexOf('@')
            val userinfo = if (at >= 0) authority.substring(0, at) else null
            val hostPort = if (at >= 0) authority.substring(at + 1) else authority
            var host: String
            var port: String? = null
            if (hostPort.startsWith("[")) {
                val close = hostPort.indexOf(']')
                host = if (close > 0) hostPort.substring(0, close + 1) else hostPort
                if (close > 0 && close + 1 < hostPort.length && hostPort[close + 1] == ':') port = hostPort.substring(close + 2)
            } else {
                val colon = hostPort.indexOf(':')
                host = if (colon >= 0) hostPort.substring(0, colon) else hostPort
                if (colon >= 0) port = hostPort.substring(colon + 1)
            }
            host = decodeHost(host).lowercase().trimEnd('.')
            return UrlParts(userinfo, host, port, path)
        }

        /** Percent-decodes ASCII bytes only ("%41" -> "A"); anything else is left as written. */
        private fun decodeHost(h: String): String {
            if ('%' !in h) return h
            val sb = StringBuilder()
            var i = 0
            while (i < h.length) {
                val c = h[i]
                if (c == '%' && i + 2 < h.length) {
                    val v = h.substring(i + 1, i + 3).toIntOrNull(16)
                    if (v != null && v in 0x21..0x7e) { sb.append(v.toChar()); i += 3; continue }
                }
                sb.append(c); i++
            }
            return sb.toString()
        }
    }
}
