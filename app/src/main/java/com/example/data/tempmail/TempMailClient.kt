package com.example.data.tempmail

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

data class TempMailSession(
    val email: String,
    val token: String = ""
)

class TempMailClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()
) {
    private val baseUrl = "https://tempmail.plus"
    private val domains = listOf(
        "mailto.plus",
        "fexpost.com",
        "fexbox.org",
        "mailbox.in.ua",
        "rover.info",
        "fextemp.com",
        "any.pink",
        "merepost.com"
    )
    private val random = SecureRandom()
    private val sixDigitRegex = Regex("\\b\\d{6}\\b")
    private val contextualCodeRegex = Regex(
        "(?:code(?:\\s+is)?|otp|verification|confirm(?:ation)?|fb[-:\\s]|pin)[:\\s#-]*(\\d{6})\\b",
        RegexOption.IGNORE_CASE
    )
    private val hexColorRegex = Regex("#[0-9a-f]{6}\\b", RegexOption.IGNORE_CASE)
    private val sessionUsedEmails = mutableSetOf<String>()
    private var emailNonce = 0
    private var domainCursor = -1

    private fun createRandomUsername(length: Int = 10): String {
        val letters = "abcdefghijklmnopqrstuvwxyz"
        val all = letters + "0123456789"
        emailNonce = (emailNonce + 1) % 1679616
        val timePart = System.currentTimeMillis().toString(36).takeLast(4)
        val noncePart = emailNonce.toString(36).padStart(2, '0')
        val sb = StringBuilder()
        sb.append("meta")
        sb.append(letters[random.nextInt(letters.length)])
        sb.append(timePart)
        sb.append(noncePart)
        repeat(length) {
            sb.append(all[random.nextInt(all.length)])
        }
        return sb.toString()
    }

    private fun getJsonString(url: String, token: String = ""): String {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("X-Requested-With", "XMLHttpRequest")
            .apply {
                if (token.isNotBlank()) header("X-Epin", token)
            }
            .get()
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("TempMail HTTP ${resp.code}: ${resp.message}")
            }
            return resp.body?.string().orEmpty()
        }
    }

    private fun parseMailList(raw: String): JSONArray {
        val trimmed = raw.trim()
        if (trimmed.startsWith("[")) {
            return JSONArray(trimmed)
        }
        val obj = JSONObject(trimmed)
        if (obj.optBoolean("result", true).not() && obj.has("err")) {
            val errObj = obj.optJSONObject("err")
            throw IllegalStateException(errObj?.optString("msg") ?: "TempMail Plus error")
        }
        return obj.optJSONArray("mail_list")
            ?: obj.optJSONArray("mails")
            ?: obj.optJSONArray("list")
            ?: JSONArray()
    }

    suspend fun generateRandomEmail(recentEmails: Set<String> = emptySet()): TempMailSession =
        withContext(Dispatchers.IO) {
            if (domainCursor < 0) {
                domainCursor = random.nextInt(domains.size)
            } else {
                domainCursor = (domainCursor + 1 + random.nextInt(domains.size - 1)) % domains.size
            }

            var lastError: Exception? = null
            for (i in domains.indices) {
                val domain = domains[(domainCursor + i) % domains.size]
                var email = "${createRandomUsername()}@$domain"
                var guard = 0
                while ((sessionUsedEmails.contains(email.lowercase()) || recentEmails.contains(email.lowercase())) && guard < 10) {
                    email = "${createRandomUsername()}@$domain"
                    guard++
                }

                try {
                    val url = "$baseUrl/api/mails".toHttpUrl().newBuilder()
                        .addQueryParameter("email", email)
                        .addQueryParameter("limit", "20")
                        .addQueryParameter("epin", "")
                        .build()
                        .toString()

                    val body = getJsonString(url)
                    val list = parseMailList(body)
                    if (list.length() > 0 && i < 4) {
                        continue
                    }

                    sessionUsedEmails.add(email.lowercase())
                    return@withContext TempMailSession(email = email, token = "")
                } catch (e: Exception) {
                    lastError = e
                }
            }
            throw lastError ?: IllegalStateException("Failed to initialize TempMail Plus inbox")
        }

    suspend fun getInboxMailIds(email: String, token: String = ""): Set<String> =
        withContext(Dispatchers.IO) {
            if (email.isBlank()) return@withContext emptySet()
            try {
                val url = "$baseUrl/api/mails".toHttpUrl().newBuilder()
                    .addQueryParameter("email", email)
                    .addQueryParameter("limit", "20")
                    .addQueryParameter("epin", token)
                    .build()
                    .toString()
                val list = parseMailList(getJsonString(url, token))
                val ids = mutableSetOf<String>()
                for (i in 0 until list.length()) {
                    val item = list.optJSONObject(i) ?: continue
                    val id = extractMailId(item)
                    if (id.isNotBlank()) ids.add(id)
                }
                ids
            } catch (_: Exception) {
                emptySet()
            }
        }

    suspend fun waitForCode(
        email: String,
        token: String = "",
        timeoutMs: Long = 120_000L,
        excludeIds: Set<String> = emptySet(),
        isAborted: () -> Boolean = { false }
    ): String? = withContext(Dispatchers.IO) {
        val deadline = System.currentTimeMillis() + timeoutMs
        val checkedNoCodeIds = mutableSetOf<String>()

        while (System.currentTimeMillis() < deadline) {
            if (isAborted()) return@withContext null

            try {
                val url = "$baseUrl/api/mails".toHttpUrl().newBuilder()
                    .addQueryParameter("email", email)
                    .addQueryParameter("limit", "20")
                    .addQueryParameter("epin", token)
                    .build()
                    .toString()

                val list = parseMailList(getJsonString(url, token))
                val items = mutableListOf<JSONObject>()
                for (i in 0 until list.length()) {
                    list.optJSONObject(i)?.let { items.add(it) }
                }
                items.sortByDescending { extractMailId(it).toLongOrNull() ?: 0L }

                val freshItems = items.filter { item ->
                    val id = extractMailId(item)
                    id.isBlank() || (!excludeIds.contains(id) && !checkedNoCodeIds.contains(id))
                }

                val details = freshItems.map { item ->
                    val id = extractMailId(item)
                    var merged = item
                    var fetched = false
                    if (id.isNotBlank()) {
                        try {
                            val detailUrl = "$baseUrl/api/mails/$id".toHttpUrl().newBuilder()
                                .addQueryParameter("email", email)
                                .addQueryParameter("epin", token)
                                .build()
                                .toString()
                            val detailObj = JSONObject(getJsonString(detailUrl, token))
                            val copy = JSONObject(item.toString())
                            val keys = detailObj.keys()
                            while (keys.hasNext()) {
                                val k = keys.next()
                                copy.put(k, detailObj.get(k))
                            }
                            merged = copy
                            fetched = true
                        } catch (_: Exception) {
                        }
                    }
                    Triple(id, merged, fetched)
                }

                for ((_, mailObj, _) in details) {
                    if (isTargetServiceMail(mailObj)) {
                        val code = extractSixDigitCode(mailObj)
                        if (code != null) return@withContext code
                    }
                }

                for ((id, mailObj, fetched) in details) {
                    val code = extractSixDigitCode(mailObj)
                    if (code != null) return@withContext code
                    if (fetched && id.isNotBlank()) {
                        checkedNoCodeIds.add(id)
                    }
                }
            } catch (_: Exception) {
            }

            val rem = deadline - System.currentTimeMillis()
            if (rem <= 0) break
            val sleepEnd = System.currentTimeMillis() + minOf(3000L + random.nextInt(700), rem)
            while (System.currentTimeMillis() < sleepEnd) {
                if (isAborted()) return@withContext null
                delay(250L)
            }
        }
        null
    }

    private fun extractMailId(obj: JSONObject): String {
        val raw = obj.opt("mail_id") ?: obj.opt("id") ?: obj.opt("_id") ?: return ""
        return raw.toString()
    }

    private fun stripHtml(html: String): String {
        return html
            .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<[^>]*>"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun decodeBasicEntities(str: String): String {
        return str
            .replace("&nbsp;", " ", ignoreCase = true)
            .replace("&amp;", "&", ignoreCase = true)
            .replace(Regex("&#(\\d+);")) { m ->
                m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: ""
            }
    }

    private fun isTargetServiceMail(mail: JSONObject): Boolean {
        val combined = listOf(
            mail.optString("from"),
            mail.optString("from_mail"),
            mail.optString("from_name"),
            mail.optString("sender"),
            mail.optString("subject"),
            mail.optString("text"),
            stripHtml(mail.optString("html")),
            mail.optString("body")
        ).joinToString(" ").lowercase()

        return combined.contains("meta ai") ||
            combined.contains("meta.ai") ||
            combined.contains("muse ai") ||
            combined.contains("muse.ai") ||
            combined.contains("facebook") ||
            combined.contains("accountscenter") ||
            combined.contains("verification") ||
            combined.contains("code") ||
            Regex("\\bmeta\\b").containsMatchIn(combined) ||
            Regex("\\bmuse\\b").containsMatchIn(combined)
    }

    private fun extractSixDigitCode(mail: JSONObject): String? {
        val candidates = listOf(
            mail.optString("subject"),
            mail.optString("text"),
            mail.optString("body"),
            stripHtml(mail.optString("html"))
        )
        for (raw in candidates) {
            if (raw.isBlank()) continue
            val field = decodeBasicEntities(raw)
            val contextual = contextualCodeRegex.find(field)
            if (contextual != null) return contextual.groupValues[1]
            val cleaned = hexColorRegex.replace(field, " ")
            val match = sixDigitRegex.find(cleaned)
            if (match != null) return match.value
        }
        return null
    }
}
