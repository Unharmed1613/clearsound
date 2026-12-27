package eu.clearsound.core.library.rules

/** Each once, in order. Split at ";" only: "Hip-Hop/Rap" is one genre. */
fun splitGenres(values: List<String>): List<String> =
    values.flatMap { it.split(';') }.map(String::trim).filter(String::isNotEmpty).distinctBy(::nameKey)
