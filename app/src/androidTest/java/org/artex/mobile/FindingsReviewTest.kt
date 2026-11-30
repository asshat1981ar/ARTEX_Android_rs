package org.artex.mobile

import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.regex.Pattern

class FindingsReviewTest {
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    @Test fun loadsNativeLibrary() {
        val response = JSONObject(NativeApi.request("http://localhost", "", "/api/health", ""))
        assertTrue(response.getString("error").contains("HTTPS"))
    }

    @Test fun returnsFromEvidenceToTheSameFindingsPage() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.request = { _, token, path, _ ->
                    val data = if (path == "/api/auth/login") {
                        JSONObject().put("token", "fixture-token")
                    } else if (token == "fixture-token") {
                        fixture(path)
                    } else {
                        null
                    }
                    if (data == null) JSONObject().put("error", "Unexpected request").toString()
                    else JSONObject().put("data", data).toString()
                }
            }
            tap("Sign in")
            tap("Findings")
            tap("Next page")
            expectText("Page 2 · 21 findings")
            tap("View finding 21")
            tap("Traffic evidence")
            tap("View request and response")
            expectText("Traffic detail")
            expectText("Fixture evidence", partial = true)

            tap("Back")
            expectText("Traffic evidence")
            tap("Back")
            expectText("Finding 21")
            tap("Back")
            expectText("Page 2 · 21 findings")
            tap("Previous page")
            expectText("Page 1 · 21 findings")
        }
    }

    private fun fixture(path: String): JSONObject? = when (path) {
        "/api/health" -> JSONObject().put("version", "0.7.0")
        "/api/exploration/findings?page=1&limit=20" -> page(1, 1..20)
        "/api/exploration/findings?page=2&limit=20" -> page(2, 21..21)
        "/api/exploration/findings/21" -> JSONObject().put("finding_id", "21")
        "/api/exploration/findings/21/traffic" ->
            JSONObject().put("bindings", JSONArray().put(JSONObject().put("id", "1")))
        "/api/exploration/findings/21/traffic/1" -> JSONObject().put("summary", "Fixture evidence")
        else -> null
    }

    private fun page(page: Int, ids: IntRange): JSONObject {
        val items = JSONArray()
        for (id in ids) items.put(JSONObject().put("finding_id", id.toString()).put("name", "Fixture finding $id"))
        return JSONObject().put("page", page).put("page_size", 20).put("total", 21).put("items", items)
    }

    private fun tap(label: String) {
        val selector = By.text(Pattern.compile(Pattern.quote(label), Pattern.CASE_INSENSITIVE)).enabled(true)
        val button = checkNotNull(device.wait(Until.findObject(selector), 10_000)) {
            "Enabled control not found: $label"
        }
        button.click()
    }

    private fun expectText(value: String, partial: Boolean = false) {
        val selector = if (partial) By.textContains(value) else By.text(value)
        assertTrue("Text not found: $value", device.wait(Until.hasObject(selector), 10_000))
    }
}
