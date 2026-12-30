// SHARED. One function for each endpoint. Tell the team before you change it.
package com.nexaid.firstright.data.network

import com.nexaid.firstright.BuildConfig
import com.nexaid.firstright.data.local.SessionStore
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNamingStrategy
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** The server said no. With no internet you get an IOException and not this. */
class ApiException(val status: Int, val detail: String) : Exception("$status: $detail")

@OptIn(ExperimentalSerializationApi::class)
internal val apiJson = Json {
    namingStrategy = JsonNamingStrategy.SnakeCase // etaMinutes <-> eta_minutes
    ignoreUnknownKeys = true // an older app keeps working when the server adds a field
    explicitNulls = false
    encodeDefaults = true
}

class ApiService(
    private val sessionStore: SessionStore,
    private val baseUrl: String = BuildConfig.BASE_URL,
    private val client: OkHttpClient = OkHttpClient(),
) {
    private val refreshLock = Mutex()

    // A refresh token works once. OkHttp may quietly send a request twice on an old connection,
    // and the server would then sign the user out. So refresh uses a new connection and no retry.
    private val refreshClient = client.newBuilder()
        .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
        .retryOnConnectionFailure(false)
        .build()

    // ---------- Part 1 ----------

    /** Makes a FAMILY account and signs in. */
    suspend fun signup(body: SignupRequest): TokenResponse =
        publicCall<TokenResponse>("POST", "/auth/signup", apiJson.encodeToString(body))
            .also { sessionStore.save(it) }

    suspend fun login(body: LoginRequest): TokenResponse =
        publicCall<TokenResponse>("POST", "/auth/login", apiJson.encodeToString(body))
            .also { sessionStore.save(it) }

    /** Always signs out on this phone, even with no internet. */
    suspend fun logout() {
        try {
            signedInText("POST", "/auth/logout") { apiJson.encodeToString(RefreshRequest(it.refreshToken)) }
        } catch (_: IOException) {
        } catch (_: ApiException) {
        } finally {
            withContext(NonCancellable) { sessionStore.clear() }
        }
    }

    suspend fun me(): MeResponse = get("/me")

    /** Each call is saved in the history log. Call it only when someone taps the button. */
    suspend fun getContact(incidentId: String): ContactResponse = get("/incidents/$incidentId/contact")

    suspend fun getTimeline(incidentId: String): List<TimelineEvent> = get("/incidents/$incidentId/timeline")

    // ---------- Part 2 ----------

    suspend fun createIncident(body: IncidentRequest): IncidentResponse =
        send("POST", "/incidents", apiJson.encodeToString(body))

    suspend fun listIncidents(): List<IncidentResponse> = get("/incidents")

    suspend fun getIncident(incidentId: String): IncidentResponse = get("/incidents/$incidentId")

    suspend fun claimIncident(incidentId: String): IncidentResponse =
        send("POST", "/incidents/$incidentId/claim")

    suspend fun decideItem(incidentId: String, itemId: String, body: DecisionRequest): ChecklistItemResponse =
        send("PATCH", "/incidents/$incidentId/checklist/$itemId", apiJson.encodeToString(body))

    // ---------- Part 3 ----------

    /** Works without login. */
    suspend fun nearbyHospitals(place: Place): List<HospitalResponse> =
        publicCall("GET", "/hospitals/nearby?lat=${place.lat}&lon=${place.lon}")

    suspend fun getEtaMinutes(origins: List<Origin>, destination: Place): List<EtaResponse> =
        send("POST", "/routing/eta", apiJson.encodeToString(EtaRequest(origins, destination)))

    // ---------- Part 4 ----------

    suspend fun updateStatus(incidentId: String, status: IncidentStatus): IncidentResponse =
        send("PATCH", "/incidents/$incidentId/status", apiJson.encodeToString(StatusRequest(status)))

    suspend fun updateLocation(place: Place): AmbulanceResponse =
        send("POST", "/ambulances/me/location", apiJson.encodeToString(place))

    // ---------- Part 5 ----------

    suspend fun findMatches(incidentId: String): List<MatchResponse> =
        send("POST", "/incidents/$incidentId/matches")

    suspend fun listAmbulances(): List<AmbulanceResponse> = get("/ambulances")

    suspend fun sendOffer(incidentId: String, ambulanceId: String): OfferResponse =
        send("POST", "/incidents/$incidentId/offers", apiJson.encodeToString(OfferRequest(ambulanceId)))

    suspend fun myOffers(): List<OfferResponse> = get("/offers")

    suspend fun respondToOffer(offerId: String, accept: Boolean): OfferResponse =
        send("POST", "/offers/$offerId/respond", apiJson.encodeToString(OfferReply(accept)))

    suspend fun getAlerts(): List<AlertResponse> = get("/dispatcher/alerts")

    // ---------- How requests work ----------

    /**
     * Gives new tokens after the server refused [usedAccessToken]. Null means: sign in again.
     * When many requests fail together, only the first one asks the server.
     */
    internal suspend fun refreshSession(usedAccessToken: String): TokenResponse? =
        // NonCancellable: if the user leaves the screen now, the new token must still be saved.
        withContext(NonCancellable) {
            refreshLock.withLock {
                val current = sessionStore.current() ?: return@withLock null
                if (current.accessToken != usedAccessToken) return@withLock current
                try {
                    val body = apiJson.encodeToString(RefreshRequest(current.refreshToken))
                    val text = call(refreshClient, "POST", "/auth/refresh", body, accessToken = null)
                    decode<TokenResponse>(text).also { sessionStore.save(it) }
                } catch (e: ApiException) {
                    if (e.status != 401) throw e
                    sessionStore.clear()
                    null
                }
            }
        }

    private suspend inline fun <reified T> get(path: String): T = decode(signedInText("GET", path) { null })

    private suspend inline fun <reified T> send(method: String, path: String, body: String = ""): T =
        decode(signedInText(method, path) { body })

    private suspend inline fun <reified T> publicCall(method: String, path: String, body: String? = null): T =
        decode(call(client, method, path, body, accessToken = null))

    /** If the server answers 401, gets a new token once and tries again. */
    private suspend fun signedInText(
        method: String,
        path: String,
        body: (TokenResponse) -> String?,
    ): String {
        val session = sessionStore.current() ?: throw signInAgain()
        try {
            return call(client, method, path, body(session), session.accessToken)
        } catch (e: ApiException) {
            if (e.status != 401) throw e
        }
        val renewed = refreshSession(session.accessToken) ?: throw signInAgain()
        return call(client, method, path, body(renewed), renewed.accessToken)
    }

    private fun signInAgain() = ApiException(401, "Please sign in again")

    private suspend fun call(
        client: OkHttpClient,
        method: String,
        path: String,
        body: String?,
        accessToken: String?,
    ): String {
        val url = (baseUrl.trimEnd('/') + path).toHttpUrl()
        val request = Request.Builder().url(url).method(method, body?.toRequestBody(JSON_TYPE))
        if (accessToken != null) request.header("Authorization", "Bearer $accessToken")
        return client.newCall(request.build()).answer()
    }

    private suspend fun Call.answer(): String = suspendCancellableCoroutine { waiting ->
        waiting.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = waiting.resumeWithException(e)

            override fun onResponse(call: Call, response: Response) {
                try {
                    val text = response.use { it.body?.string().orEmpty() }
                    if (response.isSuccessful) {
                        waiting.resume(text)
                    } else {
                        waiting.resumeWithException(ApiException(response.code, readDetail(text)))
                    }
                } catch (e: IOException) {
                    waiting.resumeWithException(e)
                }
            }
        })
    }

    /** The server sends {"detail": "text"}, or a list with one "msg" for each wrong field. */
    private fun readDetail(text: String): String = try {
        when (val detail = apiJson.parseToJsonElement(text).jsonObject["detail"]) {
            is JsonPrimitive -> detail.content
            is JsonArray -> detail.joinToString("\n") {
                (it.jsonObject["msg"] as? JsonPrimitive)?.content.orEmpty()
            }
            else -> SERVER_ERROR
        }
    } catch (_: IllegalArgumentException) { // not JSON
        SERVER_ERROR
    }

    /** A Wi-Fi sign-in page can answer instead of our server. That counts as no internet. */
    private inline fun <reified T> decode(text: String): T = try {
        apiJson.decodeFromString<T>(text)
    } catch (e: SerializationException) {
        throw IOException("The answer did not come from the FirstRight server", e)
    }

    private companion object {
        val JSON_TYPE = "application/json".toMediaType()
        const val SERVER_ERROR = "Server error"
    }
}
