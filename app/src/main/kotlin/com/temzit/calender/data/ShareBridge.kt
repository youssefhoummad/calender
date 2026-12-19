package com.temzit.calender.data

/**
 * The platform's share sheet.
 *
 * Sharing an event is the one action that leaves the app, and the spec makes it a local function
 * through Android's own sheet: nothing is uploaded and the app holds no account. The desktop
 * harness has no sheet, so the text is shown on screen there instead.
 */
object ShareBridge {
    var handler: ((String) -> Unit)? = null

    fun share(text: String): Boolean {
        val target = handler ?: return false
        target(text)
        return true
    }
}
