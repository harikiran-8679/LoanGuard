package com.yukthi.loanguard.core

import java.security.MessageDigest

/** Lets the app remember that it has seen a message without keeping the words. */
fun digest(vararg parts: String): String {
    val payload = parts.joinToString("") { "${it.length}:$it" }
    return MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}
