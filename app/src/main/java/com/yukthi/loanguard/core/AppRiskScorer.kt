package com.yukthi.loanguard.core

data class InstalledApp(
    val packageName: String,
    val label: String,
    val installer: String?,
    val isSystem: Boolean,
    val requested: Set<String>,
    val granted: Set<String>
)

/** Whether the phone says a permission is allowed. SPECIAL access is a Settings switch that is not checked here. */
enum class Access { ALLOWED, ASKED_ONLY, SPECIAL }

/** One thing an app can reach, or asks to reach. points is 0 when it is shown for information only. */
data class Exposure(val permission: String, val what: String, val access: Access, val points: Int)

/** What the directory snapshot says about who an app is. A match is identity information only. */
enum class Identity { PACKAGE_MATCH, NAME_MATCH, SEVERAL_LENDERS, PACKAGE_UNKNOWN, NOT_FOUND, UNAVAILABLE }

/** The word shown for an app. */
enum class AppVerdict { HIGH, CAREFUL, REVIEW_PERMISSIONS, LOW }

/**
 * Three separate things about one app: what it can access ([exposure]), the warning signs ([indicators]) and
 * who the directory says it is ([identity]). [result] adds up the points of all of them.
 * [identity] is null for apps that have nothing to do with lending.
 */
data class AppReport(
    val app: InstalledApp,
    val result: RiskResult,
    val loanLike: Boolean,
    val exposure: List<Exposure> = emptyList(),
    val identity: Identity? = null,
    val identityNote: String? = null,
    /** Which wording [identityNote] uses, and its values ([who], [several], [unknown]), for translation. */
    val identityNoteCode: String? = null,
    val identityArgs: List<String> = emptyList()
) {
    val indicators: List<Finding> get() = result.findings.filter { it.code in AppRiskScorer.indicatorCodes }

    val verdict: AppVerdict
        get() = when {
            result.level == RiskLevel.HIGH -> AppVerdict.HIGH
            result.level == RiskLevel.MEDIUM -> AppVerdict.CAREFUL
            exposure.isNotEmpty() -> AppVerdict.REVIEW_PERMISSIONS
            else -> AppVerdict.LOW
        }
}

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

    val indicatorCodes =
        setOf("OUTSIDE_STORE", "LOAN_LIKE", "COMBO_PATTERN", "NOT_IN_DIRECTORY", "NAME_COPY_DIFFERENT_PACKAGE")

    private const val P = "android.permission."
    private val runtimePerms: Map<String, Pair<Int, String>> = mapOf(
        (P + "READ_CONTACTS") to Pair(20, "read your contacts"),
        (P + "READ_SMS") to Pair(20, "read your SMS"),
        (P + "RECEIVE_SMS") to Pair(10, "receive your SMS"),
        (P + "READ_CALL_LOG") to Pair(15, "read your call log"),
        (P + "READ_MEDIA_IMAGES") to Pair(10, "read your photos"),
        (P + "READ_EXTERNAL_STORAGE") to Pair(8, "read files and photos on the phone"),
        (P + "ACCESS_FINE_LOCATION") to Pair(5, "see your precise location"),
        (P + "RECORD_AUDIO") to Pair(5, "record audio")
    )
    private val specialPerms: Map<String, Pair<Int, String>> = mapOf(
        (P + "SYSTEM_ALERT_WINDOW") to Pair(10, "draw over other apps"),
        (P + "REQUEST_INSTALL_PACKAGES") to Pair(10, "install other apps")
    )

    /** What [app] can access or asks for. [scored] decides whether it also adds points. */
    private fun exposure(app: InstalledApp, scored: Boolean): List<Exposure> {
        val runtime = runtimePerms.mapNotNull { (perm, info) ->
            when {
                perm in app.granted -> Exposure(perm, info.second, Access.ALLOWED, if (scored) info.first else 0)
                perm in app.requested -> Exposure(perm, info.second, Access.ASKED_ONLY, 0)
                else -> null
            }
        }
        val special = specialPerms.mapNotNull { (perm, info) ->
            if (perm in app.requested || perm in app.granted) {
                Exposure(perm, info.second, Access.SPECIAL, if (scored) info.first else 0)
            } else null
        }
        return runtime + special
    }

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
        // Preinstalled apps are not scored, but a lending one still shows its access and directory line.
        if (app.isSystem) {
            if (!loanLike) return AppReport(app, RiskResult.from(emptyList()), false)
            val who = identify(app, directory, outsideStore = false)
            return AppReport(
                app, RiskResult.from(emptyList()), true, exposure(app, scored = false), who.identity, who.note,
                who.noteCode, who.args
            )
        }

        val outsideStore = app.installer == null || app.installer !in trustedInstallers
        val readsPeople = (P + "READ_CONTACTS") in app.granted || (P + "READ_SMS") in app.granted ||
            (P + "READ_CALL_LOG") in app.granted
        if (!loanLike && !(outsideStore && readsPeople)) {
            return AppReport(app, RiskResult.from(emptyList()), false, exposure(app, scored = false))
        }

        // Evidence the phone can check, not a list of brands: the exact package ID and where it was installed from.
        val verified = pkgMatch.isNotEmpty() && !outsideStore
        // Access alone counts only against a lending app whose identity is not verified.
        val exposure = exposure(app, scored = loanLike && !verified)
        val findings = ArrayList<Finding>()
        if (outsideStore) {
            val src = app.installer ?: "an unknown source"
            findings.add(Finding("OUTSIDE_STORE", 20,
                "Not installed from a trusted app store (installer: $src). Sideloaded apps skip store review.",
                listOfNotNull(app.installer)))
        }
        if (loanLike) findings.add(Finding("LOAN_LIKE", 0, "The name suggests a lending or cash-advance app."))
        for (e in exposure.filter { it.points > 0 }) {
            val name = e.permission.substringAfterLast('.')
            findings.add(
                if (e.access == Access.SPECIAL) Finding("REQ_$name", e.points, "Asks for the ability to ${e.what}.")
                else Finding("PERM_$name", e.points, "Can ${e.what}.")
            )
        }
        val contactsOrSms = (P + "READ_CONTACTS") in app.granted || (P + "READ_SMS") in app.granted
        if (outsideStore && loanLike && contactsOrSms) {
            findings.add(Finding("COMBO_PATTERN", 20,
                "A sideloaded loan-type app that can read contacts or SMS matches the pattern reported in loan-app harassment cases."))
        }
        val who = if (loanLike) identify(app, directory, outsideStore) else null
        who?.finding?.let { findings.add(it) }
        return AppReport(
            app, RiskResult.from(findings), loanLike, exposure, who?.identity, who?.note, who?.noteCode, who?.args.orEmpty()
        )
    }

    /** What the directory says about a lending app: a line to show, and a finding when there is one to report. */
    private class Lookup(
        val identity: Identity, val note: String, val finding: Finding?, val noteCode: String,
        val args: List<String> = emptyList()
    )

    private fun identify(app: InstalledApp, directory: RbiDirectory?, outsideStore: Boolean): Lookup {
        if (directory == null) {
            return Lookup(
                Identity.UNAVAILABLE, "The RBI directory could not be loaded, so this app was not looked up.", null,
                "UNAVAILABLE"
            )
        }
        val pkgMatch = directory.findByPackage(app.packageName)
        val found = if (pkgMatch.isNotEmpty()) pkgMatch else directory.find(app.label)
        val withPkg = found.filter { it.packageName.isNotEmpty() }
        val who = (if (severalLenders(found)) "lenders: " else "lender: ") + lenderList(found)
        val unknown = if (found.any { it.packageName.isEmpty() }) " The directory lists no package ID here: package unknown." else ""
        // Values for translation: "SEVERAL"/"ONE", the lender list, and "UNKNOWN" when a package ID is missing.
        val args = listOf(
            if (severalLenders(found)) "SEVERAL" else "ONE", lenderList(found), if (unknown.isEmpty()) "" else "UNKNOWN"
        )
        fun match(kind: Identity, code: String, noteCode: String, text: String) =
            Lookup(kind, text, Finding(code, 0, text, listOf(noteCode) + args), noteCode, args)
        return when {
            pkgMatch.isNotEmpty() -> match(Identity.PACKAGE_MATCH, "IN_DIRECTORY", "PACKAGE_MATCH",
                "Package ID matches an app in the RBI directory snapshot ($who). A match does not mean the app is safe.")
            found.isNotEmpty() && withPkg.size == found.size -> Lookup(
                Identity.NAME_MATCH, "Name matches an entry ($who). The package ID does not match.",
                Finding("NAME_COPY_DIFFERENT_PACKAGE", if (outsideStore) 35 else 15,
                    "Name matches ${found.first().appName} in the RBI directory, but the package ID differs ($who). " +
                        "It may be an imitation.", listOf(found.first().appName) + args),
                "NAME_DIFFERENT_PACKAGE", args)
            found.isEmpty() -> Lookup(
                Identity.NOT_FOUND, "No entry with this package ID or name in the bundled RBI directory snapshot.",
                Finding("NOT_IN_DIRECTORY", 25,
                    "Not found in the bundled RBI directory snapshot. This is a signal, not proof."),
                "NOT_FOUND")
            severalLenders(found) -> match(Identity.SEVERAL_LENDERS, "NAME_MATCH_SEVERAL_LENDERS", "SEVERAL_LENDERS",
                "Name matches several lenders in the RBI directory snapshot ($who).$unknown " +
                    "A match does not mean the app is safe.")
            else -> match(if (withPkg.isEmpty()) Identity.PACKAGE_UNKNOWN else Identity.NAME_MATCH, "IN_DIRECTORY",
                "NAME_DIFFERS_OR_UNKNOWN",
                "Name matches the RBI directory snapshot, package differs or unknown ($who).$unknown " +
                    "A match does not mean the app is safe.")
        }
    }

    fun scan(apps: List<InstalledApp>, directory: RbiDirectory?): List<AppReport> =
        apps.map { assess(it, directory) }
            .filter { it.result.score > 0 || it.loanLike }
            .sortedByDescending { it.result.score }
}
