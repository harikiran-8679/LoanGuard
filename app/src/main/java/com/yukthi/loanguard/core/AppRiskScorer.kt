package com.yukthi.loanguard.core

data class InstalledApp(
    val packageName: String,
    val label: String,
    val installer: String?,
    val isSystem: Boolean,
    val requested: Set<String>,
    val granted: Set<String>
)

data class AppReport(val app: InstalledApp, val result: RiskResult, val loanLike: Boolean)

/**
 * Device Scan scoring. Reads only metadata the OS exposes (install source, requested/granted permissions).
 * Never reads app contents. Regular store apps that are not loan-like are left alone to avoid false alarms.
 */
object AppRiskScorer {
    val trustedInstallers = setOf(
        "com.android.vending", "com.sec.android.app.samsungapps", "com.vivo.appstore",
        "com.xiaomi.mipicks", "com.heytap.market", "com.amazon.venezia", "com.huawei.appmarket"
    )
    private val loanSubstrings = listOf("loan", "cash", "credit", "lend", "borrow", "rupee", "payday", "kredit")
    private val loanTokens = setOf("emi")
    private val notLending = Regex("calendar|blend|splend|slend")

    private const val P = "android.permission."
    private val grantedPerms: Map<String, Pair<Int, String>> = mapOf(
        (P + "READ_CONTACTS") to Pair(20, "read your contacts"),
        (P + "READ_SMS") to Pair(20, "read your SMS"),
        (P + "RECEIVE_SMS") to Pair(10, "receive your SMS"),
        (P + "READ_CALL_LOG") to Pair(15, "read your call log"),
        (P + "READ_MEDIA_IMAGES") to Pair(10, "read your photos"),
        (P + "READ_EXTERNAL_STORAGE") to Pair(8, "read files and photos on the phone"),
        (P + "ACCESS_FINE_LOCATION") to Pair(5, "see your precise location"),
        (P + "RECORD_AUDIO") to Pair(5, "record audio")
    )
    private val requestedPerms: Map<String, Pair<Int, String>> = mapOf(
        (P + "SYSTEM_ALERT_WINDOW") to Pair(10, "draw over other apps"),
        (P + "REQUEST_INSTALL_PACKAGES") to Pair(10, "install other apps")
    )

    fun isLoanLike(label: String, packageName: String): Boolean {
        // "calendar", "blender" and "splendid" contain "lend" and have nothing to do with lending.
        val text = "$label $packageName".lowercase().replace(notLending, " ")
        return loanSubstrings.any { text.contains(it) } || TextNorm.tokens(text).any { it in loanTokens }
    }

    fun assess(app: InstalledApp, rbi: RbiDirectory?): AppReport {
        // A directory that did not load says nothing about any app.
        val directory = rbi?.takeIf { it.entries.isNotEmpty() }
        val pkgMatch = directory?.findByPackage(app.packageName).orEmpty()
        val loanLike = isLoanLike(app.label, app.packageName) || pkgMatch.isNotEmpty() ||
            (directory != null && directory.find(app.label).isNotEmpty())
        if (app.isSystem) return AppReport(app, RiskResult.from(emptyList()), loanLike)

        val outsideStore = app.installer == null || app.installer !in trustedInstallers
        val readsPeople = (P + "READ_CONTACTS") in app.granted || (P + "READ_SMS") in app.granted ||
            (P + "READ_CALL_LOG") in app.granted
        if (!loanLike && !(outsideStore && readsPeople)) {
            return AppReport(app, RiskResult.from(emptyList()), false)
        }

        val findings = ArrayList<Finding>()
        if (outsideStore) {
            val src = app.installer ?: "an unknown source"
            findings.add(Finding("OUTSIDE_STORE", 20,
                "Not installed from a trusted app store (installer: $src). Sideloaded apps skip store review."))
        }
        if (loanLike) findings.add(Finding("LOAN_LIKE", 0, "The name suggests a lending or cash-advance app."))
        for ((perm, info) in grantedPerms) {
            if (perm in app.granted) findings.add(Finding("PERM_" + perm.substringAfterLast('.'), info.first,
                "Can ${info.second}."))
        }
        for ((perm, info) in requestedPerms) {
            if (perm in app.requested) findings.add(Finding("REQ_" + perm.substringAfterLast('.'), info.first,
                "Asks for the ability to ${info.second}."))
        }
        val contactsOrSms = (P + "READ_CONTACTS") in app.granted || (P + "READ_SMS") in app.granted
        if (outsideStore && loanLike && contactsOrSms) {
            findings.add(Finding("COMBO_PATTERN", 20,
                "A sideloaded loan-type app that can read contacts or SMS matches the pattern reported in loan-app harassment cases."))
        }
        if (loanLike && directory != null) {
            val found = if (pkgMatch.isNotEmpty()) pkgMatch else directory.find(app.label)
            val withPkg = found.filter { it.packageName.isNotEmpty() }
            val who = (if (severalLenders(found)) "lenders: " else "lender: ") + lenderList(found)
            val unknown = if (found.any { it.packageName.isEmpty() }) " The directory lists no package ID here: package unknown." else ""
            if (pkgMatch.isNotEmpty()) {
                findings.add(Finding("IN_DIRECTORY", 0,
                    "Package ID matches an app in the RBI directory snapshot ($who). A match does not mean the app is safe."))
            } else if (found.isNotEmpty() && withPkg.size == found.size) {
                findings.add(Finding("NAME_COPY_DIFFERENT_PACKAGE", if (outsideStore) 35 else 15,
                    "Name matches ${found.first().appName} in the RBI directory, but the package ID differs ($who). " +
                        "It may be an imitation."))
            } else if (found.isEmpty()) {
                findings.add(Finding("NOT_IN_DIRECTORY", 25,
                    "Not found in the bundled RBI directory snapshot. This is a signal, not proof."))
            } else if (severalLenders(found)) {
                findings.add(Finding("NAME_MATCH_SEVERAL_LENDERS", 0,
                    "Name matches several lenders in the RBI directory snapshot ($who).$unknown " +
                        "A match does not mean the app is safe."))
            } else {
                findings.add(Finding("IN_DIRECTORY", 0,
                    "Name matches the RBI directory snapshot, package differs or unknown ($who).$unknown " +
                        "A match does not mean the app is safe."))
            }
        }
        return AppReport(app, RiskResult.from(findings), loanLike)
    }

    fun scan(apps: List<InstalledApp>, directory: RbiDirectory?): List<AppReport> =
        apps.map { assess(it, directory) }
            .filter { it.result.score > 0 || it.loanLike }
            .sortedByDescending { it.result.score }
}
