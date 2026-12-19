package com.yukthi.loanguard.core

/**
 * The apps whose notifications LoanGuard may read. It starts empty, and only the user adds to it.
 * Also remembers which apps have posted a notification (package names only), so they can be offered.
 */
class WatchList(
    private val read: (String) -> Set<String>,
    private val write: (String, Set<String>) -> Unit
) {
    val watched: Set<String> get() = read(WATCHED)
    val seen: Set<String> get() = read(SEEN)

    fun isWatched(packageName: String): Boolean = packageName in watched

    @Synchronized
    fun set(packageName: String, on: Boolean) {
        write(WATCHED, if (on) watched + packageName else watched - packageName)
    }

    @Synchronized
    fun noteSeen(packageName: String) {
        if (packageName !in seen) write(SEEN, seen + packageName)
    }

    /**
     * What to offer: suggestions, apps that have posted a notification, and apps already chosen. Uninstalled
     * apps are left out. A missing suggestion (no default SMS app found) is not guessed.
     */
    fun choices(suggested: List<String?>, installed: (String) -> Boolean): List<String> =
        (watched + suggested.filterNotNull() + seen).distinct().filter(installed)

    companion object {
        const val WATCHED = "watched"
        const val SEEN = "seen"
    }
}
