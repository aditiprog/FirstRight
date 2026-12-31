// SHARED. Listens for live updates. Tell the team before you change it.
package com.nexaid.firstright.data.network

import com.nexaid.firstright.BuildConfig
import com.nexaid.firstright.data.local.SessionStore
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.serialization.SerializationException
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * A message says only that something changed. Load the data again through ApiService.
 *
 * Collect events() while a screen is open. The connection opens with the first screen and closes
 * a few seconds after the last one. It connects again by itself.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LiveSocket(
    private val sessionStore: SessionStore,
    private val api: ApiService,
    private val baseUrl: String = BuildConfig.BASE_URL,
    client: OkHttpClient = OkHttpClient(),
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    // The ping notices a lost connection that nobody closed.
    private val client = client.newBuilder().pingInterval(20, TimeUnit.SECONDS).build()

    private val shared: SharedFlow<LiveEvent> = sessionStore.session
        .map { it != null }
        .distinctUntilChanged()
        .flatMapLatest { signedIn -> if (signedIn) stayConnected() else emptyFlow() }
        .shareIn(scope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000))

    /** Gives CONNECTED after each connection, so that a screen loads what it missed. */
    fun events(): Flow<LiveEvent> = shared

    private fun stayConnected(): Flow<LiveEvent> = flow {
        var waitMs = FIRST_WAIT_MS
        while (true) {
            val token = sessionStore.current()?.accessToken ?: return@flow
            try {
                connectOnce(token).collect {
                    waitMs = FIRST_WAIT_MS
                    emit(it)
                }
            } catch (_: TokenRefused) {
                try {
                    api.refreshSession(token)
                } catch (_: IOException) { // no internet. Try again after the wait
                } catch (_: ApiException) {
                }
            } catch (_: IOException) {
            }
            delay(waitMs)
            waitMs = (waitMs * 2).coerceAtMost(LONGEST_WAIT_MS)
        }
    }

    private fun connectOnce(accessToken: String): Flow<LiveEvent> = callbackFlow {
        val request = Request.Builder()
            .url(baseUrl.trimEnd('/') + "/ws")
            .header("Authorization", "Bearer $accessToken")
            .build()
        val socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                trySend(LiveEvent(CONNECTED))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    trySend(apiJson.decodeFromString<LiveEvent>(text))
                } catch (_: SerializationException) { // not a message that this app knows
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(NORMAL_CLOSE, null)
                close(if (code == TOKEN_ENDED) TokenRefused() else null)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val refused = response?.code == 401 || response?.code == 403
                close(if (refused) TokenRefused() else IOException("Live updates stopped", t))
            }
        })
        awaitClose { socket.cancel() }
    }.buffer(Channel.UNLIMITED)

    private class TokenRefused : Exception()

    companion object {
        const val CONNECTED = "CONNECTED"
        private const val TOKEN_ENDED = 4401 // same number as in websocket.py
        private const val NORMAL_CLOSE = 1000
        private const val FIRST_WAIT_MS = 1_000L
        private const val LONGEST_WAIT_MS = 30_000L
    }
}
