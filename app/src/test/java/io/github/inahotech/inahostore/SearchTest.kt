package io.github.inahotech.inahostore

import org.junit.Assert.*
import org.junit.Test

class SearchTest {
    private val entry = Entry("jp.test.viewer","Sample App","inaho-tech/example","動画を視聴",
        null,emptyList(),false,null,null,emptyList())

    @Test fun searchAcrossFields() {
        assertTrue(entry.matchesSearch(" ＳＡＭＰＬＥ　動画 "))
        assertTrue(entry.matchesSearch("example viewer"))
        assertTrue(entry.matchesSearch("  "))
        assertFalse(entry.matchesSearch("sample 音楽"))
    }

    @Test fun arrowTracksOrder() {
        assertFalse(AppOrder.NEWEST.ascending)
        assertTrue(AppOrder.OLDEST.ascending)
        assertTrue(AppOrder.NAME_ASC.ascending)
        assertFalse(AppOrder.NAME_DESC.ascending)
    }
}
