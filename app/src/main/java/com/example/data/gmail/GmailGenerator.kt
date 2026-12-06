package com.example.data.gmail

import com.example.data.model.AppSettings
import com.example.data.model.GmailMode
import java.security.SecureRandom

object GmailGenerator {
    private val random = SecureRandom()
    private val firstNames = listOf(
        "liam", "noah", "ethan", "mason", "logan", "lucas", "oliver", "elijah",
        "caleb", "owen", "julian", "daniel", "nathan", "henry", "leo", "jack",
        "maya", "aria", "nora", "elena", "clara", "hannah", "grace", "chloe",
        "lucas", "aiden", "ryan", "dylan", "sophia", "zoe", "emma", "amelia"
    )
    private val lastNames = listOf(
        "carter", "brooks", "parker", "miller", "turner", "reed", "hayes", "pierce",
        "bennett", "foster", "morgan", "cooper", "howard", "ward", "gray", "price",
        "coleman", "jenkin", "simmons", "bailey", "rivera", "morris", "sanders", "ross"
    )
    private var poolIndex = 0
    private val usedGmails = mutableSetOf<String>()

    fun nextInitialGmail(settings: AppSettings): String {
        when (settings.gmailMode) {
            GmailMode.CUSTOM_POOL -> {
                val pool = settings.customGmailPool
                    .lines()
                    .map { it.trim() }
                    .filter { it.contains("@") && it.contains(".") }
                if (pool.isNotEmpty()) {
                    val unused = pool.firstOrNull { !usedGmails.contains(it.lowercase()) }
                    val chosen = unused ?: pool[poolIndex % pool.size]
                    poolIndex++
                    usedGmails.add(chosen.lowercase())
                    return chosen
                }
            }
            GmailMode.DOT_TRICK -> {
                val base = settings.baseGmail.trim()
                if (base.contains("@")) {
                    val parts = base.split("@", limit = 2)
                    val localClean = parts[0].substringBefore("+").replace(".", "")
                    val domain = parts[1].ifBlank { "gmail.com" }
                    if (localClean.length >= 3) {
                        val dotted = buildDotVariation(localClean)
                        val candidate = "$dotted@$domain"
                        if (!usedGmails.contains(candidate.lowercase())) {
                            usedGmails.add(candidate.lowercase())
                            return candidate
                        }
                        val plusCandidate = "$localClean+${1000 + random.nextInt(89999)}@$domain"
                        usedGmails.add(plusCandidate.lowercase())
                        return plusCandidate
                    }
                }
            }
            GmailMode.RANDOM_GMAIL -> Unit
        }

        // Default realistic random @gmail.com generator
        repeat(10) {
            val first = firstNames[random.nextInt(firstNames.size)]
            val last = lastNames[random.nextInt(lastNames.size)]
            val sep = if (random.nextBoolean()) "." else ""
            val suffix = (100 + random.nextInt(99899)).toString()
            val candidate = "$first$sep$last$suffix@gmail.com"
            if (!usedGmails.contains(candidate)) {
                usedGmails.add(candidate)
                return candidate
            }
        }
        val fallback = "meta.${System.currentTimeMillis().toString(36)}@gmail.com"
        usedGmails.add(fallback)
        return fallback
    }

    private fun buildDotVariation(local: String): String {
        if (local.length < 3) return local
        val sb = StringBuilder()
        var inserted = false
        for (i in local.indices) {
            sb.append(local[i])
            if (i < local.length - 1 && random.nextInt(3) == 0) {
                sb.append('.')
                inserted = true
            }
        }
        if (!inserted) {
            sb.insert(local.length / 2, '.')
        }
        return sb.toString()
    }

    fun generateRandomHumanName(): String {
        val first = firstNames[random.nextInt(firstNames.size)].replaceFirstChar { it.uppercase() }
        val last = lastNames[random.nextInt(lastNames.size)].replaceFirstChar { it.uppercase() }
        return "$first $last"
    }

    fun generatePhoneNumberForCountry(countryCode: String): String {
        return when (countryCode.uppercase()) {
            "US" -> {
                val areas = listOf(
                    "201", "202", "206", "212", "213", "214", "305", "310", "312", "347",
                    "404", "415", "469", "512", "617", "646", "702", "713", "718", "818", "917", "929"
                )
                val area = areas[random.nextInt(areas.size)]
                var exchange = "${2 + random.nextInt(8)}${random.nextInt(10)}${random.nextInt(10)}"
                if (exchange == "555" || exchange.endsWith("11")) {
                    exchange = "${2 + random.nextInt(8)}${2 + random.nextInt(7)}${2 + random.nextInt(8)}"
                }
                val sub = (1000 + random.nextInt(9000)).toString()
                "$area$exchange$sub"
            }
            "CA" -> {
                val areas = listOf(
                    "416", "437", "647", "514", "438", "604", "778", "403", "587", "613",
                    "905", "289", "519", "204", "306", "902"
                )
                val area = areas[random.nextInt(areas.size)]
                val exchange = "${2 + random.nextInt(8)}${2 + random.nextInt(7)}${random.nextInt(10)}"
                val sub = (1000 + random.nextInt(9000)).toString()
                "$area$exchange$sub"
            }
            "JP" -> {
                val prefixes = listOf("90", "80", "70")
                val prefix = prefixes[random.nextInt(prefixes.size)]
                val rest = 10000000 + random.nextInt(90000000)
                "$prefix$rest"
            }
            "BD" -> {
                val ops = listOf("017", "018", "019", "016", "015")
                val op = ops[random.nextInt(ops.size)]
                val rest = 10000000 + random.nextInt(90000000)
                "$op$rest"
            }
            "IN" -> "${6 + random.nextInt(4)}${100000000 + random.nextInt(900000000)}"
            "PK" -> "3${random.nextInt(5)}${10000000 + random.nextInt(90000000)}"
            "GB" -> "7${4 + random.nextInt(5)}${10000000 + random.nextInt(90000000)}"
            else -> "${2 + random.nextInt(7)}${100000000 + random.nextInt(899999999)}"
        }
    }
}
