package app.shikora.memory

/** A request that the memory refuses. The message is written for the voice model to act on. */
class MemoryException(message: String) : Exception(message)

/** Where a memory file lives, such as `people/neighbor.md`. Can only hold an allowed place. */
@JvmInline
value class MemoryPath private constructor(val value: String) {
    override fun toString() = value

    /** The file name without its folder and extension. */
    val slug: String get() = value.substringAfterLast('/').removeSuffix(".md")

    companion object {
        val PROFILE = MemoryPath("profile.md")
        val PREFERENCES = MemoryPath("preferences.md")
        val FOLDERS = listOf("people", "areas", "topics")

        private const val MAX_SLUG = 60
        private val SLUG = Regex("[a-z0-9]+(-[a-z0-9]+)*")

        /** Accepts a leading slash, as shown in the index. */
        fun parse(text: String): MemoryPath {
            val value = text.trim().removePrefix("/")
            if (value == PROFILE.value) return PROFILE
            if (value == PREFERENCES.value) return PREFERENCES
            val parts = value.split('/')
            val slug = parts.last().removeSuffix(".md")
            val allowed = parts.size == 2 && parts[0] in FOLDERS && parts[1].endsWith(".md") &&
                slug.length <= MAX_SLUG && SLUG.matches(slug)
            if (!allowed) {
                throw MemoryException(
                    "Invalid path. Use profile.md, preferences.md, people/<name>.md, " +
                        "areas/<name>.md or topics/<name>.md, where <name> has only lowercase " +
                        "English letters, digits and single hyphens.",
                )
            }
            return MemoryPath(value)
        }
    }
}
