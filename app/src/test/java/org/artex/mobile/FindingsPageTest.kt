package org.artex.mobile

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class FindingsPageTest {
    @Test fun navigatesPastTheUnpaginatedLimit() {
        val first = FindingsPage.parse(response(1, 521, 20), 1)
        assertNull(first.previous)
        assertEquals(2, first.next)

        val penultimate = FindingsPage.parse(response(26, 521, 20), 26)
        assertEquals(27, penultimate.next)

        val last = FindingsPage.parse(response(27, 521, 1), 27)
        assertEquals(26, last.previous)
        assertNull(last.next)
        assertEquals(1, last.items.size)
    }

    @Test fun canNavigateBackAfterFindingsAreRemoved() {
        val page = FindingsPage.parse(response(3, 21, 0), 3)
        assertEquals(2, page.previous)
        assertNull(page.next)
        assertEquals(0, page.items.size)
    }

    @Test fun rejectsMismatchedPageAndMalformedRows() {
        assertThrows(IllegalArgumentException::class.java) {
            FindingsPage.parse(response(1, 41, 20), 2)
        }
        assertThrows(org.json.JSONException::class.java) {
            FindingsPage.parse(response(1, 1, 1).put("items", JSONArray().put("invalid")), 1)
        }
    }

    private fun response(page: Int, total: Int, count: Int): JSONObject {
        val items = JSONArray()
        repeat(count) { items.put(JSONObject().put("finding_id", it.toString())) }
        return JSONObject().put("page", page).put("page_size", 20).put("total", total).put("items", items)
    }
}
