package studio.synapse.tokenscode

import android.app.ActivityManager
import android.content.Context
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import org.json.JSONObject

/** Device grants never enter JavaScript, the environment registry or a pairing URL. */
class TokensSessionModule : Module() {
    private var challenge: String? = null
    private var expires = 0L
    private val lock = Any()

    override fun definition() = ModuleDefinition {
        Name("TokensSession")
        AsyncFunction("request") { action: String ->
            synchronized(lock) {
                try {
                    execute(action).toString()
                } catch (status: Account.Status) {
                    JSONObject().put("status", status.code).toString()
                } catch (_: Exception) {
                    JSONObject().put("status", 503).toString()
                }
            }
        }
        // Only called after explicit confirmation to forget this phone and its local drafts.
        Function("resetPhone") {
            val context = requireNotNull(appContext.reactContext)
            (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).clearApplicationUserData()
        }
    }

    private fun execute(action: String): JSONObject {
        val account = Account(requireNotNull(appContext.reactContext))
        fun device() = account.read() ?: throw Account.Status(401)
        return when (action) {
            "account" -> Account.post("account", device())
            "start" -> {
                check(!account.prefs.contains("session"))
                val grant = Account.post("start", null)
                challenge = grant.getString("secret")
                expires = android.os.SystemClock.elapsedRealtime() + grant.getLong("ttl") * 1000
                JSONObject().put("code", grant.getString("code")).put("ttl", grant.getInt("ttl"))
            }
            "cancel" -> {
                challenge = null
                JSONObject().put("saved", account.prefs.contains("session"))
            }
            "redeem" -> {
                val secret = challenge ?: throw Account.Status(410)
                if (android.os.SystemClock.elapsedRealtime() >= expires) throw Account.Status(410)
                val response = Account.post("redeem", secret)
                if (response.optBoolean("pending")) return JSONObject().put("pending", true)
                challenge = null
                val key = response.getString("token")
                try {
                    account.save(key)
                } catch (e: Exception) {
                    runCatching { Account.post("logout", key) }
                    throw e
                }
                JSONObject().put("saved", true)
            }
            "stored" -> JSONObject().put("saved", account.prefs.contains("session"))
            "logout" -> Account.post("logout", device())
            else -> throw Account.Status(400)
        }
    }
}
