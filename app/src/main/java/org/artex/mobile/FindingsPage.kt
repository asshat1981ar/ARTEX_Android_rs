package org.artex.mobile

import org.json.JSONObject

internal class FindingsPage private constructor(
    val items: List<JSONObject>,
    val total: Long,
    val previous: Int?,
    val next: Int?,
) {
    companion object {
        fun parse(data: JSONObject, requestedPage: Int): FindingsPage {
            val page = data.getInt("page")
            val size = data.getInt("page_size")
            val total = data.getLong("total")
            val items = data.getJSONArray("items")
            require(page > 0 && page == requestedPage && size > 0 && total >= 0)
            require(items.length() <= size)

            return FindingsPage(
                items = List(items.length()) { items.getJSONObject(it) },
                total = total,
                previous = if (page > 1) page - 1 else null,
                next = if (page < Int.MAX_VALUE && page.toLong() * size < total) page + 1 else null,
            )
        }
    }
}
