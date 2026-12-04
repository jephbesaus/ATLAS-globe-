package com.atlasglobe.app.connect

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.atlasglobe.app.data.Api
import org.json.JSONArray
import org.json.JSONObject

data class NetServer(val id: Int, val name: String, val country: String, val access: String, val speed: String, val active: Boolean, val nodes: Int)
data class NetClient(val id: Int, val name: String, val phone: String, val token: String, val expiresAt: Long, val suspended: Boolean, val linked: Boolean)
data class NetState(val name: String, val countries: List<String>, val servers: List<NetServer>, val clients: List<NetClient>)

/** Espace revendeur network : un revendeur crée ses serveurs (dans ses pays autorisés), ses clients, et leur donne des jours d'accès. */
object AcNet {
    var state by mutableStateOf<NetState?>(null); private set
    var checked by mutableStateOf(false); private set

    private fun <T> JSONArray?.mapObj(f: (JSONObject) -> T): List<T> = if (this == null) emptyList() else (0 until length()).map { f(getJSONObject(it)) }

    private fun parse(o: JSONObject): NetState = NetState(
        o.optString("name"),
        o.optJSONArray("countries").let { a -> if (a == null) emptyList() else (0 until a.length()).map { a.getString(it) } },
        o.optJSONArray("servers").mapObj { NetServer(it.getInt("id"), it.optString("name"), it.optString("country"), it.optString("access", "paid"), it.optString("speed"), it.optBoolean("active", true), it.optInt("nodes")) },
        o.optJSONArray("clients").mapObj { NetClient(it.getInt("id"), it.optString("name"), it.optString("phone"), it.optString("token"), it.optLong("expiresAt"), it.optBoolean("suspended"), it.optBoolean("linked")) }
    )

    private fun why(code: Int, error: String?): String = when {
        error == "country" -> "Ce pays n'est pas autorisé pour votre compte."
        error == "unsupported" -> "Cette configuration n'est pas utilisable. Vérifiez le lien collé."
        error == "limit" -> "Limite atteinte."
        error == "name" -> "Donnez un nom."
        error == "days" -> "Nombre de jours invalide."
        code == 429 -> "Trop de demandes. Réessayez dans quelques minutes."
        code == 403 -> "Accès refusé. Votre compte revendeur est peut-être suspendu."
        else -> "Impossible de joindre Atlas. Vérifiez votre connexion Internet."
    }

    /** Appel générique : renvoie (état mis à jour ou null, message d'erreur ou null). */
    private fun call(path: String, body: JSONObject): Pair<JSONObject?, String?> {
        val r = Api.signed("POST", "/v1/ac/net/$path", body)
        val j = r.json
        if (!r.ok) return null to why(r.code, j?.optString("error"))
        j?.optJSONObject("state")?.let { state = parse(it) }
        return (j ?: JSONObject()) to null
    }

    /** Vérifie si cet appareil est déjà un revendeur network. */
    fun load(): Boolean {
        val r = Api.signed("POST", "/v1/ac/net/state", JSONObject())
        val j = r.json
        if (r.ok && j != null) state = parse(j) else if (r.code == 403) state = null
        checked = true
        return r.ok
    }

    fun activate(token: String): String? {
        val (_, e) = call("activate", JSONObject().put("token", token.trim()))
        return when {
            e == null -> null
            else -> e
        }
    }

    /** @return (nombre de configurations utilisables, message d'erreur) */
    fun analyze(text: String): Pair<Int, String?> {
        val (j, e) = call("analyze", JSONObject().put("text", text))
        if (e != null || j == null) return 0 to (e ?: "Analyse impossible.")
        return j.optInt("supported") to null
    }

    fun addServer(country: String, name: String, access: String, speed: String, text: String): String? =
        call("server/add", JSONObject().put("country", country).put("name", name).put("access", access).put("speed", speed).put("text", text)).second

    fun editServer(id: Int, name: String, country: String, access: String, speed: String, active: Boolean): String? =
        call("server/edit", JSONObject().put("id", id).put("name", name).put("country", country).put("access", access).put("speed", speed).put("active", active)).second

    fun deleteServer(id: Int): String? = call("server/delete", JSONObject().put("id", id)).second

    /** @return (token du nouveau client, message d'erreur) */
    fun addClient(name: String, phone: String): Pair<String?, String?> {
        val (j, e) = call("client/add", JSONObject().put("name", name).put("phone", phone))
        return if (e != null || j == null) null to (e ?: "Création impossible.") else j.optString("token") to null
    }

    fun grant(id: Int, days: Int): String? = call("client/grant", JSONObject().put("id", id).put("days", days)).second
    fun suspend(id: Int, suspend: Boolean): String? = call("client/suspend", JSONObject().put("id", id).put("suspend", suspend)).second
    fun deleteClient(id: Int): String? = call("client/delete", JSONObject().put("id", id)).second
}
