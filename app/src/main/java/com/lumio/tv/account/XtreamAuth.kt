package com.lumio.tv.account

import com.lumio.tv.xtream.XtreamHttp
import org.json.JSONException
import org.json.JSONObject

sealed interface AuthResult {
    data class Success(val account: XtreamAccount) : AuthResult
    data object Refused : AuthResult
    data object Unreachable : AuthResult
    data object InvalidServer : AuthResult
    data class Inactive(val status: String) : AuthResult
    /** httpCode : code HTTP reçu, si c'est lui qui pose problème. */
    data class BadResponse(val httpCode: Int? = null) : AuthResult
}

/**
 * Vérification d'un compte Xtream via `player_api.php`.
 */
object XtreamAuth {

    private const val MAX_BODY_CHARS = 256 * 1024

    /** « monserveur.com:8080/ » → « http://monserveur.com:8080 ». */
    fun normalizeServer(input: String): String {
        var s = input.trim().trimEnd('/')
        if (s.endsWith("/player_api.php")) s = s.removeSuffix("/player_api.php")
        if (!s.startsWith("http://", ignoreCase = true) && !s.startsWith("https://", ignoreCase = true)) {
            s = "http://$s"
        }
        return s
    }

    suspend fun check(serverInput: String, username: String, password: String): AuthResult {
        val server = normalizeServer(serverInput)
        val url = XtreamHttp.playerApiUrl(server, username, password)
        return when (val response = XtreamHttp.get(url, MAX_BODY_CHARS)) {
            is XtreamHttp.Response.Ok -> parse(response.body, server, username, password)
            is XtreamHttp.Response.HttpError ->
                if (response.code == 401 || response.code == 403) AuthResult.Refused
                else refusalOrBadResponse(response.code, response.body)
            XtreamHttp.Response.Unreachable -> AuthResult.Unreachable
            XtreamHttp.Response.InvalidUrl -> AuthResult.InvalidServer
        }
    }

    /**
     * Certains panneaux Xtream (type XUI) refusent les identifiants avec un code non standard
     * (512, 513…) et un corps vide, ou avec `user_info.auth = 0` dans le corps d'erreur.
     * Les vraies erreurs HTTP (404, 500 à 511) restent des réponses inattendues.
     */
    private fun refusalOrBadResponse(code: Int, body: String): AuthResult {
        val authZero = try {
            JSONObject(body).optJSONObject("user_info")?.optString("auth") == "0"
        } catch (e: JSONException) {
            false
        }
        if (authZero) return AuthResult.Refused
        val standardError = code == 404 || code in 500..511
        if (body.isBlank() && !standardError) return AuthResult.Refused
        return AuthResult.BadResponse(code)
    }

    private fun parse(body: String, server: String, username: String, password: String): AuthResult {
        // Beaucoup de serveurs Xtream répondent un corps vide aux mauvais identifiants.
        if (body.isBlank()) return AuthResult.Refused
        val userInfo = try {
            JSONObject(body).optJSONObject("user_info")
        } catch (e: JSONException) {
            return AuthResult.BadResponse()
        } ?: return AuthResult.BadResponse()

        if (userInfo.optString("auth") != "1") return AuthResult.Refused

        val status = userInfo.optString("status")
        if (status.isNotEmpty() && !status.equals("Active", ignoreCase = true)) {
            return AuthResult.Inactive(status)
        }

        val expiresAt = userInfo.optString("exp_date").toLongOrNull()?.takeIf { it > 0 }
        return AuthResult.Success(XtreamAccount(server, username, password, expiresAt))
    }
}
