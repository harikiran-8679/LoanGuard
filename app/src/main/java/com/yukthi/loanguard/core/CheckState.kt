package com.yukthi.loanguard.core

/** Whether the verdict on screen belongs to the text in the box. */
enum class CheckView { NOTHING, CURRENT, STALE }

fun checkView(text: String, checked: String?): CheckView = when (checked) {
    null -> CheckView.NOTHING
    text -> CheckView.CURRENT
    else -> CheckView.STALE
}
