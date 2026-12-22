package eu.clearsound.core.library.tags

private val leadingDigits = Regex("""^\s*(\d+)""")
private val leadingYear = Regex("""^\s*(\d{4})(?!\d)""")

/** "3/12" → 3. Zero counts as missing. */
fun parseLeadingInt(value: String?): Int? =
    value?.let(leadingDigits::find)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }

/** "2019-05-03" → 2019. */
fun parseYear(value: String?): Int? =
    value?.let(leadingYear::find)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
