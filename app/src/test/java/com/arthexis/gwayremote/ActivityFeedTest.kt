package com.arthexis.gwayremote

import com.arthexis.gwayremote.features.feed.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ActivityFeedTest {
    private fun item(seq: Long, category: String = "deployment") =
        FeedItem(seq, "Deploy $seq", "Complete", category, "success", "2026-11-24T10:00:00Z", "2026-11-24T10:00:00Z")

    @Test fun serverDeadlineSurvivesOfflineWithoutChangingLinksOrCursor() {
        val end = "2026-11-25T10:00:00Z"
        val now = java.time.Instant.parse(end).toEpochMilli()
        val state = FeedState(listOf(item(3).copy(visibleUntil = end), item(2)), next = 2, more = true)
        val restored = FeedState.fromJson(JSONObject(state.json().toString()))
        assertEquals(2, restored.visible(null, now - 1).size)
        assertEquals(listOf(item(2)), restored.visible(null, now))
        assertEquals(2L, restored.next)
        assertEquals(3L, restored.items.first().seq)
        assertEquals("Hace 1 d", item(2).ageLabel(now))
    }

    @Test fun paginationDedupReadAndCacheRoundTrip() {
        val initial = FeedState().merge(FeedPage(listOf(item(3), item(2)), 2, true), true, 100).mark(3)
        val merged = initial.merge(FeedPage(listOf(item(2), item(1, "fleet")), 1, false), false, 200)
        assertEquals(listOf(3L, 2L, 1L), merged.items.map { it.seq })
        assertEquals(setOf(3L), merged.read)
        assertEquals(listOf(1L), merged.visible("fleet", 300L).map { it.seq })
        val restored = FeedState.fromJson(JSONObject(merged.json().toString()))
        assertEquals(merged, restored)
        assertEquals(listOf(2L, 1L), restored.visible(null, 300L).map { it.seq })
        assertEquals(listOf(2L), restored.visible("deployment", 300L).map { it.seq })
        val refreshed = restored.merge(FeedPage(listOf(item(4), item(3), item(2)), 2, true), true, 300)
        assertEquals(listOf(4L, 2L), refreshed.visible(null, 300L).map { it.seq })
        assertEquals(setOf(3L), merged.merge(FeedPage(listOf(item(4)), 4, true), true, 300).read)
    }

    @Test fun receiptCapsAllCategoriesEvenWhenReplayedWithLaterEventOrDeadline() {
        val receipt = item(1).receipt
        val end = receipt + WEEK_MS
        val items = listOf("notification", "github", "system", "deployment", "unknown").mapIndexed { index, category ->
            item(10L - index, category).copy(severity = "critical",
                time = java.time.Instant.ofEpochMilli(end).toString(),
                visibleUntil = if (index == 0) null else java.time.Instant.ofEpochMilli(end + WEEK_MS).toString())
        }
        val page = FeedPage(items, 6, true)
        val cached = FeedState.fromJson(FeedState().merge(page, true, end - 1).json())
        assertEquals(items, cached.visible(null, end - 1))
        for (now in listOf(end, end + 1)) {
            assertTrue(cached.visible(null, now).isEmpty())
            for (fresh in listOf(true, false)) {
                val replay = cached.merge(page, fresh, now)
                assertTrue(replay.items.isEmpty())
                assertEquals(6L, replay.next)
                assertTrue(replay.more)
            }
        }
    }

    @Test fun expiredPagesStillStopAutoPagination() {
        val end = item(1).receipt + WEEK_MS
        var state = FeedState()
        repeat(CACHE_LIMIT / PAGE_SIZE) { page ->
            val rows = List(PAGE_SIZE) { item((CACHE_LIMIT - page * PAGE_SIZE - it).toLong()) }
            state = state.merge(FeedPage(rows, rows.last().seq, true), page == 0, end)
        }
        assertFalse(state.more)
        assertTrue(state.items.isEmpty())
    }

    @Test fun zoneChangesOnlyTheLocalPartOfReceiptTime() {
        val t = item(1).receipt
        assertEquals("2026-11-24 10:00 · Hace 2 min", receiptLabel(t, t + 120000, java.time.ZoneId.of("UTC")))
        assertEquals("2026-11-24 04:00 · Hace 2 min", receiptLabel(t, t + 120000, java.time.ZoneId.of("America/Costa_Rica")))
    }

    @Test fun linksAndModuleNavigationAreRestricted() {
        assertEquals("deployments", item(1).moduleId)
        assertNull(item(1, "unknown").moduleId)
        assertNotNull(safeFeedLink("https://github.com/arthexis/gway-remote/issues/705"))
        for (url in listOf("http://github.com/arthexis/a", "https://evil.test/x",
            "https://github.com/other/a", "https://github.com/arthexis/a?token=x",
            "https://user@github.com/arthexis/a")) assertNull(safeFeedLink(url))
    }

    @Test fun isolatedCanaryOriginNeverFallsBack() {
        assertEquals("https://remote.arthexis.com/api/v1/feed/events?limit=20", feedTarget(PRODUCTION_PACKAGE, null).toString())
        assertEquals("https://127.0.0.1:18443/api/feed/events?limit=20&before=7", feedTarget(CANARY_PACKAGE, 7).toString())
        assertTrue(runCatching { feedOrigin("com.other.app") }.isFailure)
        assertTrue(runCatching { feedTarget(CANARY_PACKAGE, 0) }.isFailure)
        assertTrue(runCatching { loadCanaryCertificate(java.io.File("/nonexistent/canary-cert.der")) }.isFailure)
    }

    @Test fun mobileKeyUsesConfiguredHttpsOriginWithoutCanaryFallback() {
        assertEquals("https://example.test:8443/api/v1/feed/events?limit=20&before=9",
            feedTarget(PRODUCTION_PACKAGE, 9, "https://example.test:8443/").toString())
        assertEquals("https://127.0.0.1:18443/api/feed/events?limit=20",
            feedTarget(CANARY_PACKAGE, null, "https://example.test").toString())
        for (bad in listOf("http://example.test", "https://user@example.test", "https://example.test/x",
            "https://example.test?q=1", "https://example.test/#fragment")) {
            assertTrue(runCatching { feedTarget(PRODUCTION_PACKAGE, null, bad) }.isFailure)
        }
        assertTrue(validMobileFeedKey("legacy-mobile-key"))
        assertTrue(validMobileFeedKey("gwymob1_" + "a".repeat(24) + "_" + "b".repeat(43)))
        assertFalse(validMobileFeedKey("bad\nheader"))
        assertFalse(validMobileFeedKey(" "))
        assertFalse(validMobileFeedKey("x".repeat(154)))
    }

    @Test fun malformedPageIsRejected() {
        assertTrue(runCatching { parseFeedPage(JSONObject("""{"items":[],"next_cursor":null,"has_more":true}""")) }.isFailure)
    }
}
