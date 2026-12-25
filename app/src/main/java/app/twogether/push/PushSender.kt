package app.twogether.push

import android.util.Base64
import app.twogether.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.PrivateKey

/**
 * Sends the "new photo" signal to her phone through Firebase Cloud Messaging.
 *
 * Normally only a server may send pushes. To stay on the free plan without one,
 * the app carries a service account whose ONLY permission should be "send FCM
 * messages" (step 6 of SETUP.md). If someone pulled that key out of the APK,
 * they could send pushes, with any text, to phones whose push address they
 * know, but not read the database or photos. Never use the "firebase-adminsdk"
 * key here: that one has full access to the Firebase project.
 *
 * The message itself is just {"type":"new_photo"}: no image, no text, no names.
 */
object PushSender {
    private class Account(val clientEmail: String, val tokenUri: String, val projectId: String, val key: PrivateKey)

    private val account: Account? by lazy {
        runCatching {
            if (BuildConfig.FCM_SENDER_KEY.isEmpty()) return@runCatching null
            val json = JSONObject(String(Base64.decode(BuildConfig.FCM_SENDER_KEY, Base64.DEFAULT)))
            Account(
                clientEmail = json.getString("client_email"),
                tokenUri = json.optString("token_uri", "https://oauth2.googleapis.com/token"),
                projectId = json.getString("project_id"),
                key = ServiceAccountJwt.parsePrivateKey(json.getString("private_key")),
            )
        }.getOrNull()
    }

    /** False if the app was built without fcm-sender.json (then only the 15-min sync runs). */
    val isConfigured: Boolean get() = account != null

    private val tokenLock = Mutex()
    private var accessToken: String? = null
    private var accessTokenExpiresAt = 0L

    /** Ping the phone with this FCM [deviceToken]. Throws on failure; callers ignore it. */
    suspend fun sendNewPhotoSignal(deviceToken: String) {
        val acc = account ?: return
        val message = JSONObject().put(
            "message",
            JSONObject()
                .put("token", deviceToken)
                .put("data", JSONObject().put("type", "new_photo"))
                .put(
                    "android",
                    JSONObject()
                        .put("priority", "HIGH") // wake the phone now, even in Doze
                        .put("ttl", "3600s") // not delivered within an hour? drop it (the 15-min sync covers it)
                        .put("collapse_key", "new_photo"), // several waiting pings = one
                ),
        )
        val token = accessToken(acc)
        withContext(Dispatchers.IO) {
            post(
                url = "https://fcm.googleapis.com/v1/projects/${acc.projectId}/messages:send",
                contentType = "application/json; charset=utf-8",
                body = message.toString(),
                bearer = token,
            )
        }
    }

    /** A Google access token for FCM, reused until a minute before it expires (they last 1 hour). */
    private suspend fun accessToken(acc: Account): String = tokenLock.withLock {
        val now = System.currentTimeMillis()
        accessToken?.takeIf { now < accessTokenExpiresAt - 60_000 }?.let { return it }

        val jwt = ServiceAccountJwt.create(acc.clientEmail, acc.tokenUri, acc.key, nowSeconds = now / 1000)
        val response = withContext(Dispatchers.IO) {
            post(
                url = acc.tokenUri,
                contentType = "application/x-www-form-urlencoded",
                body = "grant_type=" + URLEncoder.encode("urn:ietf:params:oauth:grant-type:jwt-bearer", "UTF-8") +
                    "&assertion=" + URLEncoder.encode(jwt, "UTF-8"),
                bearer = null,
            )
        }
        val json = JSONObject(response)
        val token = json.getString("access_token")
        accessToken = token
        accessTokenExpiresAt = now + json.optLong("expires_in", 3600) * 1000
        token
    }

    private fun post(url: String, contentType: String, body: String, bearer: String?): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Content-Type", contentType)
            bearer?.let { setRequestProperty("Authorization", "Bearer $it") }
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray()) }
            val code = connection.responseCode
            val text = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IOException("HTTP $code from ${URL(url).host}: ${text.take(300)}")
            return text
        } finally {
            connection.disconnect()
        }
    }
}
