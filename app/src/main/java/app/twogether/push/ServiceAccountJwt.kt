package app.twogether.push

import java.security.KeyFactory
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64

/**
 * How a service account proves who it is to Google, without any Google library:
 * a JWT ("JSON Web Token") signed with the account's RSA private key (standard
 * RS256 signing from Java's built-in crypto). Google's token server checks the
 * signature and hands back a short-lived access token for FCM.
 *
 * No Android code here, so it's unit-tested on the computer (ServiceAccountJwtTest).
 */
object ServiceAccountJwt {
    const val FCM_SCOPE = "https://www.googleapis.com/auth/firebase.messaging"

    /** Reads the "-----BEGIN PRIVATE KEY-----" text from the service account JSON. */
    fun parsePrivateKey(pem: String): PrivateKey {
        val base64 = pem
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replace("\\s".toRegex(), "")
        val der = Base64.getDecoder().decode(base64)
        return KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(der))
    }

    /** A signed assertion asking for [scope], valid for one hour from [nowSeconds]. */
    fun create(
        clientEmail: String,
        tokenUri: String,
        privateKey: PrivateKey,
        nowSeconds: Long,
        scope: String = FCM_SCOPE,
    ): String {
        val header = """{"alg":"RS256","typ":"JWT"}"""
        val claims = """{"iss":${json(clientEmail)},"scope":${json(scope)},""" +
            """"aud":${json(tokenUri)},"iat":$nowSeconds,"exp":${nowSeconds + 3600}}"""
        val signingInput = "${b64(header.toByteArray())}.${b64(claims.toByteArray())}"
        val signature = Signature.getInstance("SHA256withRSA").run {
            initSign(privateKey)
            update(signingInput.toByteArray())
            sign()
        }
        return "$signingInput.${b64(signature)}"
    }

    private fun b64(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    /** A JSON string literal (emails and URLs never contain quotes, but be safe). */
    private fun json(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}
