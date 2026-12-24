package app.wiis.emulator

private val SPACES = Regex("[\\s\\p{Z}\\u0085]+")

/** [text] with every run of white space (new lines, tabs, wide spaces too) as one plain space, and none at the ends. */
fun oneSpaced(text: String): String = text.split(SPACES).filter { it.isNotEmpty() }.joinToString(" ")
