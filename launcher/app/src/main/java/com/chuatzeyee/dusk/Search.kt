package com.chuatzeyee.dusk

/** Lower is better; null is no match. Prefix, then word prefix, then substring, then letters in order. */
fun matchScore(query: String, name: String): Int? {
    val q = query.trim().lowercase()
    val n = name.lowercase()
    if (q.isEmpty()) return null
    if (n.startsWith(q)) return 0
    if (n.split(Regex("[^\\p{L}\\p{N}]+")).any { it.startsWith(q) }) return 1
    if (q in n) return 2
    var i = 0
    for (c in n) if (i < q.length && c == q[i]) i++
    return if (i == q.length) 3 else null
}

/** [names] is key to display name; returns matching keys, best first, ties by name. */
fun rank(query: String, names: List<Pair<String, String>>): List<String> =
    names.mapNotNull { (key, name) -> matchScore(query, name)?.let { Triple(it, name.lowercase(), key) } }
        .sortedWith(compareBy({ it.first }, { it.second }))
        .map { it.third }
