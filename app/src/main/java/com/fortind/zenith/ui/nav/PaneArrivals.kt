package com.fortind.zenith.ui.nav

class PaneArrivals {
    private var seen: List<AppRoute> = emptyList()
    private val arriving = mutableMapOf<AppRoute, Boolean>()

    fun onStack(stack: List<AppRoute>): PaneArrivals {
        val before = seen
        if (before == stack) return this
        seen = stack.toList()
        arriving.clear()
        if (before.isEmpty()) return this
        val forward = stack.size >= before.size
        (panes(stack) - panes(before)).forEach { arriving[it] = forward }
        return this
    }

    fun claim(route: AppRoute): Boolean? = arriving.remove(route)

    private fun panes(stack: List<AppRoute>): Set<AppRoute> =
        setOfNotNull(stack.lastOrNull { it.isListPane }, stack.lastOrNull { it is AppRoute.Thread || it is AppRoute.Conversation })
}
