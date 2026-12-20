package com.personal.alarm.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionComparatorTest {

    @Test
    fun `parses tags with and without v prefix`() {
        assertEquals(VersionComparator.SemVer(1, 2, 3), VersionComparator.parse("v1.2.3"))
        assertEquals(VersionComparator.SemVer(1, 2, 0), VersionComparator.parse("1.2"))
        assertEquals(VersionComparator.SemVer(2, 0, 0, isPreRelease = true), VersionComparator.parse("v2.0.0-beta.1"))
        assertNull(VersionComparator.parse("not-a-version"))
        assertNull(VersionComparator.parse(""))
    }

    @Test
    fun `detects newer versions across major minor patch and prerelease`() {
        assertTrue(VersionComparator.isNewerVersion("v1.0.1", "1.0.0"))
        assertTrue(VersionComparator.isNewerVersion("v1.1.0", "1.0.9"))
        assertTrue(VersionComparator.isNewerVersion("v2.0.0", "1.99.99"))
        assertTrue(VersionComparator.isNewerVersion("v1.0.0", "1.0.0-rc1"))

        assertFalse(VersionComparator.isNewerVersion("v1.0.0", "1.0.0"))
        assertFalse(VersionComparator.isNewerVersion("v0.9.9", "1.0.0"))
        assertFalse(VersionComparator.isNewerVersion("v1.0.0-beta", "1.0.0"))
        assertFalse(VersionComparator.isNewerVersion("invalid", "1.0.0"))
    }
}
