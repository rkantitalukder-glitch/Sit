package com.example.data.model

enum class AppTab {
    RUNNER,
    VAULT,
    EXTENSIONS,
    CONFIG
}

enum class RunnerStatus(val label: String) {
    IDLE("Idle"),
    RUNNING("Running"),
    COOLDOWN("Cooldown"),
    STOPPED("Stopped"),
    ERROR("Error")
}

enum class GmailMode(val title: String, val subtitle: String) {
    RANDOM_GMAIL("Auto Random Gmail", "Generates realistic @gmail.com addresses first, then switches to TempMail on OTP"),
    DOT_TRICK("Gmail Dot / +Alias", "Uses variations of your base Gmail address first, then switches to TempMail on OTP"),
    CUSTOM_POOL("Custom Gmail Pool", "Consumes your pasted Gmail addresses in order, then switches to TempMail on OTP")
}

data class CountryOption(
    val code: String,
    val name: String,
    val dialCode: String,
    val searchTerm: String = name
) {
    val chipLabel: String
        get() = if (code == "ALL") "All (${CountryCatalog.specificCountries.size})" else "$code $dialCode"
}

object CountryCatalog {
    val allOption = CountryOption("ALL", "All Countries", "")

    val specificCountries: List<CountryOption> = listOf(
        CountryOption("US", "United States", "+1"),
        CountryOption("BD", "Bangladesh", "+880"),
        CountryOption("IN", "India", "+91"),
        CountryOption("PK", "Pakistan", "+92"),
        CountryOption("CA", "Canada", "+1"),
        CountryOption("JP", "Japan", "+81"),
        CountryOption("GB", "United Kingdom", "+44"),
        CountryOption("DE", "Germany", "+49"),
        CountryOption("FR", "France", "+33"),
        CountryOption("AU", "Australia", "+61"),
        CountryOption("BR", "Brazil", "+55"),
        CountryOption("ID", "Indonesia", "+62"),
        CountryOption("PH", "Philippines", "+63"),
        CountryOption("VN", "Vietnam", "+84"),
        CountryOption("MY", "Malaysia", "+60"),
        CountryOption("SG", "Singapore", "+65"),
        CountryOption("TH", "Thailand", "+66"),
        CountryOption("TR", "Turkey", "+90"),
        CountryOption("SA", "Saudi Arabia", "+966"),
        CountryOption("AE", "United Arab Emirates", "+971"),
        CountryOption("EG", "Egypt", "+20"),
        CountryOption("NG", "Nigeria", "+234"),
        CountryOption("KE", "Kenya", "+254"),
        CountryOption("ZA", "South Africa", "+27"),
        CountryOption("MX", "Mexico", "+52"),
        CountryOption("AR", "Argentina", "+54"),
        CountryOption("CO", "Colombia", "+57"),
        CountryOption("CL", "Chile", "+56"),
        CountryOption("PE", "Peru", "+51"),
        CountryOption("ES", "Spain", "+34"),
        CountryOption("IT", "Italy", "+39"),
        CountryOption("NL", "Netherlands", "+31"),
        CountryOption("PL", "Poland", "+48"),
        CountryOption("SE", "Sweden", "+46"),
        CountryOption("NO", "Norway", "+47"),
        CountryOption("KR", "South Korea", "+82"),
        CountryOption("TW", "Taiwan", "+886"),
        CountryOption("HK", "Hong Kong", "+852"),
        CountryOption("NZ", "New Zealand", "+64"),
        CountryOption("RU", "Russia", "+7"),
        CountryOption("UA", "Ukraine", "+380"),
        CountryOption("LK", "Sri Lanka", "+94")
    )

    val chipCountries: List<CountryOption> = listOf(allOption) + specificCountries

    fun resolveForCycle(selectedCode: String): CountryOption {
        if (selectedCode.equals("ALL", ignoreCase = true)) {
            return specificCountries.random()
        }
        return specificCountries.firstOrNull { it.code.equals(selectedCode, ignoreCase = true) }
            ?: specificCountries.first { it.code == "US" }
    }
}

data class DobData(
    val month: Int = 6,
    val day: Int = 15,
    val year: Int = 1999
) {
    fun formatted(): String = "%02d/%02d/%04d".format(month, day, year)
}

data class SavedAccount(
    val id: String,
    val initialGmail: String,
    val tempEmail: String,
    val password: String,
    val username: String,
    val displayName: String,
    val dob: DobData,
    val phone: String,
    val country: String,
    val status: String = "Success",
    val createdAt: String
) {
    fun toExportLine(): String {
        val gmailPart = if (initialGmail.isNotBlank()) "Gmail: $initialGmail | " else ""
        return "${gmailPart}TempMail: $tempEmail | $password | $username | DOB: ${dob.formatted()} | $country 2FA: $phone"
    }
}

enum class LogLevel {
    INFO,
    SUCCESS,
    WARN,
    ERROR
}

data class LogEntry(
    val id: Long,
    val timestamp: String,
    val message: String,
    val level: LogLevel = LogLevel.INFO
)

data class ExtensionContentScript(
    val matches: List<String>,
    val excludeMatches: List<String> = emptyList(),
    val jsFiles: List<String> = emptyList(),
    val cssFiles: List<String> = emptyList(),
    val jsContents: List<Pair<String, String>> = emptyList(),
    val cssContents: List<Pair<String, String>> = emptyList(),
    val runAt: String = "document_idle",
    val allFrames: Boolean = false
)

data class BrowserExtension(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val isBuiltIn: Boolean,
    val isEnabled: Boolean,
    val permissions: List<String>,
    val hostPermissions: List<String>,
    val contentScripts: List<ExtensionContentScript>,
    val popupPath: String? = null,
    val iconPath: String? = null,
    val backgroundPath: String? = null,
    val popupHtml: String? = null,
    val popupScriptFiles: Map<String, String> = emptyMap(),
    val backgroundScript: String? = null,
    val manifestJson: String = "",
    val fileCount: Int = 0,
    val totalBytes: Long = 0L,
    val defaultLocale: String = "en",
    val installDirName: String = "",
    val installedAt: Long = System.currentTimeMillis()
)

data class AppSettings(
    val accountPassword: String = "",
    val selectedCountry: String = "US",
    val gmailMode: GmailMode = GmailMode.RANDOM_GMAIL,
    val baseGmail: String = "",
    val customGmailPool: String = "",
    val desktopUserAgent: Boolean = false,
    val autoLoop: Boolean = true,
    val blockMedia: Boolean = true,
    val pollTimeoutSec: Int = 120,
    val useCustomSelfie: Boolean = false
)
