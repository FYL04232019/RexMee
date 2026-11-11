package com.rexmee.app.core

import org.junit.Assert.*
import org.junit.Test

class MetadataCapabilityHostTest {
    @Test fun builtInProviderPublishesAllSixVersionedCapabilities() {
        assertEquals(6, MetadataCapabilityIds.ALL.size)
        assertTrue(MetadataCapabilityIds.ALL.all {
            it.version == 1 && it.id.matches(Regex("metadata\\.[a-z]+\\.[a-z]+"))
        })
        MetadataCapabilityIds.ALL.forEach { capability ->
            val found = MetadataCapabilityHost.providersFor(capability)
            assertEquals(1, found.size)
            assertEquals("builtin.tmdb", found.single().id)
            assertTrue(capability in found.single().capabilities)
        }
    }

    @Test fun unknownOrFutureCapabilityCannotResolveSilently() {
        try {
            MetadataCapabilityHost.providersFor(MetadataCapability("metadata.movie.search", 2))
            fail("Unsupported capability version should be rejected")
        } catch (_: IllegalArgumentException) {}
        try {
            MetadataCapabilityHost.providersFor(MetadataCapability("metadata.movie.unknown"))
            fail("Unknown capability must be rejected")
        } catch (_: IllegalArgumentException) {}
    }
}
