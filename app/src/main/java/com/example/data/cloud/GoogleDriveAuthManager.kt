package com.example.data.cloud

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class DriveAuthResult(
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val resolutionIntent: PendingIntent? = null,
    val email: String? = null,
    val displayName: String? = null,
    val errorMessage: String? = null
)

object GoogleDriveAuthManager {

    const val OAUTH_REDIRECT_SCHEME = "com.aistudio.liquidfiles.qplxrz"
    const val OAUTH_REDIRECT_PATH = "/oauth2redirect"
    const val OAUTH_REDIRECT_URI = "$OAUTH_REDIRECT_SCHEME:$OAUTH_REDIRECT_PATH"

    private const val AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth"
    private const val TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token"

    private const val SCOPE_DRIVE_READONLY = "https://www.googleapis.com/auth/drive.readonly"
    private const val SCOPE_DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"
    private const val BROWSER_SCOPES = "$SCOPE_DRIVE_READONLY $SCOPE_DRIVE_FILE email profile"

    private val driveScopes = listOf(
        Scope(SCOPE_DRIVE_READONLY),
        Scope(SCOPE_DRIVE_FILE)
    )

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Checks if an incoming Intent URI is the Google OAuth redirect callback.
     */
    fun isOAuthRedirectIntent(intent: Intent?): Boolean {
        val uri = intent?.data ?: return false
        return intent.action == Intent.ACTION_VIEW &&
            uri.scheme.equals(OAUTH_REDIRECT_SCHEME, ignoreCase = true) &&
            uri.path == OAUTH_REDIRECT_PATH
    }

    /**
     * Builds the browser intent that opens Google's real OAuth 2.0 consent / permission page
     * using Authorization Code + PKCE (S256).
     */
    fun buildBrowserOAuthIntent(context: Context, clientId: String): Intent? {
        val trimmedId = clientId.trim()
        if (trimmedId.isEmpty()) return null

        val secureStore = SecureTokenStore(context)
        val verifierBytes = ByteArray(48).also { SecureRandom().nextBytes(it) }
        val codeVerifier = Base64.encodeToString(
            verifierBytes,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        val challengeDigest = MessageDigest.getInstance("SHA-256")
            .digest(codeVerifier.toByteArray(Charsets.US_ASCII))
        val codeChallenge = Base64.encodeToString(
            challengeDigest,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        val stateBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val state = stateBytes.joinToString("") { "%02x".format(it) }

        secureStore.savePendingOAuthPkce(state = state, codeVerifier = codeVerifier, clientId = trimmedId)

        val authUri = Uri.parse(AUTH_ENDPOINT).buildUpon()
            .appendQueryParameter("client_id", trimmedId)
            .appendQueryParameter("redirect_uri", OAUTH_REDIRECT_URI)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", BROWSER_SCOPES)
            .appendQueryParameter("code_challenge", codeChallenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("access_type", "offline")
            .appendQueryParameter("prompt", "consent select_account")
            .appendQueryParameter("state", state)
            .build()

        return Intent(Intent.ACTION_VIEW, authUri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
    }

    /**
     * Handles the OAuth redirect URI returned from Google's permission page, validates CSRF state,
     * and exchanges the authorization code + PKCE verifier for a real access token (+ refresh token).
     */
    suspend fun handleOAuthRedirectUri(context: Context, uri: Uri): DriveAuthResult =
        withContext(Dispatchers.IO) {
            val secureStore = SecureTokenStore(context)
            val err = uri.getQueryParameter("error")
            if (!err.isNullOrBlank()) {
                val desc = uri.getQueryParameter("error_description")
                secureStore.clearPendingOAuthPkce()
                return@withContext DriveAuthResult(
                    errorMessage = desc?.takeIf { it.isNotBlank() } ?: "Google sign-in denied: $err"
                )
            }

            val code = uri.getQueryParameter("code")
            val returnedState = uri.getQueryParameter("state")
            val pending = secureStore.consumePendingOAuthPkce()
                ?: return@withContext DriveAuthResult(
                    errorMessage = "OAuth session expired. Please try signing in again."
                )
            val (expectedState, codeVerifier, clientId) = pending

            if (code.isNullOrBlank() || returnedState.isNullOrBlank() || returnedState != expectedState) {
                return@withContext DriveAuthResult(
                    errorMessage = "Invalid OAuth state response. Please try again."
                )
            }

            val formBuilder = FormBody.Builder()
                .add("code", code)
                .add("client_id", clientId)
                .add("code_verifier", codeVerifier)
                .add("redirect_uri", OAUTH_REDIRECT_URI)
                .add("grant_type", "authorization_code")

            secureStore.getClientSecret()?.takeIf { it.isNotBlank() }?.let { secret ->
                formBuilder.add("client_secret", secret)
            }

            val request = Request.Builder()
                .url(TOKEN_ENDPOINT)
                .post(formBuilder.build())
                .build()

            runCatching {
                httpClient.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val parsedErr = runCatching {
                            val obj = JSONObject(bodyStr)
                            obj.optString("error_description").ifBlank { obj.optString("error") }
                        }.getOrDefault("")
                        return@withContext DriveAuthResult(
                            errorMessage = parsedErr.ifBlank { "Token exchange failed (HTTP ${response.code})." }
                        )
                    }
                    val json = JSONObject(bodyStr)
                    val accessToken = json.optString("access_token")
                    val refreshToken = json.optString("refresh_token").takeIf { it.isNotBlank() }
                    if (accessToken.isBlank()) {
                        return@withContext DriveAuthResult(errorMessage = "Google did not return an access token.")
                    }
                    if (refreshToken != null) {
                        secureStore.saveRefreshToken(refreshToken)
                    }
                    DriveAuthResult(accessToken = accessToken, refreshToken = refreshToken)
                }
            }.getOrElse { ex ->
                DriveAuthResult(errorMessage = ex.localizedMessage ?: "Network error during Google sign-in.")
            }
        }

    /**
     * Silently refreshes the Google Drive access token using the encrypted refresh token.
     */
    suspend fun refreshAccessToken(context: Context, clientId: String): DriveAuthResult =
        withContext(Dispatchers.IO) {
            val secureStore = SecureTokenStore(context)
            val refreshToken = secureStore.getRefreshToken()
            val trimmedId = clientId.trim()
            if (refreshToken.isNullOrBlank() || trimmedId.isEmpty()) {
                return@withContext DriveAuthResult(errorMessage = "Sign in to Google Drive again.")
            }
            val formBuilder = FormBody.Builder()
                .add("refresh_token", refreshToken)
                .add("client_id", trimmedId)
                .add("grant_type", "refresh_token")

            secureStore.getClientSecret()?.takeIf { it.isNotBlank() }?.let { secret ->
                formBuilder.add("client_secret", secret)
            }

            val request = Request.Builder()
                .url(TOKEN_ENDPOINT)
                .post(formBuilder.build())
                .build()

            runCatching {
                httpClient.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        if (response.code == 400 || response.code == 401) {
                            secureStore.saveRefreshToken(null)
                        }
                        return@withContext DriveAuthResult(errorMessage = "Session expired. Please authorize again.")
                    }
                    val json = JSONObject(bodyStr)
                    val accessToken = json.optString("access_token")
                    if (accessToken.isBlank()) {
                        return@withContext DriveAuthResult(errorMessage = "Could not refresh Drive token.")
                    }
                    DriveAuthResult(accessToken = accessToken, refreshToken = refreshToken)
                }
            }.getOrElse { ex ->
                DriveAuthResult(errorMessage = ex.localizedMessage ?: "Network error refreshing token.")
            }
        }

    // --- Play Services Native AuthorizationClient (One-Tap Android Consent Sheet) ---

    fun buildAuthorizationRequest(): AuthorizationRequest {
        return AuthorizationRequest.builder()
            .setRequestedScopes(driveScopes)
            .build()
    }

    suspend fun authorizeDrive(context: Context): DriveAuthResult =
        suspendCancellableCoroutine { cont ->
            val client = Identity.getAuthorizationClient(context)
            client.authorize(buildAuthorizationRequest())
                .addOnSuccessListener { result ->
                    if (!cont.isActive) return@addOnSuccessListener
                    if (result.hasResolution()) {
                        cont.resume(DriveAuthResult(resolutionIntent = result.pendingIntent))
                    } else {
                        val token = result.accessToken
                        if (!token.isNullOrBlank()) {
                            cont.resume(DriveAuthResult(accessToken = token))
                        } else {
                            cont.resume(DriveAuthResult(errorMessage = "Authorization succeeded but no Drive access token was returned."))
                        }
                    }
                }
                .addOnFailureListener { err ->
                    if (!cont.isActive) return@addOnFailureListener
                    val msg = err.localizedMessage.orEmpty()
                    val friendly = if (msg.contains("10:") || msg.contains("DEVELOPER_ERROR", ignoreCase = true)) {
                        "Quick Android Auth requires this APK's SHA-1 fingerprint registered in Google Cloud Console. Use \"Sign in with Google (Permission Page)\" with your OAuth Client ID instead."
                    } else {
                        msg.ifBlank { "Google Drive authorization failed. Verify OAuth setup in Settings." }
                    }
                    cont.resume(DriveAuthResult(errorMessage = friendly))
                }
        }

    fun parseAuthorizationActivityResult(context: Context, intent: Intent?): DriveAuthResult {
        if (intent == null) return DriveAuthResult(errorMessage = "Google sign-in was cancelled.")
        return runCatching {
            val result: AuthorizationResult = Identity.getAuthorizationClient(context)
                .getAuthorizationResultFromIntent(intent)
            val token = result.accessToken
            if (!token.isNullOrBlank()) {
                DriveAuthResult(accessToken = token)
            } else {
                DriveAuthResult(errorMessage = "No access token returned by Google.")
            }
        }.getOrElse { err ->
            DriveAuthResult(errorMessage = err.localizedMessage ?: "Failed to complete Google Drive authorization.")
        }
    }

    @Suppress("DEPRECATION")
    fun getAppSha1Fingerprint(context: Context): String {
        return runCatching {
            val pm = context.packageManager
            val certBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                val sigs = info.signingInfo?.apkContentsSigners
                sigs?.firstOrNull()?.toByteArray()
            } else {
                val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
                info.signatures?.firstOrNull()?.toByteArray()
            } ?: return@runCatching "Unavailable"
            val digest = MessageDigest.getInstance("SHA-1").digest(certBytes)
            digest.joinToString(":") { String.format(Locale.US, "%02X", it) }
        }.getOrDefault("Unavailable")
    }

    suspend fun clearSignInState(context: Context) {
        SecureTokenStore(context).clearTokens()
        runCatching {
            CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
        }
    }
}
