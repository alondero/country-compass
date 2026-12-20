package com.countrycompass.app.update

/** A release version of the form major.minor.patch. */
data class AppVersion(val major: Int, val minor: Int, val patch: Int) : Comparable<AppVersion> {
    override fun compareTo(other: AppVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        return patch.compareTo(other.patch)
    }

    override fun toString(): String = "$major.$minor.$patch"

    companion object {
        /** Reads "1.2.3" or "v1.2.3"; returns null for pre-release tags or anything else. */
        fun parse(text: String): AppVersion? {
            val trimmed = text.trim()
            val cleaned = when {
                trimmed.startsWith("v") || trimmed.startsWith("V") -> trimmed.substring(1)
                else -> trimmed
            }
            val parts = cleaned.split('.')
            if (parts.size != 3) return null
            val numbers = parts.map { part ->
                if (part.isEmpty() || part.any { it !in '0'..'9' }) return null
                part.toIntOrNull()?.takeIf { it >= 0 } ?: return null
            }
            return AppVersion(numbers[0], numbers[1], numbers[2])
        }
    }
}
