package dev.aura.music.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.setValue

internal data class TabPage(val tab: String, val route: String?, val generation: Int, val depth: Int = 0) {
    val stateKey: String get() = "$tab/$generation/$depth/${route.orEmpty()}"
}

@Stable
internal class TabHistory {
    var selected by mutableStateOf("Home")
        private set
    private val stacks = mutableStateMapOf<String, List<String>>()
    private val generations = mutableStateMapOf<String, Int>()

    val page: TabPage get() = page(selected, stacks[selected]?.lastOrNull())

    val previousPage: TabPage? get() {
        val stack = stacks[selected].orEmpty()
        return if (stack.isEmpty()) null else page(selected, stack.getOrNull(stack.size - 2), stack.size - 1)
    }

    fun select(tab: String) {
        require(tab in tabs)
        selected = tab
    }

    fun open(tab: String, route: String) {
        val stack = stacks[tab].orEmpty()
        if (stack.lastOrNull() != route) stacks[tab] = stack + route
    }

    fun back(tab: String): TabPage? {
        val stack = stacks[tab].orEmpty()
        val route = stack.lastOrNull() ?: return null
        stacks[tab] = stack.dropLast(1)
        return page(tab, route, stack.size)
    }

    fun reset(tab: String): List<TabPage> {
        val removed = listOf(page(tab, null)) + stacks[tab].orEmpty().mapIndexed { index, route -> page(tab, route, index + 1) }
        stacks.remove(tab)
        generations[tab] = (generations[tab] ?: 0) + 1
        return removed
    }

    private fun page(tab: String, route: String?, depth: Int = if (route == null) 0 else stacks[tab].orEmpty().size) =
        TabPage(tab, route, generations[tab] ?: 0, depth)

    companion object {
        private val tabs = listOf("Home", "Search", "Library")
        val Saver = mapSaver(
            save = {
                buildMap {
                    put("tab", it.selected)
                    for (tab in tabs) {
                        put(tab, ArrayList(it.stacks[tab].orEmpty()))
                        put("$tab-generation", it.generations[tab] ?: 0)
                    }
                }
            },
            restore = { data ->
                TabHistory().apply {
                    selected = (data["tab"] as? String)?.takeIf { it in tabs } ?: "Home"
                    for (tab in tabs) {
                        stacks[tab] = (data[tab] as? List<*>)?.filterIsInstance<String>().orEmpty()
                        generations[tab] = data["$tab-generation"] as? Int ?: 0
                    }
                }
            },
        )
    }
}


private val tabMotionOrder = listOf("Library", "Search", "Home")

internal fun browsingPageDirection(from: TabPage, to: TabPage): Int =
    if (from.tab != to.tab) {
        if (tabMotionOrder.indexOf(to.tab) < tabMotionOrder.indexOf(from.tab)) -1 else 1
    } else if (to.depth <= from.depth) -1 else 1
