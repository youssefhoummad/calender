package com.temzit.calender.data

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
            "لم يُمنح التطبيق إذن التقويم، فلا يستطيع قراءة أحداث أندرويد. امنحه الإذن من إعدادات التطبيق."
    }

    data object NoCalendars : StoreStatus {
        override val message: String =
            "لا يوجد تقويم على هذا الهاتف يمكن قراءته. أضف حساباً في تطبيق التقويم ثم عُد."
    }

    data object NoEventsInWindow : StoreStatus {
        override val message: String =
            "إذن التقويم ممنوح، لكن لا توجد أحداث في النطاق الذي يقرأه التطبيق: من سنة ماضية إلى سنتين قادمتين."
    }

    data class Failed(val reason: String) : StoreStatus {
        override val message: String =
            "تعذّرت قراءة تقويم أندرويد. هذا ما ردّه النظام: $reason"
    }
}
