package com.temzit.calender.model

import java.time.LocalDate

/** Where the app is. One sealed type so the back handler can reason about every screen. */
sealed interface Route {
    data object Home : Route

    /**
     * The create/edit screen. The draft itself lives in [com.temzit.calender.state.TaqwimState] so that
     * leaving the screen by accident does not throw away what was typed.
     */
    data class Create(val editingId: String?) : Route

    data class Details(val eventId: String) : Route

    /** The calendars section, opened from settings. */
    data object Calendars : Route

    /** The Hijri settings: conversion method and the adjustment, with a live preview. */
    data object Hijri : Route
}
