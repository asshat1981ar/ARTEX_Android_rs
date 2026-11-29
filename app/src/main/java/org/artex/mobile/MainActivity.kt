package org.artex.mobile

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.text.InputType
import android.view.ViewGroup
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.Executors

object NativeApi {
    init { System.loadLibrary("artex_core") }
    @JvmStatic external fun request(base: String, token: String, path: String, body: String): String
}

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var status: TextView
    private var base = ""
    private var token = ""
    @Volatile private var generation = 0
    private var inFlight = false
    private var backAction: (() -> Unit)? = null

    override fun onCreate(state: Bundle?) { super.onCreate(state); loginScreen() }
    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (inFlight) { status.text = "Please wait for the current request"; return }
        backAction?.invoke() ?: super.onBackPressed()
    }
    override fun onDestroy() { generation++; token = ""; executor.shutdownNow(); super.onDestroy() }
    private fun layout(title: String) {
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 24, 24, 24) }
        setContentView(root)
        root.addView(TextView(this).apply { text = title; textSize = 24f })
        status = TextView(this); root.addView(status)
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(ScrollView(this).apply { addView(content) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    }
    private fun button(label: String, action: () -> Unit) { content.addView(Button(this).apply { text = label; setOnClickListener { action() } }) }
    private fun line(text: String) { content.addView(TextView(this).apply { this.text = text; textSize = 16f; setPadding(0, 12, 0, 12); setTextIsSelectable(true) }) }
    private fun loginScreen() {
        generation++; inFlight = false; token = ""; backAction = null; layout("Connect to ARTEX")
        val url = EditText(this).apply { hint = "HTTPS server origin (e.g. https://host:8787)"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI }; content.addView(url)
        val password = EditText(this).apply { hint = "ARTEX password"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }; content.addView(password)
        button("Sign in") {
            base = url.text.toString().trim()
            val body = JSONObject().put("username", "ARTEX").put("password", password.text.toString()).toString()
            password.text.clear()
            call("/api/auth/login", body) { data -> token = data.getString("token"); home() }
        }
        line("Use HTTPS with a publicly trusted certificate. Credentials and the session token are kept in memory only.")
    }
    private fun call(path: String, body: String = "", done: (JSONObject) -> Unit) {
        // A second tap must not queue another mutation while the first is pending.
        if (inFlight) return
        inFlight = true
        val current = generation; val server = base; val session = token
        val buttons = (0 until content.childCount).mapNotNull { content.getChildAt(it) as? Button }
        buttons.forEach { it.isEnabled = false }
        status.text = "Loading…"
        executor.execute {
            // Navigation or activity destruction may have invalidated a queued request.
            if (current != generation) return@execute
            val result = try { JSONObject(NativeApi.request(server, session, path, body)) } catch (_: Exception) { JSONObject().put("error", "Invalid response") }
            runOnUiThread {
                if (isFinishing || isDestroyed || current != generation) return@runOnUiThread
                inFlight = false
                buttons.forEach { it.isEnabled = true }
                if (result.has("error")) status.text = result.optString("error") + if (body.isNotEmpty() && session.isNotEmpty()) "\nThe outcome may be unknown; refresh server state before retrying." else ""
                else { status.text = ""; try { done(result.getJSONObject("data")) } catch (_: Exception) { status.text = "Unexpected server response" } }
            }
        }
    }
    private fun home() {
        generation++; inFlight = false; backAction = { loginScreen() }; layout("ARTEX Mobile")
        button("Tasks") { tasks() }; button("Pending approvals") { approvals() }; button("Findings") { findings() }
        button("Sign out") { loginScreen() }
        call("/api/health") { data -> status.text = "Server version: ${data.optString("version", "unknown")}. Baseline: v0.7.0." }
    }
    private fun screen(title: String, back: () -> Unit = { home() }) {
        generation++; inFlight = false; backAction = back; layout(title); button("Back", back)
    }
    private fun encoded(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    private fun tasks() {
        screen("Tasks"); button("Refresh") { tasks() }
        call("/api/tasks") { data ->
            val list = data.optJSONArray("tasks") ?: JSONArray()
            if (list.length() == 0) line("No tasks")
            for (i in 0 until list.length()) {
                val item = list.getJSONObject(i); val id = item.getString("id")
                line("${item.optString("name").ifBlank { item.optString("description") }}\n${item.optString("status")}\n$id")
                button("Pause $id") { confirm("Pause this task?") { control(id, "pause") } }
                button("Resume $id") { confirm("Resume this task?") { control(id, "resume") } }
            }
        }
    }
    private fun control(id: String, action: String) { call("/api/tasks/${encoded(id)}/control", JSONObject().put("action", action).toString()) { tasks() } }
    private fun approvals() {
        screen("Pending approvals"); button("Refresh") { approvals() }
        call("/api/intercept/pending") { data ->
            val list = data.optJSONArray("pending") ?: JSONArray()
            if (list.length() == 0) line("No pending approvals")
            for (i in 0 until list.length()) {
                val item = list.getJSONObject(i); val id = item.getLong("id")
                line("Task: ${item.optString("task_id", "unknown")}\n${item.optString("tool_name")} · ${item.optString("agent_name")}\nRisk: ${item.optJSONObject("risk")?.toString() ?: "not provided"}\n${item.optString("reason")}\n${item.optJSONObject("tool_input")?.toString(2) ?: ""}")
                for (decision in listOf("allowed", "denied")) button("$decision #$id") {
                    confirm("Confirm $decision for request #$id?") { call("/api/intercept/pending/$id/decide", JSONObject().put("decision", decision).toString()) { approvals() } }
                }
            }
        }
    }
    private fun findings(page: Int = 1) {
        screen("Findings"); button("Refresh") { findings(page) }
        call("/api/exploration/findings?page=$page&limit=20") { data ->
            // Fail visibly on incompatible responses rather than treating them as an empty list.
            val list = data.getJSONArray("items")
            val total = data.getLong("total")
            val currentPage = data.getInt("page")
            val pageSize = data.getInt("page_size")
            require(total >= 0 && currentPage == page && pageSize > 0 && list.length() <= pageSize)
            line("Page $currentPage · $total findings")
            if (list.length() == 0) line(if (page == 1) "No findings" else "No findings on this page. The list may have changed; go to the previous page.")
            for (i in 0 until list.length()) {
                val item = list.getJSONObject(i); val id = item.optString("finding_id")
                line("${item.optString("name").ifBlank { item.optString("vulnclass") }} · ${item.optString("severity")}\n${item.optString("summary")}")
                if (id.isNotBlank() && id != "null") button("View finding $id") { finding(id, page) }
            }
            if (page > 1) button("Previous page") { findings(page - 1) }
            if (currentPage.toLong() * pageSize < total) button("Next page") { findings(page + 1) }
        }
    }
    private fun finding(id: String, page: Int) {
        screen("Finding $id") { findings(page) }
        call("/api/exploration/findings/${encoded(id)}") { data -> line(data.toString(2)); button("Traffic evidence") { traffic(id, page) } }
    }
    private fun traffic(id: String, page: Int) {
        screen("Traffic evidence") { finding(id, page) }
        call("/api/exploration/findings/${encoded(id)}/traffic") { data ->
            val bindings = data.optJSONArray("bindings") ?: JSONArray()
            if (bindings.length() == 0) line("No linked traffic evidence")
            for (i in 0 until bindings.length()) {
                val binding = bindings.getJSONObject(i); val bindingId = binding.getString("id")
                line(binding.toString(2))
                button("View request and response") { trafficDetail(id, bindingId, page) }
            }
        }
    }
    private fun trafficDetail(id: String, binding: String, page: Int) {
        screen("Traffic detail") { traffic(id, page) }
        call("/api/exploration/findings/${encoded(id)}/traffic/${encoded(binding)}") { data -> line(data.toString(2)) }
    }
    private fun confirm(message: String, action: () -> Unit) { AlertDialog.Builder(this).setMessage(message).setNegativeButton("Cancel", null).setPositiveButton("Confirm") { _, _ -> action() }.show() }
}
