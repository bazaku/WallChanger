package com.bazaku.wallchanger.wallpaper

import kotlin.random.Random

fun <T> pickWeighted(
    items: List<T>,
    random: Random = Random.Default,
    weightOf: (T) -> Int,
): T? {
    if (items.isEmpty()) return null
    val weights = items.map { weightOf(it).coerceAtLeast(1) }
    var ticket = random.nextInt(weights.sum())
    items.forEachIndexed { index, item ->
        ticket -= weights[index]
        if (ticket < 0) return item
    }
    return items.last()
}
