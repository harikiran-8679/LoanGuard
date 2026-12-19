package com.yukthi.loanguard.core

data class InstalledApp(
    val packageName: String,
    val label: String,
    val installer: String?,
    val isSystem: Boolean,
    val requested: Set<String>,
    val granted: Set<String>,
    /** True when the app declares an accessibility service (it can read and act on the screen if switched on). */
    val accessibilityService: Boolean = false
)

/** Where the phone says an app came from. An identity signal, not proof of who made the app. */
enum class InstallSource { STORE, OTHER_INSTALLER, UNKNOWN, PREINSTALLED }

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
    /**
     * Store installers LoanGuard recognises. Only names found in documentation are listed (checked 19 Dec 2026):
     * - com.android.vending: Google Play Store (Android developer documentation on install sources and Play).
     * - com.sec.android.app.samsungapps: Samsung Galaxy Store (MDM vendor documentation: GoTo Resolve / LogMeIn
     *   "How to disable Galaxy Store app on Samsung devices").
     * - com.xiaomi.mipicks: Xiaomi GetApps (ManageEngine MDM documentation on blocking app installation).
     * Removed on Day 7 because no documentation confirmed them: com.vivo.appstore (the MDM documentation names
     * com.bbk.appstore for vivo instead, unconfirmed), com.heytap.market (sources disagree on the store name),
     * com.amazon.venezia and com.huawei.appmarket (only third-party or community sources found).
     * An app from another installer is "installed by another app", not proof of anything bad.
     * Day 8: nothing was added. A phone maker's own store lands in OTHER_INSTALLER until documentation names it.
     * No installer is named as a file manager, browser or package installer either, so the word "sideloaded" is not
     * used for any source: an unreported installer is only "the phone did not report where this app came from".
     */
    val trustedInstallers = setOf(
        "com.android.vending", "com.sec.android.app.samsungapps", "com.xiaomi.mipicks"
    )

    fun installSource(app: InstalledApp): InstallSource = when {
        app.isSystem -> InstallSource.PREINSTALLED
        app.installer == null -> InstallSource.UNKNOWN
        app.installer in trustedInstallers -> InstallSource.STORE
        else -> InstallSource.OTHER_INSTALLER
    }

    /** Shown as an access line (no points): an app that declares an accessibility service. */
    const val ACCESSIBILITY = "android.accessibilityservice.AccessibilityService"
    private val loanSubstrings = listOf("loan", "cash", "credit", "lend", "borrow", "rupee", "payday", "kredit")
    private val loanTokens = setOf("emi")
    private val notLending = Regex("calendar|blend|splend|slend")

    val indicatorCodes = setOf(
        "INSTALLER_UNKNOWN", "INSTALLER_OTHER", "LOAN_LIKE", "COMBO_PATTERN", "NOT_IN_DIRECTORY",
        "NAME_COPY_DIFFERENT_PACKAGE", "PERMISSION_COMBO"
    )

    /**
     * Day 8: the installer as information, 0 points on its own (installer information alone never makes an app look
     * dangerous). STORE and PREINSTALLED give no finding.
     */
    private fun installerFinding(app: InstalledApp): Finding? = when (installSource(app)) {
        InstallSource.UNKNOWN -> Finding("INSTALLER_UNKNOWN", 0, "The phone did not report where this app came from.")
        InstallSource.OTHER_INSTALLER -> Finding("INSTALLER_OTHER", 0,
            "Installed by another app or store LoanGuard does not recognise (${app.installer}).", listOfNotNull(app.installer))
        InstallSource.STORE, InstallSource.PREINSTALLED -> null
    }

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
        // Information only, never points: the phone does not say whether the service is switched on.
        val accessibility = if (app.accessibilityService) {
            listOf(Exposure(ACCESSIBILITY, "use an accessibility service", Access.SPECIAL, 0))
        } else emptyList()
        return runtime + special + accessibility
    }

    /**
     * A combination of access that can be misused by any app, loan or not: reading contacts or SMS together with
     * drawing over other apps, an accessibility service, or installing other apps. Describes permissions only.
     */
    fun riskyCombination(app: InstalledApp): Boolean {
        val people = (P + "READ_CONTACTS") in app.granted || (P + "READ_SMS") in app.granted
        val control = (P + "SYSTEM_ALERT_WINDOW") in app.requested || app.accessibilityService ||
            (P + "REQUEST_INSTALL_PACKAGES") in app.requested
        return people && control
    }

    private fun comboFinding() = Finding(
        "PERMISSION_COMBO", 0,
        "Can read contacts or SMS and can also draw over other apps, use an accessibility service or install apps. " +
            "This mix of access can be misused. Check that you need this app."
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
        // Preinstalled apps are not scored, but a lending one still shows its access and directory line.
        if (app.isSystem) {
            if (!loanLike) return AppReport(app, RiskResult.from(emptyList()), false)
            val who = identify(app, directory, outsideStore = false)
            return AppReport(
                app, RiskResult.from(emptyList()), true, exposure(app, scored = false), who.identity, who.note,
                who.noteCode, who.args
            )
        }

        val source = installSource(app)
        val outsideStore = source != InstallSource.STORE
        if (!loanLike) {
            // Not about loans, from any source: only a risky mix of access is reported, as "Review permissions".
            // Day 8: the installer alone never makes such an app look dangerous (it used to add 20 points).
            val findings = listOfNotNull(if (riskyCombination(app)) comboFinding() else null, installerFinding(app))
            return AppReport(app, RiskResult.from(findings), false, exposure(app, scored = false))
        }

        // Evidence the phone can check, not a list of brands: the exact package ID and a recognised store. Another
        // installer or an unreported one with a package match shows the match, but gets no discount.
        val verified = pkgMatch.isNotEmpty() && source == InstallSource.STORE
        // Access alone counts only against a lending app whose identity is not verified.
        val exposure = exposure(app, scored = !verified)
        val findings = ArrayList<Finding>()
        installerFinding(app)?.let { findings.add(it) }
        findings.add(Finding("LOAN_LIKE", 0, "The name suggests a lending or cash-advance app."))
        for (e in exposure.filter { it.points > 0 }) {
            val name = e.permission.substringAfterLast('.')
            findings.add(
                if (e.access == Access.SPECIAL) Finding("REQ_$name", e.points, "Asks for the ability to ${e.what}.")
                else Finding("PERM_$name", e.points, "Can ${e.what}.")
            )
        }
        val contactsOrSms = (P + "READ_CONTACTS") in app.granted || (P + "READ_SMS") in app.granted
        // The installer counts only here, together with loan-specific signs, and only as this modest amount.
        if (outsideStore && contactsOrSms) {
            findings.add(Finding("COMBO_PATTERN", 20,
                "A loan-type app not installed from a store LoanGuard recognises, that can read contacts or SMS, matches " +
                    "the pattern reported in loan-app harassment cases."))
        }
        val who = identify(app, directory, outsideStore)
        who.finding?.let { findings.add(it) }
        return AppReport(app, RiskResult.from(findings), true, exposure, who.identity, who.note, who.noteCode, who.args)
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
            .filter { it.result.score > 0 || it.loanLike || it.result.findings.any { f -> f.code == "PERMISSION_COMBO" } }
            .sortedByDescending { it.result.score }
}
