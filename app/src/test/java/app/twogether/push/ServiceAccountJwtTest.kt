package app.twogether.push

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

class ServiceAccountJwtTest {
    private val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()

    private fun pem(): String {
        val body = Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(keyPair.private.encoded)
        return "-----BEGIN PRIVATE KEY-----\n$body\n-----END PRIVATE KEY-----\n"
    }

    @Test
    fun parsesPemFromServiceAccountJson() {
        assertEquals(keyPair.private, ServiceAccountJwt.parsePrivateKey(pem()))
    }

    @Test
    fun jwtHasRightClaimsAndAValidSignature() {
        val jwt = ServiceAccountJwt.create(
            clientEmail = "push@demo.iam.gserviceaccount.com",
            tokenUri = "https://oauth2.googleapis.com/token",
            privateKey = ServiceAccountJwt.parsePrivateKey(pem()),
            nowSeconds = 1_000,
        )
        val (header, claims, signature) = jwt.split(".")
        val decode = { s: String -> String(Base64.getUrlDecoder().decode(s)) }

        assertEquals("""{"alg":"RS256","typ":"JWT"}""", decode(header))
        val c = decode(claims)
        assertTrue(c, c.contains(""""iss":"push@demo.iam.gserviceaccount.com""""))
        assertTrue(c, c.contains(""""scope":"https://www.googleapis.com/auth/firebase.messaging""""))
        assertTrue(c, c.contains(""""aud":"https://oauth2.googleapis.com/token""""))
        assertTrue(c, c.contains(""""iat":1000,"exp":4600"""))

        val ok = Signature.getInstance("SHA256withRSA").run {
            initVerify(keyPair.public)
            update("$header.$claims".toByteArray())
            verify(Base64.getUrlDecoder().decode(signature))
        }
        assertTrue("signature must verify with the matching public key", ok)
    }
}
