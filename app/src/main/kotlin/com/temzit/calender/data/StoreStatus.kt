package com.temzit.calender.data

import com.temzit.calender.strings.StrKeys
import com.temzit.calender.strings.str
/**
 * Why the grid is empty, when it is empty.
 *
 * "No events" and "no access" look identical on screen, and an app that shows the same blank grid
 * for both is the one that makes a working feature look dead. Every store reports which of these
 * it is, and the screens say it in words.
 */
sealed interface StoreStatus {

    /** What to tell her, or null when there is nothing to say. */
    val message: String?

    data object Ok : StoreStatus {
        override val message: String? = null
    }

    data object NoPermission : StoreStatus {
        override val message: String =
            str(StrKeys.status_04)
    }

    data object NoCalendars : StoreStatus {
        override val message: String =
            str(StrKeys.status_03)
    }

    data object NoEventsInWindow : StoreStatus {
        override val message: String =
            str(StrKeys.status_02)
    }

    data class Failed(val reason: String) : StoreStatus {
        override val message: String =
            str(StrKeys.status_01, reason)
    }
}
