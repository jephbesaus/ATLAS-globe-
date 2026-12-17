package com.atlasglobe.app.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Publications, stories, abonnements : enregistrés sur le téléphone (visibles hors ligne) et partagés avec tout le monde par le serveur.
 * Tout ce qui attend d'être envoyé (publications, stories, j'aime, abonnements, suppressions) part dès qu'Internet revient.
 */
object FeedRepo {
    private const val DAY = 24L * 3600 * 1000
    private lateinit var app: Context
    private val file get() = File(app.filesDir, "feed.json")

    var posts by mutableStateOf<List<Post>>(emptyList()); private set
    var stories by mutableStateOf<List<Story>>(emptyList()); private set
    var following by mutableStateOf<Set<String>>(emptySet()); private set
    private var pendingLikes = JSONObject()        // publication -> état du j'aime à envoyer
    private var pendingStoryLikes = JSONObject()   // story -> état du j'aime à envoyer
    private var pendingFollows = JSONObject()      // personne -> suivre / ne plus suivre
    private var pendingPostDel = JSONArray()       // publications supprimées à retirer du serveur
    private var pendingStoryDel = JSONArray()
    private var replies = JSONArray()              // réponses aux stories, livrées par la messagerie

    const val OFFICIAL_ID = "atlas-official"

    @Synchronized fun init(ctx: Context) {
        if (::app.isInitialized) return
        app = ctx.applicationContext
        load()
        if (posts.none { it.id == "official-welcome" }) {
            posts = posts + Post("official-welcome", OFFICIAL_ID, "Atlas Globe", null, true, "text",
                "Bienvenue sur Atlas Globe. Discutez avec vos voisins sans Internet, retrouvez des points de connexion près de vous et restez en contact avec votre quartier.",
                null, System.currentTimeMillis(), 0, false, false, null, true)
        }
        stories = stories.filter { System.currentTimeMillis() - it.createdAt < DAY }
        save()
    }

    private fun me(): Profile? = ProfileStore(app).load()

    fun addPost(kind: String, text: String, media: String?, extra: List<String> = emptyList()) {
        val m = me() ?: return
        val p = Post(UUID.randomUUID().toString(), m.atlasId, "${m.prenom} ${m.nom}".trim(), m.photoPath, false,
            kind, text, media, System.currentTimeMillis(), 0, false, false, null, false, media2 = extra)
        posts = listOf(p) + posts; save()
    }

    fun addStory(media: String) {
        val m = me() ?: return
        stories = stories + Story(UUID.randomUUID().toString(), m.atlasId, "${m.prenom} ${m.nom}".trim(),
            m.photoPath, media, System.currentTimeMillis(), false, true, false); save()
    }

    fun unsyncedPosts(): List<Post> { val me = ProfileStore(app).load()?.atlasId ?: return emptyList(); return posts.filter { !it.synced && it.authorId == me && it.id != "official-welcome" } }
    fun markSynced(id: String) { posts = posts.map { if (it.id == id) it.copy(synced = true) else it }; save() }
    fun unsyncedStories(): List<Story> { val me = ProfileStore(app).load()?.atlasId ?: return emptyList(); return stories.filter { !it.synced && it.authorId == me } }
    fun markStorySynced(id: String) { stories = stories.map { if (it.id == id) it.copy(synced = true) else it }; save() }

    /** Fusionne le fil du serveur : les publications supprimées par l'administration disparaissent aussi du téléphone ; celles de mon compte, retrouvées après une connexion, reviennent. */
    fun mergeRemote(remote: List<Post>) {
        val me = ProfileStore(app).load()?.atlasId ?: return
        val ids = remote.associateBy { it.id }
        val local = posts.associateBy { it.id }
        val mine = posts.filter { it.authorId == me || it.id == "official-welcome" }
            .filter { !(it.synced && it.authorId == me && remote.size < 100 && it.id !in ids) }
            .map { m -> val r = ids[m.id]; if (r != null && !pendingLikes.has(m.id)) m.copy(likes = r.likes) else m }
        val mineBack = remote.filter { it.authorId == me && local[it.id] == null && !pendingPostDel.toString().contains(it.id) }
        val others = remote.filter { it.authorId != me }.map { r -> val l = local[r.id]; val pend = pendingLikes.has(r.id) && l != null
            r.copy(saved = l?.saved ?: false, likes = if (pend) l!!.likes else r.likes, likedByMe = if (pend) l!!.likedByMe else r.likedByMe) }
        posts = (mine + mineBack + others).sortedByDescending { it.createdAt }; save()
    }

    /** Ajoute des publications venues d'ailleurs (profil d'une personne) sans rien retirer. */
    fun addRemote(list: List<Post>) {
        val known = posts.map { it.id }.toSet()
        val add = list.filter { it.id !in known }
        if (add.isNotEmpty()) { posts = (posts + add).sortedByDescending { it.createdAt }; save() }
    }

    /** Fusionne les stories de tout le monde (24 h). Mes stories non encore envoyées restent ; les autres viennent du serveur. */
    fun mergeStories(remote: List<Story>) {
        val me = ProfileStore(app).load()?.atlasId ?: return
        val old = stories.associateBy { it.id }
        val ids = remote.map { it.id }.toSet()
        val mine = stories.filter { it.authorId == me && (!it.synced || it.id in ids) }
        val others = remote.filter { it.authorId != me || old[it.id] == null }.map { r ->
            val l = old[r.id]
            r.copy(viewed = l?.viewed ?: false, likedByMe = if (pendingStoryLikes.has(r.id)) pendingStoryLikes.getBoolean(r.id) else r.likedByMe) }
        val now = System.currentTimeMillis()
        stories = (mine + others.filter { o -> mine.none { it.id == o.id } }).filter { now - it.createdAt < DAY }.sortedBy { it.createdAt }; save()
    }

    fun deletePost(id: String) { val was = posts.firstOrNull { it.id == id }; posts = posts.filter { it.id != id }; if (was?.synced == true) pendingPostDel.put(id); save() }
    fun deleteStory(id: String) { val was = stories.firstOrNull { it.id == id }; stories = stories.filter { it.id != id }; if (was?.synced == true) pendingStoryDel.put(id); save() }

    fun toggleLike(id: String) {
        val p = posts.firstOrNull { it.id == id } ?: return
        val on = !p.likedByMe
        posts = posts.map { if (it.id == id) it.copy(likedByMe = on, likes = (it.likes + if (on) 1 else -1).coerceAtLeast(0)) else it }
        pendingLikes.put(id, on); save()
    }
    fun pendingLikeList(): List<Pair<String, Boolean>> = pendingLikes.keys().asSequence().map { it to pendingLikes.getBoolean(it) }.toList()
    fun clearLike(id: String) { pendingLikes.remove(id); save() }

    fun pendingStoryLikeList(): List<Pair<String, Boolean>> = pendingStoryLikes.keys().asSequence().map { it to pendingStoryLikes.getBoolean(it) }.toList()
    fun clearStoryLike(id: String) { pendingStoryLikes.remove(id); save() }
    fun pendingFollowList(): List<Pair<String, Boolean>> = pendingFollows.keys().asSequence().map { it to pendingFollows.getBoolean(it) }.toList()
    fun clearFollow(id: String) { pendingFollows.remove(id); save() }
    fun pendingPostDeletes(): List<String> = (0 until pendingPostDel.length()).map { pendingPostDel.getString(it) }
    fun clearPostDelete(id: String) { val a = JSONArray(); pendingPostDeletes().filter { it != id }.forEach { a.put(it) }; pendingPostDel = a; save() }
    fun pendingStoryDeletes(): List<String> = (0 until pendingStoryDel.length()).map { pendingStoryDel.getString(it) }
    fun clearStoryDelete(id: String) { val a = JSONArray(); pendingStoryDeletes().filter { it != id }.forEach { a.put(it) }; pendingStoryDel = a; save() }

    fun toggleSave(id: String) { posts = posts.map { if (it.id == id) it.copy(saved = !it.saved) else it }; save() }

    fun repost(id: String) {
        val o = posts.firstOrNull { it.id == id } ?: return
        val m = me() ?: return
        posts = listOf(Post(UUID.randomUUID().toString(), m.atlasId, "${m.prenom} ${m.nom}".trim(), m.photoPath, false,
            o.kind, o.text, o.mediaPath, System.currentTimeMillis(), 0, false, false, o.authorName, false, media2 = o.media2, repostId = o.id)) + posts
        save()
    }

    fun toggleFollow(authorId: String) {
        val on = authorId !in following
        following = if (on) following + authorId else following - authorId
        pendingFollows.put(authorId, on); save()
    }
    /** Liste des abonnements connue du serveur (après une connexion ou une synchronisation). */
    @JvmName("updateFollowing")
    fun setFollowing(ids: Set<String>) {
        val s = ids.toMutableSet()
        for (k in pendingFollows.keys()) { if (pendingFollows.getBoolean(k)) s.add(k) else s.remove(k) }
        following = s; save()
    }

    fun likeStory(id: String) {
        val s = stories.firstOrNull { it.id == id } ?: return
        val on = !s.likedByMe
        stories = stories.map { if (it.id == id) it.copy(likedByMe = on) else it }
        pendingStoryLikes.put(id, on); save()
    }
    fun markViewed(id: String) { stories = stories.map { if (it.id == id && !it.viewed) it.copy(viewed = true) else it }; save() }

    fun replyToStory(s: Story, text: String) {
        replies.put(JSONObject().put("storyId", s.id).put("toId", s.authorId).put("toName", s.authorName)
            .put("text", text).put("t", System.currentTimeMillis())); save()
    }

    // ---------------- persistance ----------------
    private fun load() {
        runCatching {
            val j = JSONObject(file.readText())
            posts = j.getJSONArray("posts").let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).toPost() } }
            stories = j.getJSONArray("stories").let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).toStory() } }
            following = j.getJSONArray("following").let { a -> (0 until a.length()).map { i -> a.getString(i) }.toSet() }
            replies = j.optJSONArray("replies") ?: JSONArray()
            pendingLikes = j.optJSONObject("pl") ?: JSONObject()
            pendingStoryLikes = j.optJSONObject("psl") ?: JSONObject()
            pendingFollows = j.optJSONObject("pf") ?: JSONObject()
            pendingPostDel = j.optJSONArray("pdp") ?: JSONArray()
            pendingStoryDel = j.optJSONArray("pds") ?: JSONArray()
        }
    }

    @Synchronized private fun save() {
        val j = JSONObject()
        j.put("posts", JSONArray().also { a -> posts.forEach { a.put(it.toJson()) } })
        j.put("stories", JSONArray().also { a -> stories.forEach { a.put(it.toJson()) } })
        j.put("following", JSONArray(following.toList()))
        j.put("replies", replies); j.put("pl", pendingLikes); j.put("psl", pendingStoryLikes); j.put("pf", pendingFollows)
        j.put("pdp", pendingPostDel); j.put("pds", pendingStoryDel)
        runCatching { file.writeText(j.toString()) }
    }

    private fun Post.toJson() = JSONObject().put("id", id).put("aid", authorId).put("an", authorName)
        .apply { authorPhoto?.let { put("ap", it) } }.put("off", official).put("k", kind).put("tx", text)
        .apply { mediaPath?.let { put("m", it) } }.put("t", createdAt).put("l", likes).put("lm", likedByMe)
        .put("sv", saved).apply { repostFrom?.let { put("rp", it) } }.put("sy", synced).put("ct", cert).apply { mediaUrl?.let { put("mu", it) } }
        .put("m2", JSONArray(media2)).apply { repostId?.let { put("ri", it) } }.put("vw", views).put("cm", comments)
    private fun JSONObject.toPost() = Post(getString("id"), getString("aid"), getString("an"),
        optString("ap", "").ifEmpty { null }, getBoolean("off"), getString("k"), getString("tx"),
        optString("m", "").ifEmpty { null }, getLong("t"), getInt("l"), getBoolean("lm"), getBoolean("sv"),
        optString("rp", "").ifEmpty { null }, getBoolean("sy"), optInt("ct", 0), optString("mu", "").ifEmpty { null },
        media2 = (optJSONArray("m2") ?: JSONArray()).let { a -> (0 until a.length()).map { a.getString(it) } },
        repostId = optString("ri", "").ifEmpty { null }, views = optInt("vw", 0), comments = optInt("cm", 0))
    private fun Story.toJson() = JSONObject().put("id", id).put("aid", authorId).put("an", authorName)
        .apply { authorPhoto?.let { put("ap", it) } }.put("m", mediaPath).put("t", createdAt)
        .put("lm", likedByMe).put("vw", viewed).put("sy", synced)
    private fun JSONObject.toStory() = Story(getString("id"), getString("aid"), getString("an"),
        optString("ap", "").ifEmpty { null }, getString("m"), getLong("t"), getBoolean("lm"), getBoolean("vw"), getBoolean("sy"))
}
