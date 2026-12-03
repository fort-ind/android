package com.fortind.zenith.ui.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PaneArrivalsTest {

    private val thread = AppRoute.Thread("a")
    private val person = AppRoute.Person("p")

    @Test
    fun theFirstStackAnimatesNothing() {
        val arrivals = PaneArrivals().onStack(listOf(AppRoute.Home, thread))

        assertNull(arrivals.claim(AppRoute.Home))
        assertNull(arrivals.claim(thread))
    }

    @Test
    fun aPushedPageArrivesForwardOnce() {
        val arrivals = PaneArrivals().onStack(listOf(AppRoute.Home)).onStack(listOf(AppRoute.Home, thread))

        assertEquals(true, arrivals.claim(thread))
        assertNull(arrivals.claim(thread))
        assertNull(arrivals.claim(AppRoute.Home))
    }

    @Test
    fun goingBackBringsThePreviousPageFromTheOtherSide() {
        val arrivals = PaneArrivals()
            .onStack(listOf(AppRoute.Home))
            .onStack(listOf(AppRoute.Home, person))
            .onStack(listOf(AppRoute.Home))

        assertEquals(false, arrivals.claim(AppRoute.Home))
    }

    @Test
    fun aPageThatStaysInItsPaneDoesNotAnimateAgain() {
        val arrivals = PaneArrivals()
            .onStack(listOf(AppRoute.Home, person))
            .onStack(listOf(AppRoute.Home, person, thread))

        assertNull(arrivals.claim(person))
        assertEquals(true, arrivals.claim(thread))
    }
}
