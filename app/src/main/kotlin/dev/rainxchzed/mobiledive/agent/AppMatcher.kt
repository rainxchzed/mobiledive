package dev.rainxchzed.mobiledive.agent

import dev.rainxchzed.mobiledive.data.InstalledApp

object AppMatcher {
    private const val THRESHOLD = 50
    private const val SUGGESTIONS = 5
    private val separators = Regex("[^\\p{L}\\p{N}]+")

    fun find(query: String, apps: List<InstalledApp>): InstalledApp? =
        ranked(query, apps).firstOrNull { it.second >= THRESHOLD }?.first

    fun suggestions(query: String, apps: List<InstalledApp>): List<String> =
        ranked(query, apps).take(SUGGESTIONS).map { it.first.label }

    private fun ranked(query: String, apps: List<InstalledApp>): List<Pair<InstalledApp, Int>> {
        val wanted = words(query)
        return apps.map { it to score(wanted, words(it.label), it.packageName) }
            .sortedWith(compareByDescending<Pair<InstalledApp, Int>> { it.second }.thenBy { it.first.label.length })
    }

    private fun score(query: List<String>, label: List<String>, packageName: String): Int {
        val wanted = query.joinToString("")
        val name = label.joinToString("")
        if (wanted.isEmpty() || name.isEmpty()) return 0
        return when {
            packageName.equals(query.joinToString("."), ignoreCase = true) -> 100
            wanted == name -> 100
            name.startsWith(wanted) -> 90
            query.containsAll(label) -> 85
            label.containsAll(query) -> 80
            wanted.length > 2 && name.contains(wanted) -> 70
            else -> (similarity(wanted, name) * 65).toInt()
        }
    }

    private fun words(raw: String): List<String> = raw.lowercase().split(separators).filter { it.isNotEmpty() }

    private fun similarity(a: String, b: String): Double = 1.0 - distance(a, b).toDouble() / maxOf(a.length, b.length)

    private fun distance(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1)
            current[0] = i
            for (j in 1..b.length) {
                val swap = previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(swap, previous[j] + 1, current[j - 1] + 1)
            }
            previous = current
        }
        return previous[b.length]
    }
}
