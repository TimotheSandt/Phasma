package com.phasma.launcher.widgets.official.f1live

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import com.phasma.launcher.core.security.SecretStore
import java.net.URLDecoder
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/**
 * F1 TV subscription token (T-95, Q-46): a JWT given by formula1.com to a signed-in subscriber,
 * sent as `Authorization: Bearer` to the live timing feed. Only its claims are read here (the
 * feed checks the signature).
 */
data class F1TvToken(
    val value: String,
    /** Expiry, epoch seconds. */
    val expiresAt: Long,
    /** `active`, `inactive`… when the token says it. */
    val status: String?,
    /** Subscribed product (`F1 TV Access Annual`…), when given. */
    val product: String?,
) {
    fun isValid(nowSeconds: Long): Boolean = expiresAt - EXPIRY_MARGIN_S > nowSeconds

    companion object {
        const val EXPIRY_MARGIN_S = 300L
    }
}

/**
 * Finds the subscription token in what the formula1.com sign-in leaves (T-95). Pure, tested on the
 * JVM. Three shapes are understood, because F1 changes them:
 * - the `login-session` cookie: URL-encoded JSON `{"data":{"subscriptionToken":"<jwt>"}}`;
 * - an OAuth access token (JWT) whose claims carry `subscriptionToken`;
 * - the subscription JWT itself (claims with `SubscriptionStatus` or `SubscribedProduct`).
 */
object F1TvTokens {

    private val JWT = Regex("""eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]*""")

    /** Claims of [jwt] (payload decoded without checking the signature), or null if it is not a JWT. */
    fun claims(jwt: String): JsonObject? {
        val parts = jwt.trim().split('.')
        if (parts.size != 3) return null
        return try {
            val json = String(Base64.getUrlDecoder().decode(parts[1].padEnd((parts[1].length + 3) / 4 * 4, '=')), Charsets.UTF_8)
            JsonParser.parseString(json).takeIf(JsonElement::isJsonObject)?.asJsonObject
        } catch (e: IllegalArgumentException) {
            null
        } catch (e: JsonParseException) {
            null
        }
    }

    /** The token if [jwt] is a subscription token with an expiry, else null. */
    fun asSubscription(jwt: String): F1TvToken? {
        val c = claims(jwt) ?: return null
        val exp = c.get("exp")?.takeIf { it.isJsonPrimitive }?.asLong ?: return null
        val status = c.stringIgnoringCase("SubscriptionStatus")
        val product = c.stringIgnoringCase("SubscribedProduct")
        if (status == null && product == null && !c.hasIgnoringCase("SubscriberId")) return null
        return F1TvToken(jwt.trim(), exp, status, product)
    }

    /** Subscription token found in [text] (cookie header, cookie value, storage dump, pasted text). */
    fun find(text: String): F1TvToken? {
        val decoded = try {
            URLDecoder.decode(text, "UTF-8")
        } catch (e: IllegalArgumentException) {
            text
        }
        for (candidate in sequenceOf(text, decoded).flatMap { JWT.findAll(it).map { m -> m.value } }.distinct()) {
            asSubscription(candidate)?.let { return it }
            // OAuth access token carrying the subscription token as a claim.
            claims(candidate)?.stringIgnoringCase("subscriptionToken")?.let { inner -> asSubscription(inner)?.let { return it } }
        }
        return null
    }

    private fun JsonObject.stringIgnoringCase(key: String): String? =
        entrySet().firstOrNull { it.key.equals(key, ignoreCase = true) }?.value?.takeIf { it.isJsonPrimitive }?.asString

    private fun JsonObject.hasIgnoringCase(key: String): Boolean = entrySet().any { it.key.equals(key, ignoreCase = true) }
}

/** The F1 TV token kept encrypted on the phone (T-95): never logged, removed by « Se déconnecter ». */
@Singleton
class F1TvTokenStore @Inject constructor(private val secrets: SecretStore) {

    /** Stored token, or null (none, unreadable). Disk and Keystore: call off the main thread. */
    fun load(): F1TvToken? = secrets.get(KEY)?.let(F1TvTokens::asSubscription)

    fun save(token: F1TvToken) = secrets.set(KEY, token.value)

    fun clear() = secrets.remove(KEY)

    private companion object {
        const val KEY = "f1tv.subscription_token"
    }
}
