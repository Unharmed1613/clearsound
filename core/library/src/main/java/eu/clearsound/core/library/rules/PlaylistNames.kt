package eu.clearsound.core.library.rules

/** [wanted] without surrounding spaces, or with " (2)", " (3)" … if [taken] has it already in any spelling. */
fun freeName(wanted: String, taken: Collection<String>): String {
    val name = wanted.trim()
    val keys = taken.mapTo(HashSet(), ::nameKey)
    return generateSequence(1) { it + 1 }.map { if (it == 1) name else "$name ($it)" }.first { nameKey(it) !in keys }
}
