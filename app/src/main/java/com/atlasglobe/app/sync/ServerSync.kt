package com.atlasglobe.app.sync

import android.content.Context
import android.util.Base64
import com.atlasglobe.app.connect.AtlasConfig
import com.atlasglobe.app.data.*
import com.atlasglobe.app.mesh.MeshRouter
import com.atlasglobe.app.mesh.MeshStore
import com.atlasglobe.app.mesh.Packet
import com.atlasglobe.app.notify.NotificationHelper
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Pont entre le réseau mesh et le serveur Atlas, dès que le téléphone a Internet (même brièvement) :
 *  - inscription (une fois) ; remise des paquets destinés à Atlas Assistant (commandes, notes, rapports) ;
 *  - réception des paquets du serveur (accès payés, annonces, messages, certification…) ;
 *  - envoi des publications, réception du fil, déclaration des groupes (nom et membres, jamais le contenu).
 */
object ServerSync {
    private lateinit var app: Context
    @Volatile private var running = false
    private val uploaded = HashSet<String>()
    private val reported = HashMap<String, Int>()

    fun start(c: Context) {
        if (running) return
        app = c.applicationContext; running = true
        Thread({ while (running) { if (Api.configured() && Net.isOnline(app)) runCatching { cycle() }; try { Thread.sleep(45_000) } catch (e: InterruptedException) { break } } },
            "atlas-sync").also { it.isDaemon = true }.start()
        Thread({ pollLoop() }, "atlas-poll").also { it.isDaemon = true }.start()
    }
    fun stop() { running = false }
    fun syncNow() { if (::app.isInitialized) Thread { runCatching { cycle() } }.start() }

    fun ensureRegistered(c: Context): Boolean { if (!::app.isInitialized) app = c.applicationContext; MeshRouter.init(app); return registered() || register() }

    /** Attente longue : le serveur répond dès qu'un message, un appel ou une annonce attend ce téléphone. */
    private fun pollLoop() {
        while (running) {
            if (!Api.configured() || !Net.isOnline(app) || !registered()) { try { Thread.sleep(5000) } catch (e: InterruptedException) { return }; continue }
            val r = Api.signed("GET", "/v1/poll", null, 35_000)
            if (!r.ok) { try { Thread.sleep(4000) } catch (e: InterruptedException) { return }; continue }
            runCatching {
                MeshRouter.init(app)
                r.json?.optJSONArray("packets")?.let { a -> for (i in 0 until a.length()) runCatching { MeshRouter.onPacket(Packet.from(a.getJSONObject(i))) } }
                r.json?.optJSONArray("events")?.let { a -> for (i in 0 until a.length()) runCatching { com.atlasglobe.app.call.CallManager.onEvent(app, a.getJSONObject(i)) } }
                r.json?.optJSONArray("notifs")?.let { a -> onNotifs(a) }
            }
        }
    }

    /** Notifications du réseau social, livrées tout de suite par le serveur (publication, story, vidéo, j'aime, abonné…). */
    private fun onNotifs(a: JSONArray) {
        val sp = app.getSharedPreferences("atlas_server", Context.MODE_PRIVATE)
        var refresh = false
        for (i in 0 until a.length()) runCatching {
            val o = a.getJSONObject(i); val id = o.optLong("id")
            if (id <= sp.getLong("last_event", 0L)) return@runCatching
            sp.edit().putLong("last_event", id).apply()
            val type = o.optString("type")
            NotificationHelper.event(app, type, o.optString("title"), o.optString("text"), o.optString("ref"))
            if (type == "post" || type == "video" || type == "story" || type == "repost") refresh = true
        }
        if (refresh) runCatching { pullFeed(); pullStories() }
    }

    private fun registered() = app.getSharedPreferences("atlas_server", Context.MODE_PRIVATE).getBoolean("registered", false)

    private fun register(): Boolean {
        val me = ProfileStore(app).load() ?: return false
        val r = Api.signed("POST", "/v1/register", JSONObject().put("pub", Crypto.publicB64()).put("nom", me.nom).put("prenom", me.prenom)
            .put("phone", me.phone).put("continent", me.continent).put("country", me.country).put("province", me.province).put("city", me.city)
            .put("bio", ProfileStore(app).bio)
            .put("refCode", app.getSharedPreferences("atlas_server", Context.MODE_PRIVATE).getString("pending_ref", "").orEmpty()))
        if (!r.ok) return false
        r.json?.optString("assistantPub")?.takeIf { it.isNotEmpty() }?.let { AtlasConfig.savePub(app, it) }
        app.getSharedPreferences("atlas_server", Context.MODE_PRIVATE).edit().putBoolean("registered", true).apply()
        return true
    }

    @Synchronized private fun cycle() {
        MeshRouter.init(app); FeedRepo.init(app); AccountState.init(app)
        if (!registered() && !register()) return
        // 1. paquets mesh <-> serveur
        val out = MeshStore.packetsFor(AtlasConfig.ASSISTANT_ID).filter { it.id !in uploaded }.take(100)
        val r = Api.signed("POST", "/v1/sync", JSONObject().put("packets", JSONArray(out.map { it.toJson() })))
        if (r.ok) {
            out.forEach { uploaded.add(it.id) }
            r.json?.optJSONArray("packets")?.let { a -> for (i in 0 until a.length()) runCatching { MeshRouter.onPacket(Packet.from(a.getJSONObject(i))) } }
        } else if (r.code == 404) app.getSharedPreferences("atlas_server", Context.MODE_PRIVATE).edit().putBoolean("registered", false).apply()
        if (AccountState.blocked) return
        // 2. publications
        FeedRepo.unsyncedPosts().forEach { p ->
            val b = JSONObject().put("id", p.id).put("kind", p.kind).put("text", p.text)
            if (p.kind == "video") {                                           // la vidéo part en deux temps : fiche, puis fichier
                val vf = p.mediaPath?.let { File(it) }
                if (vf == null || !vf.exists()) return@forEach
                val vsp = app.getSharedPreferences("atlas_video_tries", Context.MODE_PRIVATE)
                val tries = vsp.getInt(p.id, 0)
                if (tries >= 3) return@forEach
                if (tries > 0 && System.currentTimeMillis() - vsp.getLong(p.id + "_t", 0L) < 300_000) return@forEach
                vsp.edit().putInt(p.id, tries + 1).putLong(p.id + "_t", System.currentTimeMillis()).apply()
                if (Api.post("/v1/posts", b) == null) return@forEach
                val vcode = Api.uploadCode("/v1/video/${p.id}", vf)
                if (vcode in 200..299) { FeedRepo.markSynced(p.id); vsp.edit().remove(p.id).apply() }
                else if (vcode == 400 || vcode == 403 || vcode == 413 || vcode == 500) vsp.edit().putInt(p.id, 3).apply()
                return@forEach
            }
            p.mediaPath?.let { m -> ImageUtil.jpegBytes(m, 380_000)?.let { b.put("media", b64(it)) } }
            if (p.media2.isNotEmpty()) b.put("extra", JSONArray(p.media2.mapNotNull { m -> ImageUtil.jpegBytes(m, 380_000)?.let { b64(it) } }))
            p.repostId?.let { b.put("repost", it) }
            if (Api.post("/v1/posts", b) != null) FeedRepo.markSynced(p.id)
        }
        // stories, j'aime de stories, abonnements, suppressions
        FeedRepo.unsyncedStories().forEach { s ->
            val bytes = ImageUtil.jpegBytes(s.mediaPath, 580_000) ?: return@forEach
            if (Api.post("/v1/story", JSONObject().put("id", s.id).put("media", b64(bytes))) != null) FeedRepo.markStorySynced(s.id)
        }
        FeedRepo.pendingStoryLikeList().forEach { (id, on) -> if (Api.post("/v1/story/like", JSONObject().put("id", id).put("on", on)) != null) FeedRepo.clearStoryLike(id) }
        FeedRepo.pendingFollowList().forEach { (id, on) -> if (Api.post("/v1/follow", JSONObject().put("id", id).put("on", on)) != null) FeedRepo.clearFollow(id) }
        FeedRepo.pendingPostDeletes().forEach { id -> if (Api.post("/v1/post/delete", JSONObject().put("id", id)) != null) FeedRepo.clearPostDelete(id) }
        FeedRepo.pendingStoryDeletes().forEach { id -> if (Api.post("/v1/story/delete", JSONObject().put("id", id)) != null) FeedRepo.clearStoryDelete(id) }
        syncPhoto()
        FeedRepo.pendingLikeList().forEach { (id, on) -> if (Api.post("/v1/like", JSONObject().put("post", id).put("on", on)) != null) FeedRepo.clearLike(id) }
        val nowMs = System.currentTimeMillis(); val spp = app.getSharedPreferences("atlas_server", Context.MODE_PRIVATE)
        if (nowMs - spp.getLong("last_pull", 0L) > 300_000) { spp.edit().putLong("last_pull", nowMs).apply(); pullFeed(); pullStories(); pullFollows() }
        // 3. groupes
        val me = ChatRepo.myId()
        ChatRepo.groups.filter { ChatRepo.isAdmin(it, me) && reported[it.id] != it.ver }.forEach { g ->
            if (Api.post("/v1/groups", JSONObject().put("id", g.id).put("name", g.name).put("creator", g.creator).put("created", g.createdAt)
                    .put("members", JSONArray(g.members.keys.toList()))) != null) reported[g.id] = g.ver }
    }

    private fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)

    /** Image ou photo du serveur gardée sur le téléphone (téléchargée une seule fois). */
    fun remoteFile(name: String): String? {
        if (!::app.isInitialized) return null
        val f = File(app.filesDir, "media/remote_$name")
        return if (f.exists() || Api.download("/media/$name", f)) f.absolutePath else null
    }
    private fun clean(s: String) = s.takeIf { it.isNotEmpty() && it != "null" }

    /** Ma photo de profil, envoyée une fois : tout le monde peut la voir. */
    private fun syncPhoto() {
        val me = ProfileStore(app).load() ?: return; val path = me.photoPath ?: return; val f = File(path)
        if (!f.exists()) return
        val sig = path + ":" + f.lastModified(); val sp = app.getSharedPreferences("atlas_server", Context.MODE_PRIVATE)
        if (sp.getString("photo_sig", "") == sig) return
        val bytes = ImageUtil.jpegBytes(path, 450_000) ?: return
        if (Api.post("/v1/profile/photo", JSONObject().put("photo", b64(bytes))) != null) sp.edit().putString("photo_sig", sig).apply()
    }

    fun parsePosts(arr: JSONArray): List<Post> {
        val list = ArrayList<Post>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i); val id = o.getString("id"); val kind = o.getString("kind")
            var path: String? = null; var url: String? = null
            clean(o.optString("media", ""))?.let { m -> if (kind == "video") url = Api.SERVER_URL + "/media/" + m else path = remoteFile(m) }
            val extra = o.optJSONArray("extra")?.let { a -> (0 until a.length()).mapNotNull { j -> remoteFile(a.getString(j)) } } ?: emptyList()
            val photo = clean(o.optString("photo", ""))?.let { remoteFile(it) }
            list.add(Post(id, o.getString("author"), o.optString("author_name"), photo, false, kind, o.optString("text"), path,
                o.getLong("created_at"), o.optInt("likes", 0), o.optInt("liked", 0) == 1 || o.optBoolean("liked", false), false, null, true, o.optInt("cert", 0), url, extra,
                views = o.optInt("views", 0), comments = o.optInt("comments", 0)))
        }
        return list
    }

    fun pullFeed() {
        val r = Api.signed("GET", "/v1/feed", null); val arr = r.json?.optJSONArray("posts") ?: return
        FeedRepo.mergeRemote(parsePosts(arr))
    }

    /** Stories de tout le monde (24 h). */
    fun pullStories() {
        val r = Api.signed("GET", "/v1/stories", null); val arr = r.json?.optJSONArray("stories") ?: return
        val list = ArrayList<Story>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val path = remoteFile(o.getString("media")) ?: continue
            val ph = clean(o.optString("photo", ""))?.let { remoteFile(it) }
            list.add(Story(o.getString("id"), o.getString("author"), o.optString("name"), ph, path, o.getLong("created_at"), o.optInt("liked", 0) == 1, false, true))
        }
        FeedRepo.mergeStories(list)
    }

    private fun pullFollows() {
        val r = Api.signed("GET", "/v1/follows", null); val a = r.json?.optJSONArray("ids") ?: return
        FeedRepo.setFollowing((0 until a.length()).map { a.getString(it) }.toSet())
    }

    /** Actualise tout de suite le fil et les stories (ouverture d'une notification). */
    fun refreshNow() { if (::app.isInitialized) runCatching { pullFeed(); pullStories() } }

    /** Profil d'une personne : photo, nom, abonnés, publications. Ses publications rejoignent le fil local. */
    fun fetchProfile(id: String): JSONObject? {
        if (!::app.isInitialized) return null
        val o = Api.signed("GET", "/v1/profile/$id", null).takeIf { it.ok }?.json ?: return null
        o.optJSONArray("posts")?.let { FeedRepo.addRemote(parsePosts(it)) }
        return o
    }
}
