package com.slayereditor.app.ui.toolbar

/**
 * Which of [items] go to the overflow (⋮) menu when only [slots] fit on the bar:
 * the ones marked "collapse first" (in bar order), then the last remaining ones.
 */
internal fun <T> collapsedItems(items: List<T>, marked: Set<T>, slots: Int): Set<T> {
    val toCollapse = (items.size - slots).coerceAtLeast(0)
    val collapsed = LinkedHashSet<T>()
    items.filter { it in marked }.take(toCollapse).forEach { collapsed.add(it) }
    items.filter { it !in collapsed }.takeLast(toCollapse - collapsed.size).forEach { collapsed.add(it) }
    return collapsed
}
