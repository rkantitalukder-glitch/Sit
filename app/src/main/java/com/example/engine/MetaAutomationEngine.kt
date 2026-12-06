package com.example.engine

import com.example.data.gmail.GmailGenerator
import com.example.data.model.AppSettings
import com.example.data.model.CountryCatalog
import com.example.data.model.CountryOption
import com.example.data.model.DobData
import com.example.data.model.LogLevel
import com.example.data.model.RunnerStatus
import com.example.data.model.SavedAccount
import com.example.data.storage.AppStorageRepository
import com.example.data.tempmail.TempMailClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.random.Random

data class EngineProgress(
    val status: RunnerStatus = RunnerStatus.IDLE,
    val stepName: String = "idle",
    val currentUrl: String = "about:blank",
    val doneCount: Int = 0
)

class MetaAutomationEngine(
    private val bridge: WebViewAutomationBridge,
    private val tempMailClient: TempMailClient,
    private val storage: AppStorageRepository,
    private val onProgress: (EngineProgress) -> Unit,
    private val onLog: (String, LogLevel) -> Unit,
    private val onAccountSaved: (List<SavedAccount>) -> Unit
) {
    private var runJob: Job? = null

    @Volatile
    private var isRunning: Boolean = false

    @Volatile
    var isAwaitingSelfieUpload: Boolean = false
        private set

    private var doneCount: Int = 0

    private data class CycleContext(
        var initialGmail: String = "",
        var tempEmail: String = "",
        var tempToken: String = "",
        var password: String = "",
        var username: String = "",
        var displayName: String = "",
        var dob: DobData = DobData(6, 15, Random.nextInt(1996, 2005)),
        var country: CountryOption = CountryCatalog.resolveForCycle("US"),
        var phoneNational: String = "",
        var phoneFull: String = "",
        var preMuseMailIds: Set<String> = emptySet(),
        var museOtpCode: String = ""
    )

    fun start(scope: CoroutineScope, settingsProvider: () -> AppSettings) {
        if (isRunning) return
        val initialSettings = settingsProvider()
        if (initialSettings.accountPassword.length < 6) {
            onLog("Password must be at least 6 characters.", LogLevel.ERROR)
            onProgress(EngineProgress(RunnerStatus.ERROR, "invalid_password", bridge.currentUrl, doneCount))
            return
        }

        isRunning = true
        onProgress(EngineProgress(RunnerStatus.RUNNING, "starting", bridge.currentUrl, doneCount))
        onLog(
            "Started automation (Gmail-first -> OTP Edit Email -> TempMail -> Muse AI). Country: ${initialSettings.selectedCountry}",
            LogLevel.SUCCESS
        )

        runJob = scope.launch(Dispatchers.Default) {
            while (isRunning) {
                val settings = settingsProvider()
                val ctx = CycleContext(
                    password = settings.accountPassword,
                    dob = DobData(6, 15, Random.nextInt(1996, 2005)),
                    country = CountryCatalog.resolveForCycle(settings.selectedCountry)
                )

                try {
                    runSingleCycle(ctx, settings)
                    doneCount++
                    onProgress(EngineProgress(RunnerStatus.COOLDOWN, "cooldown", bridge.currentUrl, doneCount))
                    onLog("Cycle #$doneCount finished! Wiping session...", LogLevel.SUCCESS)
                    bridge.wipeAllBrowserData()

                    if (!settings.autoLoop) {
                        isRunning = false
                        onProgress(EngineProgress(RunnerStatus.IDLE, "completed", "about:blank", doneCount))
                        break
                    }

                    val cooldownSec = Random.nextInt(4, 9)
                    for (sec in cooldownSec downTo 1) {
                        if (!isRunning) break
                        onProgress(EngineProgress(RunnerStatus.COOLDOWN, "cooldown (${sec}s)", "about:blank", doneCount))
                        delay(1000)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (!isRunning) break
                    onLog("Cycle error: ${e.message ?: "Unknown error"}. Resetting session...", LogLevel.ERROR)
                    onProgress(EngineProgress(RunnerStatus.ERROR, "recovering", bridge.currentUrl, doneCount))
                    bridge.wipeAllBrowserData()
                    interruptibleSleep(3000)
                }
            }
        }
    }

    fun stop() {
        isRunning = false
        isAwaitingSelfieUpload = false
        runJob?.cancel()
        runJob = null
        onLog("Automation stopped by user.", LogLevel.WARN)
        onProgress(EngineProgress(RunnerStatus.STOPPED, "stopped", bridge.currentUrl, doneCount))
    }

    fun consumeSelfieUploadFlag() {
        isAwaitingSelfieUpload = false
    }

    suspend fun wipeNow() {
        bridge.wipeAllBrowserData()
        onLog("Browser cookies, cache, and site storage wiped.", LogLevel.INFO)
        if (!isRunning) {
            onProgress(EngineProgress(RunnerStatus.IDLE, "idle", "about:blank", doneCount))
        }
    }

    private suspend fun runSingleCycle(ctx: CycleContext, settings: AppSettings) {
        step("open_meta") {
            onLog("Wiping cookies & opening https://www.meta.ai/ ...", LogLevel.INFO)
            bridge.wipeAllBrowserData()
            delay(350)
            bridge.loadUrl("https://www.meta.ai/")
            waitForPageReady(12000)
            val ready = waitForElement(
                listOf("Log in", "Login", "Sign in", "a[href*=\"auth.meta.com\"]", "Sign up"),
                15000
            ) ?: throw IllegalStateException("meta.ai Log in button did not render")
            onLog("Loaded meta.ai ($ready ready).", LogLevel.INFO)
        }

        step("click_login") {
            onLog("Clicking Log in on meta.ai...", LogLevel.INFO)
            val nextTargets = listOf(
                "Use mobile number or email address",
                "Use mobile number or email",
                "Continue with email",
                "What's your mobile number or email address?",
                "input[type=\"email\"]",
                "input[name=\"email\"]",
                "Log in or sign up",
                "Get started on Meta AI"
            )
            val alreadyOpen = waitForElement(nextTargets, 400)
            if (alreadyOpen == null) {
                val clickRes = clickElement(
                    listOf(
                        "a[href*=\"auth.meta.com\"]",
                        "button[aria-label*=\"Log in\" i]",
                        "[role=\"button\"][aria-label*=\"Log in\" i]",
                        "Log in",
                        "Login",
                        "Sign in"
                    )
                )
                val href = clickRes.optString("href")
                val hit = waitForElement(nextTargets, 4500)
                if (hit == null && href.contains("auth.meta.com")) {
                    bridge.loadUrl(href)
                    waitForPageReady(10000)
                    waitForElement(nextTargets, 10000)
                        ?: throw IllegalStateException("Auth screen did not open")
                } else if (hit == null) {
                    clickElement(listOf("Log in", "Login", "a[href*=\"auth.meta.com\"]"))
                    waitForElement(nextTargets, 12000)
                        ?: throw IllegalStateException("Auth screen did not open after retry")
                }
            }
            onLog("Auth screen opened.", LogLevel.INFO)
        }

        step("click_mobile_option") {
            val emailInputs = listOf(
                "What's your mobile number or email address?",
                "input[aria-label*=\"mobile number or email\" i]",
                "input[type=\"email\"]",
                "input[name=\"email\"]"
            )
            if (waitForElement(emailInputs, 1200) == null) {
                val optionTargets = listOf(
                    "Use mobile number or email address",
                    "Use mobile number or email",
                    "Continue with mobile number or email",
                    "Sign up with mobile number or email",
                    "Continue with email",
                    "Sign up with email",
                    "Use email address",
                    "Use email"
                )
                val matched = waitForElement(optionTargets, 15000)
                    ?: throw IllegalStateException("Use mobile number or email option not found")
                clickElement(listOf(matched))
                waitForElement(emailInputs + listOf("input[type=\"text\"]"), 12000)
                    ?: throw IllegalStateException("Email input screen did not appear")
            }
        }

        step("fill_gmail") {
            ctx.initialGmail = GmailGenerator.nextInitialGmail(settings)
            onLog("Step 1 Email (Gmail first): ${ctx.initialGmail}", LogLevel.SUCCESS)
            ensureEmailSeated(ctx.initialGmail)
            delay(400)
        }

        step("click_continue_meta") {
            val dobTargets = listOf(
                "Get started on Meta AI",
                "We'll create your Meta account",
                "What's your birthday?",
                "select[aria-label*=\"Year\" i]",
                "[role=\"combobox\"][aria-label*=\"Year\" i]",
                "input[type=\"password\"]"
            )
            if (waitForElement(dobTargets, 600) == null) {
                clickElement(listOf("Continue", "Next", "button[type=\"submit\"]"))
                waitForElement(dobTargets, 15000)
                    ?: throw IllegalStateException("DOB / Password screen did not load")
            }
        }

        step("fill_dob_password") {
            onLog("Filling DOB (Year ${ctx.dob.year}) & Password...", LogLevel.INFO)
            fillDobOnPage(ctx.dob)
            delay(250)
            val passRes = bridge.evaluateJson(DomScripts.fillPasswordReactSafeScript(ctx.password))
            if (passRes?.optBoolean("filled", false) == true) {
                onLog("Filled DOB & Password.", LogLevel.INFO)
            } else {
                onLog("DOB filled; checking if password is on next screen.", LogLevel.INFO)
            }
        }

        step("click_continue_meta2") {
            val detailsOrConfirm = listOf(
                "Edit your Meta AI details",
                "input[aria-label*=\"Name\" i]",
                "Confirm Your account",
                "Confirm your account",
                "Enter the confirmation code",
                "Enter confirmation code",
                "Enter your code"
            )
            if (waitForElement(detailsOrConfirm, 500) == null) {
                clickElement(listOf("Continue", "Next", "button[type=\"submit\"]"))
                val next = waitForElement(
                    detailsOrConfirm + listOf("input[type=\"password\"]", "Create a password"),
                    15000
                ) ?: throw IllegalStateException("Next signup step did not load")
                if (next.contains("password", ignoreCase = true)) {
                    bridge.evaluateJson(DomScripts.fillPasswordReactSafeScript(ctx.password))
                    delay(300)
                    clickElement(listOf("Continue", "Next", "button[type=\"submit\"]"))
                    waitForElement(detailsOrConfirm, 15000)
                        ?: throw IllegalStateException("Meta details screen did not load")
                }
            }
        }

        step("fill_username") {
            val confirmTargets = listOf(
                "Confirm Your account",
                "Confirm your account",
                "Enter the confirmation code",
                "Enter confirmation code",
                "Check your email"
            )
            if (waitForElement(confirmTargets, 500) == null) {
                ctx.displayName = GmailGenerator.generateRandomHumanName()
                val res = bridge.evaluateJson(
                    DomScripts.fillDetailsNameAndReadUsernameScript(ctx.displayName)
                )
                ctx.username = res?.optString("username").orEmpty().ifBlank { "meta_user" }
                onLog("Kept username (${ctx.username}); Name: ${ctx.displayName}", LogLevel.INFO)
            }
        }

        step("click_continue_meta3") {
            val otpTargets = listOf(
                "Confirm Your account",
                "Confirm your account",
                "Enter the confirmation code",
                "Enter confirmation code",
                "Enter your code",
                "Check your email",
                "We sent a code",
                "Edit number or email",
                "Edit mobile number or email",
                "Edit email"
            )
            if (waitForElement(otpTargets, 600) == null) {
                clickElement(listOf("Confirm", "Continue", "Next", "Finish", "button[type=\"submit\"]"))
                waitForElement(otpTargets, 18000)
                    ?: throw IllegalStateException("Meta OTP confirmation screen did not appear")
            }
        }

        // CRITICAL USER REQUIREMENT:
        // When Meta requests OTP, click "Edit number or email" and replace Gmail with TempMail!
        step("edit_email_on_otp") {
            onLog("OTP requested on Gmail! Clicking 'Edit number or email'...", LogLevel.SUCCESS)
            val editTargets = listOf(
                "Edit number or email",
                "Edit mobile number or email",
                "Edit email or mobile number",
                "Edit phone number or email",
                "Edit email address",
                "Edit email",
                "Change email",
                "Change number or email",
                "Update email",
                "Use a different email",
                "Wrong email",
                "[aria-label*=\"Edit\" i]",
                "a[href*=\"edit\" i]"
            )
            val editBtn = waitForElement(editTargets, 12000)
                ?: throw IllegalStateException("'Edit number or email' button not found on OTP screen")
            clickElement(listOf(editBtn) + editTargets)
            delay(500)
            waitForElement(EMAIL_SELECTORS, 12000)
                ?: throw IllegalStateException("Email edit input did not appear after clicking '$editBtn'")
        }

        step("fill_tempmail_after_edit") {
            onLog("Generating TempMail Plus email to replace Gmail...", LogLevel.INFO)
            val session = tempMailClient.generateRandomEmail()
            ctx.tempEmail = session.email
            ctx.tempToken = session.token
            onLog("TempMail generated: ${ctx.tempEmail}", LogLevel.SUCCESS)

            ensureEmailSeated(ctx.tempEmail)
            delay(350)

            val saveTargets = listOf("Continue", "Save", "Update", "Send code", "Next", "Confirm", "button[type=\"submit\"]")
            clickElement(saveTargets)
            delay(700)

            val confirmTargets = listOf(
                "Confirm Your account",
                "Confirm your account",
                "Enter the confirmation code",
                "Enter confirmation code",
                "Enter your code",
                "Check your email",
                "We sent a code"
            )
            waitForElement(confirmTargets, 15000)
            onLog("Switched Meta email to TempMail (${ctx.tempEmail}). Entering Muse AI...", LogLevel.SUCCESS)
        }

        step("open_muse") {
            onLog("Opening https://muse.ai/#weblink ...", LogLevel.INFO)
            bridge.loadUrl("https://muse.ai/#weblink")
            waitForPageReady(12000)
        }

        step("fill_muse_email") {
            val emailToUse = ctx.tempEmail
            val museReadyTargets = listOf(
                "Log in or create an account",
                "Mobile number or email address",
                *EMAIL_SELECTORS.toTypedArray()
            )
            if (waitForElement(museReadyTargets, 6000) == null) {
                val gw = waitForElement(
                    listOf("Use mobile number or email address", "Continue with email", "Log in", "Sign in", "Get started"),
                    4000
                )
                if (gw != null) {
                    clickElement(listOf(gw))
                    delay(500)
                }
            }
            waitForElement(EMAIL_SELECTORS, 12000)
                ?: throw IllegalStateException("Muse email input not found")
            ensureEmailSeated(emailToUse)
            onLog("Filled Muse email: $emailToUse", LogLevel.INFO)
        }

        step("click_continue_muse") {
            ctx.preMuseMailIds = tempMailClient.getInboxMailIds(ctx.tempEmail, ctx.tempToken)
            val codeTargets = listOf(
                "Enter your code to sign up",
                "Enter your code",
                "Enter confirmation code",
                "Enter the 6-digit code",
                "input[autocomplete=\"one-time-code\"]",
                "input[maxlength=\"1\"]",
                "input[name*=\"code\" i]"
            )
            for (attempt in 1..3) {
                if (waitForElement(codeTargets, 700) != null) break
                clickElement(listOf("Continue", "Next", "button[type=\"submit\"]"))
                if (waitForElement(codeTargets, 8000) != null) break
            }
            waitForElement(codeTargets, 10000)
                ?: throw IllegalStateException("Muse OTP code screen did not open")
        }

        step("fill_muse_code") {
            onLog("Polling TempMail Plus (${ctx.tempEmail}) for 6-digit OTP...", LogLevel.INFO)
            val otp = tempMailClient.waitForCode(
                email = ctx.tempEmail,
                token = ctx.tempToken,
                timeoutMs = settings.pollTimeoutSec * 1000L,
                excludeIds = ctx.preMuseMailIds,
                isAborted = { !isRunning }
            ) ?: throw IllegalStateException("Muse verification OTP timed out")
            ctx.museOtpCode = otp
            onLog("Received Muse OTP: $otp", LogLevel.SUCCESS)

            val fillRes = bridge.evaluateJson(DomScripts.fillOtpCodeScript(otp))
            if (fillRes?.optBoolean("ok", false) != true) {
                throw IllegalStateException("Failed to fill Muse OTP")
            }
            delay(600)
            val state = bridge.evaluateJson(DomScripts.getMuseCheckpointStateScript())
            if (state?.optBoolean("onWaitlist", false) != true &&
                state?.optBoolean("hasEnabledSubmitBtn", false) == true
            ) {
                runCatching { clickElement(listOf("Confirm", "Verify", "Continue", "Next", "button[type=\"submit\"]")) }
            }

            val deadline = System.currentTimeMillis() + 20_000L
            while (System.currentTimeMillis() < deadline && isRunning) {
                val st = bridge.evaluateJson(DomScripts.getMuseCheckpointStateScript())
                if (st?.optBoolean("onWaitlist", false) == true ||
                    st?.optBoolean("needsHumanConfirm", false) == true ||
                    st?.optBoolean("hasCaptcha", false) == true ||
                    st?.optBoolean("needsSelfieUpload", false) == true
                ) {
                    break
                }
                if (st?.optBoolean("hasError", false) == true) {
                    throw IllegalStateException("Muse error: ${st.optString("errorText")}")
                }
                delay(500)
            }
        }

        step("muse_verification_flow") {
            handleMuseHumanCaptchaAndSelfie()
        }

        step("waitlist_check") {
            val st = bridge.evaluateJson(DomScripts.getMuseCheckpointStateScript())
            if (st?.optBoolean("onWaitlist", false) != true) {
                waitForElement(
                    listOf(
                        "Join the waiting list for Muse",
                        "Join waiting list",
                        "Join the waitlist for Muse",
                        "You're on the waiting list",
                        "isn't available in your country"
                    ),
                    45_000
                ) ?: throw IllegalStateException("Muse waitlist screen not detected")
            }
            onLog("Entered Muse AI waitlist! Starting 2FA phone setup...", LogLevel.SUCCESS)
        }

        step("open_2fa_url") {
            onLog("Opening Meta Accounts Center 2FA...", LogLevel.INFO)
            bridge.loadUrl("https://accountscenter.meta.com/password_and_security/two_factor")
            waitForPageReady(12000)
        }

        step("click_get_started") {
            val smsTargets = listOf("Text message (SMS) or WhatsApp", "Text message (SMS)", "SMS")
            if (waitForElement(smsTargets, 1200) == null) {
                val matched = waitForElement(
                    listOf("Get started", "Set up two-factor authentication", "Two-factor authentication", "div[role=\"button\"]", "button"),
                    15000
                ) ?: throw IllegalStateException("2FA Get started / account button not found")
                clickElement(listOf(matched, "Get started", "Continue"))
                delay(600)
                val post = waitForElement(smsTargets + listOf("Get started"), 12000)
                if (post == "Get started") {
                    clickElement(listOf("Get started"))
                    waitForElement(smsTargets, 12000)
                }
            }
        }

        step("click_sms_whatsapp") {
            val targets = listOf("Text message (SMS) or WhatsApp", "Text message (SMS)", "SMS or WhatsApp", "SMS")
            val hit = waitForElement(targets, 15000)
                ?: throw IllegalStateException("SMS/WhatsApp 2FA option not found")
            clickElement(listOf(hit))
            delay(400)
        }

        step("click_continue_2fa") {
            val phoneTargets = listOf("input[type=\"tel\"]", "input[name*=\"phone\" i]", "input[name*=\"mobile\" i]", "Enter your phone number")
            if (waitForElement(phoneTargets, 700) == null) {
                clickElement(listOf("Continue", "Next", "button[type=\"submit\"]"))
                waitForElement(phoneTargets, 15000)
                    ?: throw IllegalStateException("2FA phone screen did not load")
            }
        }

        step("fill_phone_2fa") {
            ctx.phoneNational = GmailGenerator.generatePhoneNumberForCountry(ctx.country.code)
            ctx.phoneFull = "${ctx.country.dialCode}${ctx.phoneNational}"
            val phoneToFill = if (ctx.country.code == "BD") ctx.phoneNational else ctx.phoneFull
            onLog("Filling 2FA phone (${ctx.country.code}): $phoneToFill", LogLevel.INFO)
            val phoneSel = waitForElement(
                listOf("input[type=\"tel\"]", "input[name*=\"phone\" i]", "input[name*=\"mobile\" i]", "input[inputmode=\"tel\"]", "input[type=\"text\"]"),
                12000
            ) ?: throw IllegalStateException("2FA phone input not found")
            fillInputVerified(phoneSel, phoneToFill)
            clickElement(listOf("Next", "Continue", "button[type=\"submit\"]"))
            waitForElement(listOf("Enter confirmation code", "Enter the 6-digit code", "Confirmation code", "input[autocomplete=\"one-time-code\"]"), 12000)
        }

        step("open_contact_points") {
            bridge.loadUrl("https://accountscenter.meta.com/personal_info/contact_points")
            waitForPageReady(12000)
        }

        step("click_add_contact") {
            if (waitForElement(listOf("Add mobile number", "Add a mobile number"), 1000) == null) {
                val hit = waitForElement(listOf("Add new contact", "Add a new contact", "Add contact"), 15000)
                    ?: throw IllegalStateException("Add new contact button not found")
                clickElement(listOf(hit))
                waitForElement(listOf("Add mobile number", "Add a mobile number"), 12000)
            }
        }

        step("click_add_mobile") {
            val hit = waitForElement(listOf("Add mobile number", "Add a mobile number", "Add phone number"), 15000)
                ?: throw IllegalStateException("Add mobile number option not found")
            clickElement(listOf(hit))
            waitForElement(listOf("input[type=\"tel\"]", "input[name*=\"phone\" i]", "input[name*=\"mobile\" i]", "Enter mobile number"), 12000)
        }

        step("fill_phone_contact") {
            val phoneToFill = if (ctx.country.code == "BD") ctx.phoneNational else ctx.phoneFull
            val sel = waitForElement(
                listOf("input[type=\"tel\"]", "input[name*=\"phone\" i]", "input[name*=\"mobile\" i]", "input[type=\"text\"]"),
                12000
            ) ?: throw IllegalStateException("Contact Point phone input not found")
            fillInputVerified(sel, phoneToFill)
            clickElement(listOf("Next", "Continue", "Save", "button[type=\"submit\"]"))
            delay(1500)
        }

        step("save_credentials") {
            val nowIso = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            val account = SavedAccount(
                id = UUID.randomUUID().toString(),
                initialGmail = ctx.initialGmail,
                tempEmail = ctx.tempEmail,
                password = ctx.password,
                username = ctx.username,
                displayName = ctx.displayName,
                dob = ctx.dob,
                phone = ctx.phoneFull,
                country = ctx.country.code,
                status = "Success",
                createdAt = nowIso
            )
            val updated = storage.saveAccount(account)
            onAccountSaved(updated)
            onLog("Saved to Vault (#${updated.size}): ${account.tempEmail} (from ${account.initialGmail})", LogLevel.SUCCESS)
        }
    }

    private suspend fun step(name: String, block: suspend () -> Unit) {
        if (!isRunning) throw CancellationException("Stopped")
        val url = bridge.getPageUrl()
        onProgress(EngineProgress(RunnerStatus.RUNNING, name, url, doneCount))

        val limitRes = bridge.evaluateJson(DomScripts.detectRateLimitScript())
        if (limitRes?.optBoolean("limited", false) == true) {
            throw IllegalStateException("Rate limit detected: ${limitRes.optString("reason")}")
        }
        block()
    }

    private suspend fun handleMuseHumanCaptchaAndSelfie() {
        var loggedHuman = false
        var loggedCaptcha = false
        var loggedSelfie = false
        var selfieInjectAttempted = false
        var selfieConfirmClicked = false

        val deadline = System.currentTimeMillis() + 180_000L
        try {
            while (System.currentTimeMillis() < deadline && isRunning) {
                val st = bridge.evaluateJson(DomScripts.getMuseCheckpointStateScript()) ?: run {
                    delay(500)
                    continue
                }

                if (st.optBoolean("onWaitlist", false)) {
                    onLog("Waitlist page reached after verification!", LogLevel.SUCCESS)
                    return
                }
                if (st.optBoolean("hasError", false)) {
                    throw IllegalStateException("Muse verification error: ${st.optString("errorText")}")
                }

                val needsHuman = st.optBoolean("needsHumanConfirm", false)
                val hasCaptcha = st.optBoolean("hasCaptcha", false)
                val captchaSolved = st.optBoolean("captchaSolved", false)
                val needsSelfie = st.optBoolean("needsSelfieUpload", false)
                val hasUploadedPreview = st.optBoolean("hasUploadedPreview", false)
                val hasEnabledSubmit = st.optBoolean("hasEnabledSubmitBtn", false)

                when {
                    needsHuman -> {
                        if (!loggedHuman) {
                            onLog("Human verification detected! Clicking Confirm...", LogLevel.INFO)
                            loggedHuman = true
                        }
                        runCatching {
                            clickElement(
                                listOf(
                                    "Confirm",
                                    "Continue",
                                    "Start",
                                    "Verify",
                                    "Next",
                                    "button[type=\"submit\"]"
                                )
                            )
                        }
                        delay(1200)
                    }

                    hasCaptcha -> {
                        if (!loggedCaptcha) {
                            onLog("Captcha challenge detected. Waiting for Captcha Solver extension to complete...", LogLevel.INFO)
                            loggedCaptcha = true
                        }
                        if (captchaSolved && hasEnabledSubmit) {
                            onLog("Captcha solved! Clicking Continue / Confirm...", LogLevel.SUCCESS)
                            runCatching {
                                clickElement(listOf("Confirm", "Continue", "Verify", "Submit", "Next", "button[type=\"submit\"]"))
                            }
                            delay(1200)
                        } else {
                            delay(700)
                        }
                    }

                    needsSelfie -> {
                        if (!loggedSelfie) {
                            onLog("Upload your selfie screen detected! Attaching selfie photo...", LogLevel.INFO)
                            loggedSelfie = true
                        }

                        if (!hasUploadedPreview && !selfieInjectAttempted) {
                            selfieInjectAttempted = true
                            val selfieFile = storage.ensureSelfieUploadFile()
                            val b64 = android.util.Base64.encodeToString(
                                selfieFile.readBytes(),
                                android.util.Base64.NO_WRAP
                            )
                            val dtRes = bridge.evaluateJson(
                                DomScripts.injectSelfieFileDataTransferScript(b64, "selfie.jpg")
                            )
                            val dtOk = dtRes?.optBoolean("ok", false) == true &&
                                (dtRes.optInt("count", 0) > 0)
                            delay(650)

                            val afterDt = bridge.evaluateJson(DomScripts.getMuseCheckpointStateScript())
                            val previewReady = afterDt?.optBoolean("hasUploadedPreview", false) == true
                            if (!dtOk || !previewReady) {
                                // Trigger native WebChromeClient.onShowFileChooser via real MotionEvent tap
                                isAwaitingSelfieUpload = true
                                val uploadTargets = listOf(
                                    "Upload photo",
                                    "Upload your selfie",
                                    "Upload a selfie",
                                    "Take selfie",
                                    "Choose photo",
                                    "Choose file",
                                    "Select photo",
                                    "Upload",
                                    "input[type=\"file\"]"
                                )
                                val pt = bridge.evaluateJson(DomScripts.getElementTapPointScript(uploadTargets))
                                if (pt?.optBoolean("ok", false) == true) {
                                    bridge.tapCssPoint(
                                        pt.optDouble("x", 0.0).toFloat(),
                                        pt.optDouble("y", 0.0).toFloat()
                                    )
                                } else {
                                    runCatching { clickElement(uploadTargets) }
                                }
                                delay(1600)
                            }
                        } else if (hasUploadedPreview || hasEnabledSubmit) {
                            if (!selfieConfirmClicked) {
                                selfieConfirmClicked = true
                                onLog("Selfie attached! Clicking Confirm & waiting for waitlist...", LogLevel.SUCCESS)
                                runCatching {
                                    clickElement(listOf("Confirm", "Submit", "Continue", "Next", "button[type=\"submit\"]"))
                                }
                                delay(1600)
                            } else {
                                // Loading after selfie confirm
                                delay(800)
                            }
                        } else {
                            // Reset injection flag if still waiting for file attachment after retry
                            delay(900)
                            if (st.optBoolean("hasFileInput", false) && !hasUploadedPreview) {
                                selfieInjectAttempted = false
                            }
                        }
                    }

                    else -> {
                        // Loading transition between OTP -> Human Verification -> Captcha -> Selfie -> Waitlist
                        delay(600)
                    }
                }
            }
            throw IllegalStateException("Muse verification flow timed out before reaching waitlist")
        } finally {
            isAwaitingSelfieUpload = false
        }
    }

    private suspend fun waitForPageReady(timeoutMs: Long) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline && isRunning) {
            if (bridge.isDocumentReady()) return
            delay(180)
        }
    }

    private suspend fun waitForElement(targets: List<String>, timeoutMs: Long): String? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline && isRunning) {
            val res = bridge.evaluateJson(DomScripts.waitForElementScript(targets))
            val match = res?.optString("match").orEmpty()
            if (match.isNotBlank() && match != "null") return match
            delay(180)
        }
        return null
    }

    private suspend fun clickElement(targets: List<String>): org.json.JSONObject {
        val deadline = System.currentTimeMillis() + 4000L
        var lastErr = "Element not found"
        while (System.currentTimeMillis() < deadline && isRunning) {
            val res = bridge.evaluateJson(DomScripts.clickElementScript(targets))
            if (res?.optBoolean("ok", false) == true) return res
            lastErr = res?.optString("error") ?: lastErr
            delay(160)
        }
        throw IllegalStateException(lastErr)
    }

    private suspend fun fillInputVerified(selector: String, value: String) {
        repeat(4) {
            if (!isRunning) throw CancellationException("Stopped")
            val res = bridge.evaluateJson(DomScripts.fillInputScript(selector, value))
            if (res?.optBoolean("ok", false) == true) {
                delay(420)
                val read = bridge.evaluateJson(DomScripts.readInputValuesScript(selector))
                val arr: JSONArray? = read?.optJSONArray("values")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        if (arr.optString(i).trim() == value.trim()) return
                    }
                }
            }
            delay(300)
        }
        throw IllegalStateException("Input $selector did not retain value")
    }

    private suspend fun ensureEmailSeated(email: String) {
        val combined = EMAIL_SELECTORS.joinToString(", ")
        fillInputVerified(combined, email)
    }

    private suspend fun fillDobOnPage(dob: DobData) {
        val months = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
        selectDobField("year", listOf(dob.year.toString()))
        delay(150)
        val mName = months[(dob.month - 1).coerceIn(0, 11)]
        runCatching { selectDobField("month", listOf(mName, mName.take(3), dob.month.toString())) }
        delay(120)
        runCatching { selectDobField("day", listOf(dob.day.toString(), dob.day.toString().padStart(2, '0'))) }
    }

    private suspend fun selectDobField(role: String, candidates: List<String>) {
        val prep = bridge.evaluateJson(DomScripts.selectDobRolePrepScript(role, candidates))
        if (prep == null || prep.optBoolean("missing", false)) return
        if (prep.optBoolean("done", false)) return

        delay(220)
        var dir = 1
        val deadline = System.currentTimeMillis() + 6500L
        while (System.currentTimeMillis() < deadline && isRunning) {
            val pick = bridge.evaluateJson(DomScripts.selectDobDropdownOptionScript(role, candidates, dir))
            val status = pick?.optString("status").orEmpty()
            if (status == "clicked") {
                delay(280)
                return
            }
            if (status == "scrolled" && !pick!!.optBoolean("moved", true)) {
                dir *= -1
            }
            delay(180)
        }
    }

    private suspend fun interruptibleSleep(ms: Long) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end && isRunning) {
            delay(200)
        }
    }

    companion object {
        private val EMAIL_SELECTORS = listOf(
            "input[aria-label*=\"mobile number or email\" i]",
            "input[placeholder*=\"mobile number or email\" i]",
            "input[type=\"email\"]",
            "input[name=\"email\"]",
            "input[aria-label*=\"email\" i]",
            "input[placeholder*=\"email\" i]",
            "input[autocomplete=\"email\"]",
            "input[autocomplete=\"username\"]",
            "input[type=\"text\"]"
        )
    }
}
