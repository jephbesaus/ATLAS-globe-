package com.atlasglobe.app.connect

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.pm.PackageInfoCompat
import com.atlasglobe.app.data.Api
import com.atlasglobe.app.notify.NotificationHelper
import com.atlasglobe.app.sync.ServerSync
import com.atlasglobe.app.vpn.AtlasVpnService
import com.atlasglobe.app.vpn.OutboundConfig
import com.atlasglobe.app.vpn.Outbounds
import com.atlasglobe.app.vpn.SingBoxCore
import com.atlasglobe.app.vpn.Throttle
import com.atlasglobe.app.vpn.TunnelStats
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket

data class AcTariff(val id: Int, val label: String, val price: Int, val days: Int)
data class AcState(
    val name: String, val balance: Int, val expiresAt: Long, val active: Boolean, val hasConfig: Boolean, val suspended: Boolean, val tariffs: List<AcTariff>,
    val freeMs: Long = 0L, val latest: Int = 0, val updateUrl: String = "", val updateNote: String = "",
    val paidMs: Long = 0L, val hideIp: Boolean = true
)
/** Un serveur affiché au client : « Serveur + nom », une étiquette libre (ex. « Ultra rapide ») et l'accès gratuit ou payant. */
data class AcServer(val id: Int, val name: String, val country: String, val access: String, val speed: String) { val free: Boolean get() = access == "free" }
class RewardTicket(val nonce: String, val videos: Int, val grantMs: Long)

/**
 * Atlas Connect : le client colle son token (délivré par le panel admin), choisit un pays puis un serveur, puis un seul bouton power.
 * L'application ne contient aucune configuration VPN : elle reçoit celle du serveur choisi et fait passer tout le trafic par lui.
 */
object AtlasConnectManager {
    private fun dbg(line: String) { runCatching {
        val f = java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "atlas_debug.txt")
        f.appendText(java.text.SimpleDateFormat("HH:mm:ss.SSS").format(java.util.Date()) + " " + line + "\n")
    } }

    enum class Status { OFF, CONNECTING, ON }
    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    var status by mutableStateOf(Status.OFF); private set
    var message by mutableStateOf(""); private set
    var state by mutableStateOf<AcState?>(null); private set
    var servers by mutableStateOf<List<AcServer>>(emptyList()); private set
    var selected by mutableStateOf<AcServer?>(null); private set
    var serversLoading by mutableStateOf(false); private set
    var serverHost by mutableStateOf(""); private set
    var downMbps by mutableStateOf(0f); private set
    var upMbps by mutableStateOf(0f); private set
    var pingMs by mutableStateOf(-1); private set
    var rxBytes by mutableStateOf(0L); private set
    var txBytes by mutableStateOf(0L); private set
    var limitMbps by mutableStateOf(0f); private set
    @Volatile private var serverHostPort: Pair<String, Int>? = null
    @Volatile private var sessionFree = false   // la session consomme d'abord le temps gratuit
    @Volatile private var timeBase = 0L         // temps disponible au dernier point de contrôle avec le serveur
    @Volatile private var timeSince = 0L        // horloge à ce point de contrôle ; 0 = le décompte est arrêté (pas connecté)
    @Volatile private var gen = 0
    @Volatile private var monitorOn = false
    @Volatile private var outs: List<OutboundConfig> = emptyList()
    @Volatile private var idx = 0
    @Volatile private var okCount = 0
    @Volatile private var failCount = 0
    @Volatile private var lastDial = 0L
    @Volatile private var protectFn: (Socket) -> Unit = {}
    @Volatile private var useCore = false
    private val warm = java.util.concurrent.ConcurrentLinkedQueue<Outbounds.Transport>()

    /** Garde 2 transports prêts tant que l'utilisateur navigue : les nouvelles connexions s'ouvrent aussitôt (VPN rapide). */
    private fun startFiller() {
        Thread({
            while (status != Status.OFF) {
                val now = System.currentTimeMillis()
                warm.removeAll { t -> val old = now - t.born > 3000 || t.base.isClosed; if (old) runCatching { t.raw.close() }; old }
                val list = outs
                if (list.isNotEmpty() && now - lastDial < 10_000 && warm.size < 2) runCatching { warm.add(Outbounds.openTransport(list[idx % list.size], protectFn)) }
                try { Thread.sleep(120) } catch (e: InterruptedException) { break }
            }
            warm.forEach { runCatching { it.raw.close() } }; warm.clear()
        }, "atlas-warm").also { it.isDaemon = true }.start()
    }

    private fun prefs() = app.getSharedPreferences("atlas_ac", Context.MODE_PRIVATE)

    fun init(c: Context) {
        if (::app.isInitialized) return
        app = c.applicationContext
        val p = prefs()
        p.getString("state", null)?.let { runCatching { state = parse(JSONObject(it)) } }
        if (p.contains("loc_paid")) state = state?.copy(paidMs = p.getLong("loc_paid", 0L), freeMs = p.getLong("loc_free", 0L))   // temps déjà consommé hors ligne
        p.getString("servers", null)?.let { runCatching { servers = parseServers(JSONArray(it)) } }
        val sel = p.getInt("sel", -1); selected = if (sel == CUSTOM_ID && hasCustom()) CUSTOM else servers.firstOrNull { it.id == sel }
        setLimit(p.getFloat("limit", 0f))
    }

    private fun parse(o: JSONObject): AcState {
        val t = o.optJSONArray("tariffs"); val list = ArrayList<AcTariff>()
        for (i in 0 until (t?.length() ?: 0)) { val x = t!!.getJSONObject(i); list.add(AcTariff(x.getInt("id"), x.getString("label"), x.getInt("price"), x.getInt("days"))) }
        return AcState(o.optString("name"), o.optInt("balance"), o.optLong("expiresAt"), o.optBoolean("active"), o.optBoolean("hasConfig"), o.optBoolean("suspended"), list,
            o.optLong("freeMs"), o.optInt("latest"), o.optString("updateUrl"), o.optString("updateNote"), o.optLong("paidMs"), o.optBoolean("hideIp", true))
    }
    private fun parseServers(a: JSONArray): List<AcServer> = (0 until a.length()).map {
        val x = a.getJSONObject(it)
        AcServer(x.getInt("id"), x.optString("name"), x.optString("country").uppercase(), x.optString("access", "paid"), x.optString("speed"))
    }
    private fun store(o: JSONObject) { state = parse(o); prefs().edit().putString("state", o.toString()).remove("loc_paid").remove("loc_free").apply() }
    private fun persistLocal(paid: Long, free: Long) { prefs().edit().putLong("loc_paid", paid).putLong("loc_free", free).apply() }
    val activated: Boolean get() = state != null

    /** @return null si tout va bien, sinon le message d'erreur à afficher. */
    fun activate(c: Context, token: String): String? {
        init(c)
        if (!Api.configured()) return "Le serveur Atlas n'est pas encore configuré"
        if (!ServerSync.ensureRegistered(c)) return "Connexion Internet requise"
        val r = Api.signed("POST", "/v1/ac/activate", JSONObject().put("token", token.trim()))
        return when {
            r.ok -> { r.json?.optJSONObject("state")?.let { store(it) }; Thread({ runCatching { loadServers(c) } }, "atlas-prefetch").also { it.isDaemon = true }.start(); null }
            r.code == 404 -> "Token invalide"
            r.code == 409 -> "Ce token est déjà utilisé sur un autre appareil"
            r.code == 403 -> "Ce compte est suspendu"
            r.code == 429 -> "Trop d'essais. Réessayez dans quelques minutes"
            else -> "Connexion Internet requise"
        }
    }

    fun refresh(c: Context): Boolean { init(c); val r = Api.signed("POST", "/v1/ac/state", JSONObject()); if (r.ok) r.json?.let { store(it) }; return r.ok }

    /** Liste des serveurs de ce client (sans leur configuration). À appeler hors du thread principal. */
    fun loadServers(c: Context): Boolean {
        init(c); main.post { serversLoading = true }
        val r = Api.signed("POST", "/v1/ac/servers", JSONObject())
        if (r.ok) {
            val arr = r.json?.optJSONArray("servers")
            if (arr != null) {
                val list = parseServers(arr)
                prefs().edit().putString("servers", arr.toString()).apply()
                main.post { servers = list; selected = if (selected?.id == CUSTOM_ID) selected else list.firstOrNull { it.id == selected?.id } }
            }
            r.json?.optJSONObject("state")?.let { store(it) }
        }
        if (r.ok) prefetchConfigs()
        main.post { serversLoading = false }
        return r.ok
    }

    /** Avec Internet : garde sur le téléphone la configuration de chaque serveur ; sans Internet, le bouton Power se connecte quand même. */
    private fun prefetchConfigs() {
        val b = runCatching { Api.signed("POST", "/v1/ac/bundle", JSONObject()) }.getOrNull() ?: return
        val arr = (if (b.ok) b.json?.optJSONArray("servers") else null) ?: return
        val e = prefs().edit()
        for (i in 0 until arr.length()) {
            val x = arr.getJSONObject(i)
            val items = x.optJSONArray("items") ?: continue
            if (items.length() > 0) e.putString("cfg_" + x.optInt("id"), items.toString())
        }
        e.apply()
    }

    fun select(s: AcServer) { selected = s; prefs().edit().putInt("sel", s.id).apply() }

    // ---- « Ma configuration » : le client colle lui-même un lien, un JSON ou un abonnement ; le moteur s'y connecte ----
    const val CUSTOM_ID = -1
    val CUSTOM = AcServer(CUSTOM_ID, "Ma configuration", "", "custom", "")
    fun hasCustom(): Boolean = ::app.isInitialized && prefs().getString("custom_items", null) != null
    private fun customItems(): JSONArray? = prefs().getString("custom_items", null)?.let { runCatching { JSONArray(it) }.getOrNull() }
    fun customInfo(): String = prefs().getString("custom_info", "") ?: ""
    fun clearCustom() {
        prefs().edit().remove("custom_items").remove("custom_info").apply()
        if (selected?.id == CUSTOM_ID) { val f = servers.firstOrNull(); selected = f; prefs().edit().putInt("sel", f?.id ?: -2).apply() }
    }
    /** @return null si la configuration est enregistrée, sinon le message à afficher. Lecture locale d'abord (sans Internet), sinon par le serveur Atlas. */
    fun importCustom(c: Context, text: String): String? {
        init(c)
        if (text.isBlank()) return "Collez d'abord une configuration."
        val items = JSONArray(); var info = ""
        val local = LocalConfig.parse(text)
        if (local != null) {
            for (o in local.outbounds) items.put(JSONObject().put("host", o.optString("server")).put("port", o.optInt("server_port")).put("proto", o.optString("type")).put("sb", o))
            info = local.info
        } else {
            val r = runCatching { Api.signed("POST", "/v1/ac/parse", JSONObject().put("text", text.trim().take(200000))) }.getOrNull()
                ?: return "Format non reconnu hors ligne. Connectez-vous à Internet une fois pour une analyse complète."
            if (!r.ok) return when (r.code) { 429 -> "Trop d'essais. Réessayez dans un moment."; 403 -> "Ce compte est suspendu."; 400 -> "Contenu illisible."; else -> "Format non reconnu hors ligne. Connectez-vous à Internet une fois pour une analyse complète." }
            val j = r.json ?: return "Réponse illisible."
            val a = j.optJSONArray("items")
            if (a == null || a.length() == 0) { val n = j.optJSONArray("notes"); val first = if (n != null && n.length() > 0) n.optString(0) else ""; return if (first.isNotBlank()) first else "Aucune configuration utilisable dans ce texte." }
            for (i in 0 until a.length()) items.put(a.getJSONObject(i))
            info = j.optString("format") + " · " + a.length() + " nœud(s)"
        }
        prefs().edit().putString("custom_items", items.toString()).putString("custom_info", info).putInt("sel", CUSTOM_ID).apply()
        main.post { selected = CUSTOM }
        return null
    }

    // ---- conditions du temps gratuit : canaux Telegram et WhatsApp rejoints ----
    fun social(k: String): Boolean = prefs().getBoolean("soc_$k", false)
    fun setSocial(k: String) { prefs().edit().putBoolean("soc_$k", true).apply() }

    /** Limite de téléchargement choisie par l'utilisateur, en Mb/s (0 = illimité). */
    fun setLimit(mbps: Float) { limitMbps = mbps; Throttle.bps = (mbps * 125_000f).toLong(); if (::app.isInitialized) prefs().edit().putFloat("limit", mbps).apply() }

    fun appVersion(c: Context): Int = runCatching { PackageInfoCompat.getLongVersionCode(c.packageManager.getPackageInfo(c.packageName, 0)).toInt() }.getOrDefault(0)
    fun updateAvailable(c: Context): Boolean = (state?.latest ?: 0) > appVersion(c)

    /** Temps qu'il reste au client. Il ne baisse que pendant la connexion : à l'arrêt, le chrono se fige (temps payé comme temps gratuit). */
    fun remainingMs(): Long {
        val s = state ?: return 0L
        val since = timeSince
        if (since > 0L) return maxOf(0L, timeBase - (SystemClock.elapsedRealtime() - since))
        return if (selected?.free == true || selected?.id == CUSTOM_ID) s.paidMs + s.freeMs else s.paidMs
    }
    /** Nouveau point de contrôle avec le serveur : valeurs exactes + démarrage ou arrêt du décompte local. */
    private fun applyClock(paid: Long, free: Long, running: Boolean) {
        timeBase = if (sessionFree) paid + free else paid
        timeSince = if (running) SystemClock.elapsedRealtime() else 0L
        persistLocal(paid, free)
        main.post { state = state?.copy(paidMs = paid, freeMs = free) }
    }
    /** Temps qu'il reste en tenant compte de ce qui s'est écoulé depuis le dernier point de contrôle. */
    private fun localLeft(): Pair<Long, Long>? {
        val since = timeSince; val st = state ?: return null
        if (since <= 0L) return null
        val used = SystemClock.elapsedRealtime() - since
        var paid = st.paidMs; var free = st.freeMs
        if (sessionFree) { val d = minOf(used, free); free -= d; paid = maxOf(0L, paid - (used - d)) } else paid = maxOf(0L, paid - used)
        return paid to free
    }
    /** À l'arrêt : le chrono affiché garde ce qui reste, sans attendre la réponse du serveur. */
    private fun freezeLocal() {
        val l = localLeft() ?: return
        persistLocal(l.first, l.second)
        main.post { state = state?.copy(paidMs = l.first, freeMs = l.second) }
    }

    /** @return null si l'achat est fait, sinon le message à afficher. */
    fun buy(c: Context, tariff: AcTariff): String? {
        val r = Api.signed("POST", "/v1/ac/buy", JSONObject().put("tariff", tariff.id))
        return when {
            r.ok -> { r.json?.optJSONObject("state")?.let { store(it) }; null }
            r.code == 402 -> "Solde insuffisant : il vous manque ${"%,d".format(r.json?.optInt("missing") ?: 0).replace(',', ' ')} FC. Rechargez votre solde auprès d'Atlas."
            r.code == 403 -> "Ce compte est suspendu"
            else -> "Achat impossible. Vérifiez votre connexion Internet."
        }
    }

    // ---- essai gratuit par vidéos ----
    fun rewardStart(): Pair<RewardTicket?, String?> {
        val r = Api.signed("POST", "/v1/ac/reward/start", JSONObject()); val j = r.json
        return when {
            r.ok && j != null -> RewardTicket(j.optString("nonce"), j.optInt("videos", 3), j.optLong("grantMs", 1_800_000L)) to null
            r.code == 429 -> null to "Vous avez atteint la limite de temps gratuit pour aujourd'hui. Revenez demain."
            r.code == 403 -> null to "Ce compte est suspendu."
            else -> null to "Impossible de joindre Atlas. Vérifiez votre connexion Internet."
        }
    }
    fun rewardClaim(nonce: String): String? {
        val r = Api.signed("POST", "/v1/ac/reward/claim", JSONObject().put("nonce", nonce))
        if (r.ok) { r.json?.optJSONObject("state")?.let { store(it) }; return null }
        return if (r.code == 425) "Les vidéos n'ont pas été regardées jusqu'au bout." else "Récompense impossible. Réessayez dans un instant."
    }

    private fun friendly(msg: String): String = when {
        msg.contains("[custom]") -> "Ma configuration n'est pas utilisable. Vérifiez-la dans « Ma configuration »."
        msg.contains("[cfg]") -> "Impossible de joindre Atlas. Vérifiez votre connexion Internet."
        msg.contains("[trafic") -> "Ce serveur ne répond pas pour le moment. Choisissez un autre serveur."
        msg.contains("[sorties]") -> "Ce serveur n'est pas disponible pour le moment. Choisissez un autre serveur."
        msg.contains("Le VPN n'a pas pu démarrer") -> "Le VPN n'a pas pu démarrer. Réessayez."
        msg.contains("oteur") -> "La connexion n'a pas pu démarrer. Réessayez dans un instant."
        msg.startsWith("Connexion impossible. Réessayez") -> "Ce serveur met trop de temps à répondre. Choisissez un autre serveur."
        else -> "Connexion impossible. Réessayez dans un instant."
    }

    /** Arrête tout et affiche au client un message clair ; le détail technique va seulement dans atlas_debug.txt. */
    private fun fail(user: String, debug: String = user) {
        dbg("onFailed appele : " + debug.filter { it.code >= 32 }.take(900))
        runCatching { SingBoxCore.stop() }; runCatching { AtlasVpnService.instance?.shutdown() }; runCatching { app.stopService(Intent(app, AtlasVpnService::class.java)) }
        stopFreeTimer()
        dbg("onFailed termine, instance=" + (AtlasVpnService.instance != null))
        main.post { status = Status.OFF; message = user }
    }

    /**
     * Démarre le VPN sur le serveur choisi (ou sur « Ma configuration »). À appeler hors du thread principal.
     * Dès qu'une configuration est reçue (ou, sans réseau, la dernière connue d'un abonné), le tunnel s'ouvre et l'état passe à « Connecté » :
     * le moteur démarre ensuite en arrière-plan et réessaie seul, sans jamais couper la connexion affichée.
     */
    @Volatile private var userStop = false; @Volatile private var retried = false; @Volatile private var lastCtx: Context? = null; @Volatile private var lastServer: AcServer? = null
    fun connect(c: Context, server: AcServer? = selected) {
        init(c)
        if (status != Status.OFF) return
        TunnelStats.rx = 0L; TunnelStats.tx = 0L
        userStop = false; lastCtx = c; lastServer = server; main.post { status = Status.CONNECTING; message = ""; rxBytes = 0L; txBytes = 0L; downMbps = 0f; upMbps = 0f; pingMs = -1; serverHost = "" }
        dbg("connect: debut"); main.postDelayed({ if (status == Status.CONNECTING) fail("Connexion impossible. Réessayez dans un instant.", "[cfg] delai 30 s depasse") }, 30_000)
        val st0 = state
        var cfg: JSONArray? = null; var pm = 0L; var fm = 0L
        if (server?.id == CUSTOM_ID) {
            // Configuration du client : aucun serveur Atlas, aucun décompte, aucun Internet nécessaire (comme DarkTunnel).
            cfg = customItems()
            if (cfg == null || cfg.length() == 0) { fail("Aucune configuration enregistrée. Collez-en une dans « Ma configuration ».", "[custom] vide"); return }
            sessionFree = false; timeBase = 0L; timeSince = 0L
        } else {
            val cacheKey = "cfg_" + (server?.id ?: 0)
            val cached = prefs().getString(cacheKey, null)?.let { runCatching { JSONArray(it) }.getOrNull() }
            if (cached != null && cached.length() > 0 && st0 != null) {
                // Connexion DIRECTE : la configuration est déjà dans le téléphone. Aucune demande au serveur Atlas, aucun Internet nécessaire :
                // seul le temps restant (gardé dans le téléphone) décide si le client a le droit de se connecter.
                pm = st0.paidMs; fm = st0.freeMs
                val canUse = if (server?.free == true) pm + fm > 0L else pm > 0L
                if (!canUse) {
                    fail(if (server?.free == true) "Votre temps gratuit est épuisé. Regardez des vidéos pour en gagner, ou choisissez un tarif." else "Ce serveur est payant. Choisissez un tarif pour l'utiliser.", "[local] sans temps")
                    return
                }
                cfg = cached
                sessionFree = server?.free == true && fm > 0L
                applyClock(pm, fm, true)
                // En arrière-plan, seulement si Internet est là : le serveur démarre son décompte et la copie des configurations est rafraîchie.
                Thread({ freeTick(false); runCatching { prefetchConfigs() } }, "atlas-sync").also { it.isDaemon = true }.start()
            } else {
            val body = JSONObject(); if (server != null) body.put("server", server.id)
            dbg("config: demande serveur=" + server?.id); val r = Api.signed("POST", "/v1/ac/config", body, 12000); dbg("config: code=" + r.code)
            if (r.code == 402) {
                val e = r.json?.optString("error").orEmpty()
                fail(if (e == "free_empty") "Votre temps gratuit est épuisé. Regardez des vidéos pour en gagner, ou choisissez un tarif." else "Ce serveur est payant. Choisissez un tarif pour l'utiliser.", "[402] $e")
                return
            }
            if (r.code == 404) { fail("Ce serveur n'est plus disponible. La liste a été actualisée : choisissez-en un autre.", "[404] serveur retiré"); loadServers(c); return }
            val j = r.json
            val okOffline = ((st0?.paidMs ?: 0L) + (st0?.freeMs ?: 0L)) > 0L && (server?.free == true || (st0?.paidMs ?: 0L) > 0L)
            val noNet = !r.ok && (r.code <= 0 || r.code >= 500)
            cfg = when {
                r.ok -> j?.optJSONArray("items")?.also { if (it.length() > 0) prefs().edit().putString(cacheKey, it.toString()).apply() }
                noNet && okOffline -> prefs().getString(cacheKey, null)?.let { runCatching { JSONArray(it) }.getOrNull() }.also { dbg("sans réseau : dernière configuration connue = " + (it != null)) }
                else -> null
            }
            if (cfg == null || cfg.length() == 0) { fail(friendly("[cfg]"), "Connexion impossible [cfg] code=" + r.code); return }
            if (r.ok && j != null) { pm = j.optLong("paidMs"); fm = j.optLong("freeMs") } else { pm = st0?.paidMs ?: 0L; fm = st0?.freeMs ?: 0L }
            sessionFree = server?.free == true && fm > 0L
            applyClock(pm, fm, true)                   // r.ok : le serveur a déjà démarré son décompte ; sans réseau, le prochain battement le démarrera
            }
        }
        val arr: JSONArray = cfg ?: return
        if (userStop) { dbg("connect: arrete avant startService"); stopFreeTimer(); return }   // annulé par l'utilisateur pendant la connexion
        val first = arr.getJSONObject(0); val host = first.optString("host"); val port = first.optInt("port")
        serverHostPort = if (host.isNotEmpty() && port > 0) host to port else null
        val shown = if (serverHostPort != null) "$host:$port" else ""
        main.post { serverHost = shown }
        useCore = false; outs = emptyList(); idx = 0; okCount = 0; failCount = 0
        val g = ++gen
        // Le tunnel s'ouvre tout de suite : « Connecté » et la clé VPN apparaissent sans attendre le réseau ni le moteur.
        dbg("connect: startService"); c.startService(Intent(c, AtlasVpnService::class.java).putExtra("mode", "connect"))
        Thread({ startEngine(c, arr, g) }, "atlas-engine").also { it.isDaemon = true }.start()
    }

    /** Lance le moteur en arrière-plan ; en cas d'échec il réessaie (délai croissant) sans jamais couper le tunnel ni changer l'état affiché. */
    private fun startEngine(c: Context, arr: JSONArray, g: Int) {
        var wait = 1500L
        while (status != Status.OFF && g == gen) {
            if (engineUp(c, arr)) return
            try { Thread.sleep(wait) } catch (e: InterruptedException) { return }
            wait = minOf(wait * 2, 30_000L)
        }
    }
    private fun engineUp(c: Context, arr: JSONArray): Boolean {
        val sb = (0 until arr.length()).mapNotNull { arr.getJSONObject(it).optJSONObject("sb") }
        if (sb.isNotEmpty()) {
            // Moteur universel : sing-box lit exactement la configuration donnée (Reality, vision, uTLS, ws, gRPC, hysteria2, tuic, ssh…).
            if (!SingBoxCore.start(c, sb)) { dbg("moteur : " + SingBoxCore.lastError + " " + SingBoxCore.logTail()); return false }
            useCore = true; outs = emptyList()
        } else {
            val list = (0 until arr.length()).mapNotNull { OutboundConfig.from(arr.getJSONObject(it)) }
            if (list.isEmpty()) { dbg("aucune sortie utilisable"); return false }
            outs = list; idx = 0; startFiller()
        }
        return true
    }

    fun disconnect() {
        userStop = true; dbg("disconnect appele"); stopFreeTimer()
        runCatching { AtlasVpnService.instance?.shutdown() }; runCatching { app.stopService(Intent(app, AtlasVpnService::class.java)) }; runCatching { SingBoxCore.stop() }
        dbg("disconnect termine, instance=" + (AtlasVpnService.instance != null)); main.post { status = Status.OFF }
    }

    // ---- appelés par le service VPN ----
    /** « Connecté » n'est affiché que lorsqu'un vrai flux traverse le serveur ; sans réponse en 25 s, un message clair s'affiche et le VPN s'arrête. */
    fun onTunnelUp() { main.post { if (status == Status.CONNECTING) verifyLink(gen) } }

    private fun verifyLink(g: Int) {
        Thread({
            val t0 = SystemClock.elapsedRealtime(); var ok = false; var stop = false
            while (!ok && !stop && status == Status.CONNECTING && g == gen && SystemClock.elapsedRealtime() - t0 < 25_000L) {
                ok = if (useCore) probeCore() else outs.isNotEmpty()
                if (!ok) { try { Thread.sleep(700) } catch (e: InterruptedException) { stop = true } }
            }
            if (status == Status.CONNECTING && g == gen) {
                if (ok) main.post { if (status == Status.CONNECTING && g == gen) { retried = false; status = Status.ON; startMonitor() } }
            }
        }, "atlas-verify").also { it.isDaemon = true }.start()
        // Garde-fou : quoi qu'il arrive, la connexion s'arrête après 25 s sans réponse.
        Thread({
            try { Thread.sleep(25_000L) } catch (e: InterruptedException) { }
            if (status == Status.CONNECTING && g == gen) {
                val rc = lastCtx
                if (!retried && rc != null) {
                    retried = true
                    dbg("trafic : pas de reponse apres 25 s, nouvel essai automatique")
                    main.post { disconnect(); main.postDelayed({ connect(rc, lastServer) }, 1500) }
                } else {
                    retried = false
                    fail(friendly("[trafic]"), "[trafic] délai de 25 s dépassé. " + SingBoxCore.lastError + " " + SingBoxCore.logTail())
                }
            }
        }, "atlas-watchdog").also { it.isDaemon = true }.start()
    }

    /** Test réel : une petite requête HTTP passe par le moteur jusqu'à Internet. */
    private fun probeCore(): Boolean {
        val s = SingBoxCore.dial("www.gstatic.com", 80) ?: return false
        return try {
            s.soTimeout = 6000
            s.getOutputStream().write("GET /generate_204 HTTP/1.1\r\nHost: www.gstatic.com\r\nConnection: close\r\n\r\n".toByteArray()); s.getOutputStream().flush()
            (s.getInputStream().bufferedReader().readLine() ?: "").startsWith("HTTP/")
        } catch (e: Exception) { false } finally { runCatching { s.close() } }
    }
    fun onFailed(msg: String) = fail(friendly(msg), msg)
    fun onStopped() { runCatching { SingBoxCore.stop() }; stopFreeTimer(); main.post { status = Status.OFF } }

    // ---- décompte du temps : le serveur ne compte que le temps réellement passé connecté ----
    private fun pending(): Long = prefs().getLong("pending_used", 0L)
    private fun addPending(ms: Long) { if (ms > 0L) prefs().edit().putLong("pending_used", pending() + ms).apply() }
    private fun stopFreeTimer() {
        if (timeSince > 0L) {
            val usedNow = SystemClock.elapsedRealtime() - timeSince
            freezeLocal(); timeSince = 0L
            Thread({ if (!freeTick(true)) addPending(usedNow) }, "atlas-free-stop").also { it.isDaemon = true }.start()   // sans réseau : déclaré au prochain contact
        }
    }
    /** @return false si le serveur n'a pas pu être joint. */
    private fun freeTick(stop: Boolean): Boolean {
        if (timeSince == 0L && !stop) return true
        val used = pending()
        val body = JSONObject().put("stop", stop).put("free", sessionFree)
        if (used > 0L) body.put("used", used)
        val r = Api.signed("POST", "/v1/ac/free/tick", body)
        if (!r.ok) { localLeft()?.let { persistLocal(it.first, it.second) }; if (!stop && remainingMs() <= 0L) fail("Votre temps est terminé. Choisissez un tarif ou regardez des vidéos pour continuer.", "temps épuisé (hors ligne)"); return false }
        if (used > 0L) prefs().edit().remove("pending_used").apply()
        val j = r.json ?: return true
        val paid = j.optLong("paidMs"); val free = j.optLong("freeMs"); val expired = j.optBoolean("expired")
        applyClock(paid, free, !stop && !expired)
        if (expired && !stop) fail("Votre temps est terminé. Choisissez un tarif ou regardez des vidéos pour continuer.", "temps épuisé")
        return true
    }

    // ---- compteurs affichés : débit réel, ping réel, trafic de la connexion ----
    private fun startMonitor() {
        if (monitorOn) return; monitorOn = true
        Thread({
            var lastRx = TunnelStats.rx; var lastTx = TunnelStats.tx; var lastT = SystemClock.elapsedRealtime(); var n = 0
            while (status == Status.ON) {
                try { Thread.sleep(1000) } catch (e: InterruptedException) { break }
                val t = SystemClock.elapsedRealtime(); val rx = TunnelStats.rx; val tx = TunnelStats.tx
                val secs = ((t - lastT).coerceAtLeast(1L)) / 1000f
                val d = ((rx - lastRx) * 8f / 1_000_000f) / secs; val u = ((tx - lastTx) * 8f / 1_000_000f) / secs
                lastRx = rx; lastTx = tx; lastT = t
                main.post { rxBytes = rx; txBytes = tx; downMbps = d; upMbps = u }
                if (n % 8 == 0) measurePing()
                if (n % 20 == 19 || (timeSince > 0L && remainingMs() <= 0L && n % 3 == 0)) freeTick(false)
                n++
            }
            monitorOn = false
            main.post { downMbps = 0f; upMbps = 0f; pingMs = -1 }
        }, "atlas-monitor").also { it.isDaemon = true }.start()
    }
    private fun measurePing() {
        val hp = serverHostPort ?: return
        val t0 = SystemClock.elapsedRealtime()
        val ok = runCatching { Socket().use { it.connect(InetSocketAddress(hp.first, hp.second), 2500) } }.isSuccess
        val ms = if (ok) (SystemClock.elapsedRealtime() - t0).toInt() else -1
        main.post { pingMs = ms }
    }

    /** Chaque flux de l'application passe par le serveur de la configuration ; en cas d'échec on essaie le nœud suivant. */
    fun dial(host: String, port: Int, protect: (Socket) -> Unit): Socket? {
        if (useCore) {
            lastDial = System.currentTimeMillis()
            val s = SingBoxCore.dial(host, port)
            if (s != null) okCount++
            return s
        }
        val list = outs; if (list.isEmpty()) return null
        protectFn = protect; lastDial = System.currentTimeMillis()
        val w = warm.poll()
        for (k in list.indices) {
            val i = (idx + k) % list.size
            val s = Outbounds.dial(list[i], host, port, protect, if (k == 0) w else null)
            if (s != null) { idx = i; okCount++; failCount = 0; return s }
        }
        return null
    }
}