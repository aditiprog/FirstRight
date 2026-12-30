// Remembers who is signed in, and the home position used by the Home switch.
package com.nexaid.firstright.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nexaid.firstright.data.network.Place
import com.nexaid.firstright.data.network.Role
import com.nexaid.firstright.data.network.TokenResponse
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.sessionData: DataStore<Preferences> by preferencesDataStore(name = "session")

class SessionStore(context: Context) {
    private val data = context.applicationContext.sessionData

    /** The signed-in user's tokens and role, or null. */
    val session: Flow<TokenResponse?> = data.data.map { saved ->
        val accessToken = saved[ACCESS_TOKEN]
        val refreshToken = saved[REFRESH_TOKEN]
        val role = Role.entries.find { it.name == saved[ROLE] }
        if (accessToken != null && refreshToken != null && role != null) {
            TokenResponse(accessToken, refreshToken, role)
        } else {
            null
        }
    }.distinctUntilChanged()

    /** The saved home position, or null if the family has not saved one yet. */
    val homePlace: Flow<Place?> = data.data.map { saved ->
        val lat = saved[HOME_LAT]
        val lon = saved[HOME_LON]
        if (lat != null && lon != null) Place(lat, lon) else null
    }.distinctUntilChanged()

    suspend fun current(): TokenResponse? = session.first()

    suspend fun save(tokens: TokenResponse) {
        data.edit {
            it[ACCESS_TOKEN] = tokens.accessToken
            it[REFRESH_TOKEN] = tokens.refreshToken
            it[ROLE] = tokens.role.name
        }
    }

    suspend fun saveHomePlace(place: Place) {
        data.edit {
            it[HOME_LAT] = place.lat
            it[HOME_LON] = place.lon
        }
    }

    /** Also forgets the home position, so the next user never sends an ambulance to the wrong home. */
    suspend fun clear() {
        data.edit { it.clear() }
    }

    private companion object {
        val ACCESS_TOKEN = stringPreferencesKey("access_token")
        val REFRESH_TOKEN = stringPreferencesKey("refresh_token")
        val ROLE = stringPreferencesKey("role")
        val HOME_LAT = doublePreferencesKey("home_lat")
        val HOME_LON = doublePreferencesKey("home_lon")
    }
}
