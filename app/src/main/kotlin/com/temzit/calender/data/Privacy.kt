package com.temzit.calender.data

/**
 * What the app does with her data, in her words, and the one destructive action that follows.
 *
 * The document's settings table (§3.9) asks for «الخصوصية: إدارة البيانات المحلية». The statement
 * has to be true of the code, so it is written here once and the card reads it: everything lives
 * in the app's own database on the phone, there is no account and no server, the Android calendars
 * are read and written through the system and stay the system's, and the backup is a file she
 * exports herself.
 *
 * The deletion deletes this app's data and nothing else. It never calls the calendar provider, so
 * her Google calendars cannot be touched by it — the confirmation says that plainly, because a
 * destructive button that over-delivers is worse than one that does not exist.
 */
object Privacy {

    /** The statement lines, in order, as the card shows them. */
    val statements: List<String> = listOf(
        "كل شيء يبقى على هذا الهاتف: الأحداث والتقاويم والإعدادات في قاعدة بيانات التطبيق، ولا يُرسل شيء إلى أي خادم.",
        "لا حساب ولا تسجيل دخول، ولا تحليلات ولا إعلانات.",
        "إذا اخترت تقويم أندرويد، يقرأ التطبيق أحداثه ويكتب فيها عبر النظام، وتبقى ملكيتها للنظام.",
        "النسخة الاحتياطية ملف تُصدّره أنت، ويذهب إلى المكان الذي تختاره.",
    )

    const val DELETE_ACTION = "حذف كل البيانات المحلية"

    const val CONFIRM_TITLE = "حذف كل البيانات المحلية؟"

    const val CONFIRM_BODY =
        "سيُحذف كل ما يحفظه هذا التطبيق: الأحداث والتقاويم والإعدادات. " +
            "تقاويم أندرويد ليست جزءاً من هذا الحذف ولا تُمس: تبقى كما هي في النظام وفي التطبيقات الأخرى."

    /** The settings keys the app writes. Cleared on deletion so the app starts from its defaults. */
    val settingKeys: List<String> = listOf(
        "showHijri",
        "darkTheme",
        "themeMode",
        "accentColor",
        "alertSound",
        "alertRepeat",
        "hijriOffset",
        "hijriMethod",
        "weekNumbers",
        "clock24",
        "defaultDuration",
        "defaultReminder",
        "defaultCalendar",
        "storeKind",
        "copiedMarkers",
        // The three the state writes but the list used to leave behind: a wipe that kept the
        // first day of the week, the view mode and the hidden calendars was not the wipe the
        // confirmation describes.
        "weekStart",
        "viewMode",
        "hiddenCalendars",
    )
}
