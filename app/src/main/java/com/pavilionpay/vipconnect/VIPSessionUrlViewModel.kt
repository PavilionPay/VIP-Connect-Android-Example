package com.pavilionpay.vipconnect

import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.lifecycle.ViewModel
import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.auth.Auth
import io.ktor.client.plugins.auth.providers.BearerTokens
import io.ktor.client.plugins.auth.providers.bearer
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.logging.DEFAULT
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Date
import java.util.UUID
import kotlin.random.Random

/** Whether the session is for a patron already enrolled in VIP Preferred or a new one who enrolls in the session.
 *  [path] is the last segment of the create-session path: `/api/patronsession/<path>`. */
enum class PatronType(val path: String) {
    EXISTING("existing"),
    NEW("new"),
}

/** Why a session could not be created, in words the home screen can show. */
class SessionCreationException(message: String) : Exception(message)

/**
 * A ViewModel responsible for creating a valid session url to launch the VIP Connect SDK.
 * This example gets a session by calling Pavilion's API directly with test patron data;
 * a real app gets the session id from its own backend.
 */
class VIPSessionUrlViewModel : ViewModel() {

    companion object {
        private const val TAG = "VIPConnect"

        // Your operator's settings, from local.properties (see the README); the build copies them into BuildConfig.
        // local.properties is not checked in, so your secret stays out of source control.
        // These values were created when your Pavilion Operator account was created.
        // Contact your Pavilion representative if you need help obtaining these values.
        const val JWT_ISSUER: String = BuildConfig.VIP_JWT_ISSUER
        const val JWT_SECRET: String = BuildConfig.VIP_JWT_SECRET
        const val ENVIRONMENT: String = BuildConfig.VIP_ENVIRONMENT

        val baseUrl = "https://$ENVIRONMENT.api-gaming.paviliononline.io/sdk"

        // Where VIP Connect goes when the session ends. Sent as returnURL when the session is created; the Auth Tab
        // closes on it. This url is arbitrary and you may change it, but its scheme must match the scheme in
        // AndroidManifest.xml. Use a scheme unique to your app.
        const val RETURN_SCHEME = "closevip"
        const val RETURN_URL = "$RETURN_SCHEME://done"

        // The App Link that brings the patron back from their bank's app, built from vip.bankReturnHost and
        // vip.bankReturnPath in local.properties. See "Returning from the patron's bank app" in README.md.
        const val BANK_RETURN_URL = "https://${BuildConfig.VIP_BANK_RETURN_HOST}${BuildConfig.VIP_BANK_RETURN_PATH}"
    }

    /**
     * Creates a VIP Connect session and returns its id.
     *
     * @param patronType [PatronType.EXISTING] for a patron already enrolled in VIP Preferred, [PatronType.NEW] to
     *   enroll a new one.
     * @param testSSN For an existing patron only: a test SSN that Pavilion gave you for a patron already enrolled in
     *   the test environment. The patron is found with an account lookup. Empty uses the built-in test patron.
     *
     * This method is sufficient for the demo app, but your app should not connect to Pavilion's APIs directly;
     * instead, you should create your own web services that hold your secret values and have your app
     * connect to those.
     */
    suspend fun getPatronSessionId(patronType: PatronType, testSSN: String = ""): String {
        if (JWT_ISSUER.isBlank() || JWT_SECRET.isBlank() || ENVIRONMENT.isBlank()) {
            throw SessionCreationException(
                "Operator settings not set; please set vip.jwtIssuer and vip.jwtSecret in local.properties with the values for your operator provided by Pavilion, then rebuild."
            )
        }

        val response: HttpResponse = try {
            when (patronType) {
                PatronType.EXISTING -> {
                    val patron = if (testSSN.isBlank()) ExistingPatron.builtIn else lookUpPatron(testSSN)
                    client.post("$baseUrl/api/patronsession/${patronType.path}") {
                        contentType(ContentType.Application.Json)
                        setBody(patron.toSessionRequest())
                    }
                }
                PatronType.NEW -> client.post("$baseUrl/api/patronsession/${patronType.path}") {
                    contentType(ContentType.Application.Json)
                    setBody(newPatronSessionRequest())
                }
            }
        } catch (e: SessionCreationException) {
            throw e
        } catch (e: Exception) {
            throw SessionCreationException("Could not reach VIP Connect: ${e.message}")
        }

        val status = response.status.value
        if (status >= 400) {
            // Log the status and the API's error body (validation messages; no session or patron data) so a
            // failure can be told apart from a bad operator token.
            Log.w(TAG, "Create ${patronType.path} patron session failed: HTTP $status ${response.bodyAsText()}")
            if (status == 401 || status == 403) {
                throw SessionCreationException("Operator token invalid; please check the values in local.properties.")
            }
            throw SessionCreationException("Session could not be created (HTTP $status); see Logcat for the API's response.")
        }
        return response.body<PatronResponseDto>().sessionId
    }

    /**
     * Finds an enrolled patron by SSN with an account lookup, and returns what `patronsession/existing` needs.
     *
     * The SSN is sent only in this request's body. It is never logged or stored, and nor is the lookup response,
     * which holds the patron's details. In a real app the lookup runs on your backend.
     */
    private suspend fun lookUpPatron(ssn: String): ExistingPatron {
        val digits = ssn.filter(Char::isDigit)
        if (digits.length != 9) {
            throw SessionCreationException("Enter the 9-digit test SSN, or leave it empty to use the built-in test patron.")
        }

        val response: HttpResponse = client.post("$baseUrl/api/patronsession/accountlookup") {
            contentType(ContentType.Application.Json)
            setBody(AccountLookupRequestDto(idType = "SS", idNumber = digits, productType = "0"))
        }
        val status = response.status.value
        if (status >= 400) {
            Log.w(TAG, "Account lookup failed: HTTP $status")
            throw SessionCreationException(
                when (status) {
                    404 -> "No enrolled patron was found for that test SSN in this environment."
                    401, 403 -> "Operator token invalid; please check the values in local.properties."
                    else -> "Account lookup failed (HTTP $status)."
                }
            )
        }

        val account = response.body<AccountLookupResponseDto>()
        // The lookup returns the date of birth as MMddyyyy; patronsession/existing needs a date such as MM/dd/yyyy.
        val dob = account.dateOfBirth.filter(Char::isDigit)
        if (dob.length != 8) {
            throw SessionCreationException("The account lookup returned a date of birth in an unexpected format.")
        }
        val dateOfBirth = "${dob.substring(0, 2)}/${dob.substring(2, 4)}/${dob.substring(4)}"
        // patronID is your own id for the player. The sample makes a stable one from the VIP card number.
        return ExistingPatron(patronId = "demo-${account.vipCardNumber}", vipCardNumber = account.vipCardNumber, dateOfBirth = dateOfBirth)
    }

    /**
     * Creates the url to launch a VIP SDK session.
     *
     * The bank-return link goes in both `finicityRedirectUrl` and `plaidRedirectUrl`: VIP Connect uses the one that
     * matches your operator's provider. For more info on how to build this url, see
     * https://developer.vippreferred.com/Guides/invoke-web-component#open-via-url
     */
    fun createVIPSessionUrl(sessionId: String, transactionType: String = "deposit"): String {
        return Uri.parse(baseUrl).buildUpon()
            .appendQueryParameter("mode", transactionType)
            .appendQueryParameter("finicityRedirectUrl", BANK_RETURN_URL)
            .appendQueryParameter("plaidRedirectUrl", BANK_RETURN_URL)
            .fragment(sessionId)
            .build()
            .toString()
    }

    private val client: HttpClient = HttpClient {
        // Install the Auth feature and configure it to use bearer authentication.
        install(Auth) {
            bearer {
                loadTokens {
                    val token = generateJWT()
                    BearerTokens(token, token)
                }
            }
        }
        // Install the ContentNegotiation feature and configure it to use JSON.
        install(ContentNegotiation) {
            json(
                json = Json {
                    ignoreUnknownKeys = true
                },
            )
        }
        // Log each request's method, url and status only. Request and response bodies are not logged: they hold
        // patron details, and the account lookup request holds the test SSN.
        install(Logging) {
            logger = Logger.DEFAULT
            level = LogLevel.INFO
            sanitizeHeader { header -> header == HttpHeaders.Authorization }
        }
    }

    /**
     * Generates a JWT.
     *
     * The JWT is signed with HMAC256 using the operator secret. It has an issuer, an audience, an issued-at time,
     * a "not before" time and an expiration time, the same claims as the iOS sample.
     *
     * - Warning: Do not generate tokens in a production app. Sign them on your backend, which holds the secret.
     */
    private fun generateJWT(): String {
        val decoded = Base64.decode(JWT_SECRET.toByteArray(), Base64.DEFAULT)
        val algorithm = Algorithm.HMAC256(decoded)
        val now = System.currentTimeMillis()
        return JWT.create()
            .withIssuer(JWT_ISSUER)
            .withAudience("vip-api-$ENVIRONMENT")
            .withIssuedAt(Date(now))
            // 5 minutes in the past, so the token is valid at once even if the device clock is slightly ahead of the server
            .withNotBefore(Date(now - 300_000))
            .withExpiresAt(Date(now + 1_200_000))
            .sign(algorithm)
    }

    private fun newTransactionId(): String = UUID.randomUUID().toString().replace("-", "").take(24)

    /**
     * A new patron: one VIP Preferred hasn't seen, who enrolls in this session.
     *
     * Every call makes a different patron: a fresh patron id and a generated test ID number, so each run
     * enrolls from scratch (for example, to link a bank account for the first time).
     *
     * These are made-up test values for a test environment. A real app sends the patron's own details from your
     * backend; never hardcode or log real ones.
     */
    private fun newPatronSessionRequest() = NewPatronRequestDto(
        patronID = UUID.randomUUID().toString(),
        dateOfBirth = "07/03/1964",
        firstName = "Demo",
        middleInitial = "B",
        lastName = "App",
        email = "demo@example.com",
        mobilePhone = "8434811326",
        streetName = "100 B St",
        city = "Demo",
        state = "ME",
        zip = "12345",
        country = "USA",
        idType = "SS",
        idNumber = testIdNumber(),
        remainingDailyDeposit = 999.99,
        walletBalance = 1000.0,
        transactionID = newTransactionId(),
        transactionAmount = 10.0,
        transactionType = 0,
        returnURL = RETURN_URL,
        productType = "0",
    )

    /** A made-up 9-digit test ID number: "5555" followed by 5 random digits, new on every call. */
    private fun testIdNumber(): String = "5555" + Random.nextInt(10000, 100000).toString()

    private fun ExistingPatron.toSessionRequest() = ExistingPatronRequestDto(
        patronID = patronId,
        vipCardNumber = vipCardNumber,
        dateOfBirth = dateOfBirth,
        remainingDailyDeposit = 999.99,
        walletBalance = 1000.0,
        transactionID = newTransactionId(),
        transactionAmount = 10.0,
        transactionType = 0,
        returnURL = RETURN_URL,
        productType = "0",
    )
}

/** What `patronsession/existing` needs to identify an enrolled patron. */
data class ExistingPatron(
    val patronId: String,
    val vipCardNumber: String,
    val dateOfBirth: String,
) {
    companion object {
        /** The built-in test patron, used when no test SSN is entered. */
        val builtIn = ExistingPatron(
            patronId = "cb7c887d-6687-4aa5-a664-31cf6c810df7",
            vipCardNumber = "7210806973",
            dateOfBirth = "04/15/1980",
        )
    }
}

@Serializable
data class ExistingPatronRequestDto(
    val patronID: String,
    val vipCardNumber: String,
    val dateOfBirth: String,
    val remainingDailyDeposit: Double,
    val walletBalance: Double,
    val transactionID: String,
    val transactionAmount: Double,
    val transactionType: Byte,
    val returnURL: String,
    val productType: String,
)

@Serializable
data class NewPatronRequestDto(
    val patronID: String,
    val dateOfBirth: String,
    val firstName: String,
    val middleInitial: String,
    val lastName: String,
    val email: String,
    val mobilePhone: String,
    val streetName: String,
    val city: String,
    val state: String,
    val zip: String,
    val country: String,
    val idType: String,
    val idNumber: String,
    val remainingDailyDeposit: Double,
    val walletBalance: Double,
    val transactionID: String,
    val transactionAmount: Double,
    val transactionType: Byte,
    val returnURL: String,
    val productType: String,
)

@Serializable
data class AccountLookupRequestDto(val idType: String, val idNumber: String, val productType: String)

/** The two fields the sample uses from the account lookup response; the rest is ignored. */
@Serializable
data class AccountLookupResponseDto(val vipCardNumber: String, val dateOfBirth: String)

@Serializable
data class PatronResponseDto(val sessionId: String)
