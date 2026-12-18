package com.yukthi.loanguard.core

/**
 * Reads everything at once, and one item at a time if that fails: a phone with many apps can be too much for one
 * system call. An item that cannot be read (for example, uninstalled meanwhile) is skipped.
 */
fun <T : Any> loadWithFallback(all: () -> List<T>, names: () -> List<String>, one: (String) -> T?): List<T> =
    try {
        all()
    } catch (e: Exception) {
        names().mapNotNull {
            try {
                one(it)
            } catch (e: Exception) {
                null
            }
        }
    }

/** Text from another app's share: the message itself, else the subject. Null when there is nothing to check. */
fun sharedMessage(text: CharSequence?, subject: CharSequence?): String? =
    listOf(text, subject).firstOrNull { !it.isNullOrBlank() }?.toString()
