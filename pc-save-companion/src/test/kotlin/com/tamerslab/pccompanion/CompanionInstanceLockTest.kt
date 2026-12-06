package com.tamerslab.pccompanion

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CompanionInstanceLockTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun onlyOneCompanionMayOwnAStateFolder() {
        val directory = temporary.newFolder("state").toPath()
        val first = CompanionInstanceLock.acquire(directory)
        assertNotNull(first)
        try {
            assertNull(CompanionInstanceLock.acquire(directory))
        } finally {
            first!!.close()
        }
        val second = CompanionInstanceLock.acquire(directory)
        assertNotNull(second)
        second!!.close()
    }
}
