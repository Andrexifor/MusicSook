package com.andrexifor.musicsook.data.spotify

import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * OAuth 2.0 Authorization Code + PKCE (ADR-002): la app no guarda ningún secreto,
 * solo el Client ID público. https://developer.spotify.com/documentation/web-api/tutorials/code-pkce-flow
 */
object SpotifyAuth {
    const val REDIRECT_URI = "musicsook://callback"
    const val AUTHORIZE_URL = "https://accounts.spotify.com/authorize"
    const val TOKEN_URL = "https://accounts.spotify.com/api/token"

    /** Solo lectura: playlists propias/colaborativas y "Canciones que te gustan". */
    val SCOPES = listOf("playlist-read-private", "playlist-read-collaborative", "user-library-read")

    private const val VERIFIER_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"
    private val random = SecureRandom()

    fun randomString(length: Int): String =
        buildString(length) { repeat(length) { append(VERIFIER_CHARS[random.nextInt(VERIFIER_CHARS.length)]) } }

    fun newVerifier(): String = randomString(64)

    fun challenge(verifier: String): String =
        base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

    fun authorizeUrl(clientId: String, challenge: String, state: String): String {
        val params = linkedMapOf(
            "client_id" to clientId,
            "response_type" to "code",
            "redirect_uri" to REDIRECT_URI,
            "code_challenge_method" to "S256",
            "code_challenge" to challenge,
            "state" to state,
            "scope" to SCOPES.joinToString(" "),
        )
        return AUTHORIZE_URL + "?" + params.entries.joinToString("&") { (k, v) -> "$k=${encode(v)}" }
    }

    fun encode(v: String): String = URLEncoder.encode(v, "UTF-8").replace("+", "%20")

    /** Base64 URL-safe sin relleno (RFC 4648 §5); android.util.Base64 no existe en tests JVM. */
    fun base64Url(bytes: ByteArray): String {
        val table = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        val sb = StringBuilder()
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val b1 = if (i + 1 < bytes.size) bytes[i + 1].toInt() and 0xFF else -1
            val b2 = if (i + 2 < bytes.size) bytes[i + 2].toInt() and 0xFF else -1
            sb.append(table[b0 shr 2])
            sb.append(table[((b0 and 0x03) shl 4) or (if (b1 >= 0) b1 shr 4 else 0)])
            if (b1 >= 0) sb.append(table[((b1 and 0x0F) shl 2) or (if (b2 >= 0) b2 shr 6 else 0)])
            if (b2 >= 0) sb.append(table[b2 and 0x3F])
            i += 3
        }
        return sb.toString()
    }
}
