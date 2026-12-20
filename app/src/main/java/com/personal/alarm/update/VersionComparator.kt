package com.personal.alarm.update

object VersionComparator {

    data class SemVer(
        val major: Int,
        val minor: Int,
        val patch: Int,
        val isPreRelease: Boolean = false,
    ) : Comparable<SemVer> {
        override fun compareTo(other: SemVer): Int {
            if (major != other.major) return major.compareTo(other.major)
            if (minor != other.minor) return minor.compareTo(other.minor)
            if (patch != other.patch) return patch.compareTo(other.patch)
            // Stable release (isPreRelease = false) is newer than pre-release of the same version
            return when {
                isPreRelease == other.isPreRelease -> 0
                isPreRelease -> -1
                else -> 1
            }
        }
    }

    fun parse(raw: String): SemVer? {
        val trimmed = raw.trim().removePrefix("v").removePrefix("V")
        if (trimmed.isEmpty()) return null
        val core = trimmed.substringBefore("-")
        val isPreRelease = trimmed.contains("-")
        val parts = core.split(".")
        if (parts.isEmpty() || parts.size > 3) return null
        val nums = parts.map { it.toIntOrNull() ?: return null }
        if (nums.any { it < 0 }) return null
        return SemVer(
            major = nums[0],
            minor = nums.getOrElse(1) { 0 },
            patch = nums.getOrElse(2) { 0 },
            isPreRelease = isPreRelease,
        )
    }

    fun isNewerVersion(remoteRaw: String, currentRaw: String): Boolean {
        val remote = parse(remoteRaw) ?: return false
        val current = parse(currentRaw) ?: return false
        return remote > current
    }
}
