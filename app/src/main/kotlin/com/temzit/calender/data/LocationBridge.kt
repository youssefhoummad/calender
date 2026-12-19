package com.temzit.calender.data

/**
 * Opening an address in whatever maps app the phone has.
 *
 * The address is a plain string on the event, and the app has no map of its own and no network
 * use. When no app can take the address, [open] returns false and the screen copies it and says
 * so, which is better than a tap that does nothing.
 */
object LocationBridge {
    var handler: ((String) -> Boolean)? = null

    fun open(address: String): Boolean {
        if (address.isBlank()) return false
        return handler?.invoke(address) ?: false
    }
}
