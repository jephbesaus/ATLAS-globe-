package com.atlasglobe.app.ui.screens.home
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.ui.draw.clip

import android.net.Uri
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.VideoView
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.atlasglobe.app.data.FeedRepo
import com.atlasglobe.app.data.Post
import com.atlasglobe.app.data.Profile
import com.atlasglobe.app.ui.components.Avatar
import com.atlasglobe.app.ui.components.Text
import com.atlasglobe.app.ui.theme.Atlas
import com.atlasglobe.app.data.Api
import com.atlasglobe.app.ui.components.rememberLocalBitmap
import com.atlasglobe.app.ui.components.timeAgo
import com.atlasglobe.app.ui.screens.register.LineField
import com.atlasglobe.app.ui.screens.register.WhiteButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.draw.rotate
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

private val Love = Color(0xFFFF3B5C)

/** Vidéos en plein écran : on glisse vers le haut pour la suivante. Onglets Suivis / Pour toi. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoFeedScreen(me: Profile, onBack: () -> Unit, onOpenProfile: (String) -> Unit) {
    var tab by remember { mutableIntStateOf(1) }       // 0 Suivis, 1 Pour toi, 2 Actualités, 3 Atlas Originals
    var query by remember { mutableStateOf("") }
    val all = FeedRepo.posts.filter { it.kind == "video" && (it.mediaPath != null || it.mediaUrl != null) }
    val list = (if (tab == 0) all.filter { it.authorId in FeedRepo.following || it.authorId == me.atlasId } else all)
        .filter { query.isBlank() || it.text.contains(query, true) || it.authorName.contains(query, true) }

    if (tab == 2) { NewsTab(query, { query = it }, onBack); return }
    if (tab == 3) { OriginalsTab(onBack); return }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (list.isEmpty()) Text(if (tab == 0) "Les vidéos des personnes que vous suivez apparaîtront ici." else "Aucune vidéo pour le moment.",
            color = Atlas.Grey, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(40.dp))
        else key(tab, query) {
            val pager = rememberPagerState(pageCount = { list.size })
            VerticalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
                VideoPage(list[page], pager.currentPage == page, me.atlasId, onOpenProfile)
            }
        }
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour", tint = Color.White, modifier = Modifier.size(28.dp).clickable { onBack() })
                Spacer(Modifier.weight(1f))
                listOf("Suivis" to 0, "Pour toi" to 1, "Actualités" to 2, "Originals" to 3).forEach { (label, i) ->
                    Column(Modifier.padding(horizontal = 10.dp).clickable { tab = i }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(label, color = if (tab == i) Color.White else Color(0xB3FFFFFF), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Box(Modifier.padding(top = 4.dp).width(20.dp).height(2.dp).background(if (tab == i) Color.White else Color.Transparent))
                    }
                }
                Spacer(Modifier.weight(1f)); Spacer(Modifier.size(28.dp))
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0x33000000)).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Search, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                androidx.compose.foundation.text.BasicTextField(value = query, onValueChange = { query = it.take(60) },
                    textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 13.sp), cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White),
                    decorationBox = { inner -> if (query.isEmpty()) Text("Rechercher une vidéo…", color = Color(0x99FFFFFF), fontSize = 13.sp); inner() }, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** Présentation compacte façon fil d'actualités : image/vignette à droite, titre et texte à gauche. Alimentée par les publications (texte, image, vidéo). */
@Composable
private fun NewsTab(query: String, onQuery: (String) -> Unit, onBack: () -> Unit) {
    val posts = FeedRepo.posts.filter { !it.official && (query.isBlank() || it.text.contains(query, true) || it.authorName.contains(query, true)) }
    Column(Modifier.fillMaxSize().background(Atlas.Black).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour", tint = Color.White, modifier = Modifier.size(26.dp).clickable { onBack() })
            Spacer(Modifier.width(14.dp)); Text("Actualités", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        LazyRowSearch(query, onQuery)
        androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f)) {
            items(posts, key = { it.id }) { p ->
                var expanded by remember(p.id) { mutableStateOf(false) }
                Column(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text(if (p.text.isNotBlank()) p.text else p.authorName, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = if (expanded) Int.MAX_VALUE else 3)
                            Spacer(Modifier.height(6.dp))
                            Text(p.authorName + " · " + timeAgo(p.createdAt), color = Atlas.Grey, fontSize = 11.sp)
                        }
                        val thumb by rememberLocalBitmap(p.mediaPath, 200)
                        thumb?.let { Image(it.asImageBitmap(), null, Modifier.padding(start = 10.dp).size(78.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop) }
                    }
                    if (p.text.length > 120) Text(if (expanded) "Voir moins" else "Voir plus", color = Atlas.Grey, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                }
                Divider(color = Atlas.Line)
            }
        }
    }
}
@Composable private fun LazyRowSearch(query: String, onQuery: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.06f)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Search, null, tint = Atlas.Grey, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
        androidx.compose.foundation.text.BasicTextField(value = query, onValueChange = onQuery, textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 13.sp),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White), modifier = Modifier.weight(1f))
    }
}

// ============================================================ Atlas Originals : séries publiées uniquement depuis le panel admin
private data class OrigSeries(val id: Int, val title: String, val bio: String, val poster: String?, val price: Double, val currency: String, val episodes: Int)
private data class OrigEpisode(val id: Int, val idx: Int, val label: String, val media: String?, val duration: Double, val thumb: String?)

@Composable
private fun OriginalsTabOld(onBack: () -> Unit) {
    var list by remember { mutableStateOf<List<OrigSeries>>(emptyList()) }
    var open by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(Unit) { list = withContext(Dispatchers.IO) { fetchOriginals() } }
    if (open != null) { OriginalsDetail(open!!) { open = null }; return }
    Column(Modifier.fillMaxSize().background(Atlas.Black).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour", tint = Color.White, modifier = Modifier.size(26.dp).clickable { onBack() })
            Spacer(Modifier.width(14.dp)); Text("Atlas Originals", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        if (list.isEmpty()) Text("Rien de publié pour le moment.", color = Atlas.Grey, fontSize = 14.sp, modifier = Modifier.padding(30.dp))
        androidx.compose.foundation.lazy.LazyColumn {
            items(list, key = { it.id }) { s ->
                Row(Modifier.fillMaxWidth().clickable { open = s.id }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.padding(end = 14.dp).weight(1f)) {
                        Text(s.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text(s.bio, color = Atlas.Grey, fontSize = 12.sp, maxLines = 3, modifier = Modifier.padding(top = 4.dp))
                        Text(s.episodes.toString() + " épisode(s) · Téléchargement " + "%.0f".format(s.price) + " " + s.currency, color = Atlas.Grey, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                    }
                    val bmp by rememberLocalBitmap(remoteMediaPath(s.poster), 160)
                    Box(Modifier.size(width = 100.dp, height = 130.dp).clip(RoundedCornerShape(10.dp)).background(Atlas.Card)) {
                        bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    }
                }
                Divider(color = Atlas.Line)
            }
        }
    }
}

@Composable
private fun OriginalsDetailOld(seriesId: Int, onBack: () -> Unit) {
    var series by remember { mutableStateOf<OrigSeries?>(null) }
    var unlocked by remember { mutableStateOf(false) }
    var episodes by remember { mutableStateOf<List<OrigEpisode>>(emptyList()) }
    var playing by remember { mutableStateOf<OrigEpisode?>(null) }
    val scope = rememberCoroutineScope(); val ctx = LocalContext.current
    LaunchedEffect(seriesId) { val (s, u, eps) = withContext(Dispatchers.IO) { fetchOriginalsDetail(seriesId) }; series = s; unlocked = u; episodes = eps }
    Column(Modifier.fillMaxSize().background(Atlas.Black).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour", tint = Color.White, modifier = Modifier.size(26.dp).clickable { onBack() })
            Spacer(Modifier.width(14.dp)); Text(series?.title ?: "", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        series?.let { s -> Text(s.bio, color = Atlas.Grey, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp)) }
        Spacer(Modifier.height(10.dp))
        androidx.compose.foundation.lazy.grid.LazyVerticalGrid(columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(2), modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            gridItems(episodes, key = { it.id }) { ep ->
                Column(Modifier.clickable(enabled = ep.media != null) { playing = ep }) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(Atlas.Card)) {
                        val bmp by rememberLocalBitmap(remoteMediaPath(ep.thumb ?: series?.poster), 300)
                        bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        Box(Modifier.align(Alignment.Center).size(38.dp).clip(CircleShape).background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                            Icon(if (unlocked) Icons.Filled.PlayArrow else Icons.Filled.Lock, null, tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                        if (ep.duration > 0) Text(fmtDur(ep.duration), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xAA000000)).padding(horizontal = 4.dp, vertical = 1.dp))
                    }
                    Column(Modifier.padding(top = 6.dp)) {
                        Text(ep.label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
                        Text("Atlas Globe", color = Atlas.Grey, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
        if (!unlocked) series?.let { s ->
            Column(Modifier.padding(16.dp)) {
                Text("Lecture gratuite. Le téléchargement coûte " + "%.0f".format(s.price) + " " + s.currency + " pour toute la série.", color = Atlas.Grey, fontSize = 12.sp)
                Spacer(Modifier.height(10.dp))
                WhiteButton("Payer pour télécharger", true) { scope.launch { withContext(Dispatchers.IO) { Api.signed("POST", "/v1/originals/$seriesId/pay", JSONObject()) } } }
            }
        }
    }
    playing?.media?.let { m -> OriginalsPlayer(remoteMediaPath(m) ?: return@let) { playing = null } }
}
private fun fmtDur(d: Double): String { val s = d.toInt(); return "%d:%02d".format(s / 60, s % 60) }
private val AcGreenOriginals = com.atlasglobe.app.ui.screens.connect.AcGreen

@Composable
private fun EndOfVideoCardOld(authorName: String) {
    val rot by rememberInfiniteTransition(label = "wm").animateFloat(0f, 360f,
        animationSpec = infiniteRepeatable(androidx.compose.animation.core.tween(3000, easing = androidx.compose.animation.core.LinearEasing)), label = "wm")
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Vidéo produite par", color = Color.White, fontSize = 13.sp)
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Filled.Public, null, tint = Color.White, modifier = Modifier.size(22.dp).rotate(rot))
            }
            Text("ATLAS GLOBE", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 2.dp))
            Spacer(Modifier.height(10.dp))
            Text(authorName, color = Atlas.Grey, fontSize = 13.sp)
        }
    }
}


@Composable
private fun OriginalsPlayer(path: String, authorName: String = "Atlas Globe", onClose: () -> Unit) {
    var ended by remember { mutableStateOf(false) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (ended) EndOfVideoCard(authorName) else AndroidView(modifier = Modifier.fillMaxSize(), factory = { c ->
                val v = VideoView(c); v.setVideoURI(Uri.fromFile(File(path))); v.setOnPreparedListener { it.start() }
                v.setOnCompletionListener { ended = true }; v
            })
            Icon(Icons.Filled.Close, "Fermer", tint = Color.White, modifier = Modifier.statusBarsPadding().padding(16.dp).size(28.dp).clickable { onClose() })
        }
    }
}

private fun remoteMediaPath(name: String?): String? {
    if (name.isNullOrEmpty()) return null
    val f = File(com.atlasglobe.app.sync.ServerSync.remoteFile(name) ?: return null); return f.absolutePath
}
private fun downloadEpisode(ctx: android.content.Context, ep: OrigEpisode) {
    val url = Api.SERVER_URL + "/media/" + ep.media
    runCatching {
        val dm = ctx.getSystemService(android.content.Context.DOWNLOAD_SERVICE) as android.app.DownloadManager
        dm.enqueue(android.app.DownloadManager.Request(Uri.parse(url)).setTitle("Atlas Originals").setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_MOVIES, "Atlas/${ep.label}.mp4"))
    }
}
private fun fetchOriginals(): List<OrigSeries> {
    val r = Api.signed("GET", "/v1/originals", null); val a = r.json?.optJSONArray("series") ?: return emptyList()
    return (0 until a.length()).map { i -> val o = a.getJSONObject(i)
        OrigSeries(o.getInt("id"), o.getString("title"), o.optString("bio"), o.optString("poster").takeIf { it.isNotEmpty() && it != "null" }, o.optDouble("price", 0.0), o.optString("currency"), o.optInt("episodes")) }
}
private fun fetchOriginalsDetail(id: Int): Triple<OrigSeries?, Boolean, List<OrigEpisode>> {
    val r = Api.signed("GET", "/v1/originals/$id", null); val o = r.json ?: return Triple(null, false, emptyList())
    val s = o.optJSONObject("series") ?: return Triple(null, false, emptyList())
    val series = OrigSeries(s.getInt("id"), s.getString("title"), s.optString("bio"), s.optString("poster").takeIf { it.isNotEmpty() && it != "null" }, s.optDouble("price", 0.0), s.optString("currency"), 0)
    val eps = o.optJSONArray("episodes") ?: org.json.JSONArray()
    val list = (0 until eps.length()).map { i -> val e = eps.getJSONObject(i)
        OrigEpisode(e.getInt("id"), e.optInt("idx"), e.getString("label"), e.optString("media").takeIf { it.isNotEmpty() && it != "null" },
            e.optDouble("duration", 0.0), e.optString("thumb").takeIf { it.isNotEmpty() && it != "null" }) }
    return Triple(series, s.optBoolean("unlocked"), list)
}

@Composable
private fun VideoPage(p: Post, active: Boolean, myId: String, onOpenProfile: (String) -> Unit) {
    val uri = remember(p.id) { p.mediaPath?.let { Uri.fromFile(File(it)) } ?: p.mediaUrl?.let { Uri.parse(it) } }
    var view by remember { mutableStateOf<VideoView?>(null) }
    var paused by remember { mutableStateOf(false) }
    val wantPlay by rememberUpdatedState(active && !paused)
    LaunchedEffect(wantPlay, view) { val v = view; if (v != null) { if (wantPlay) v.start() else v.pause() } }
    val following = p.authorId in FeedRepo.following
    var ended by remember(p.id) { mutableStateOf(false) }
    var showC by remember(p.id) { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Color.Black).clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { paused = !paused }) {
        if (ended) EndOfVideoCard(p.authorName)
        else if (uri != null) AndroidView(modifier = Modifier.fillMaxSize(), factory = { c ->
            FrameLayout(c).apply {
                val v = VideoView(c)
                addView(v, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER))
                v.setVideoURI(uri)
                v.setOnPreparedListener { mp -> mp.isLooping = false; if (wantPlay) v.start() }
                v.setOnCompletionListener { ended = true }
                view = v
            }
        })
        if (showC) CommentsDialog(p.id) { showC = false }
        if (paused && !ended) Icon(Icons.Filled.PlayArrow, "Lecture", tint = Color(0xCCFFFFFF), modifier = Modifier.align(Alignment.Center).size(84.dp))

        // Colonne de droite : auteur, j'aime, enregistrer, télécharger
        Column(Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 70.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Box(contentAlignment = Alignment.BottomCenter) {
                Box(Modifier.padding(bottom = 10.dp).clickable { onOpenProfile(p.authorId) }) { Avatar(p.authorName, p.authorPhoto, 52.dp) }
                if (p.authorId != myId && !following) Box(Modifier.size(22.dp).background(Love, CircleShape).clickable { FeedRepo.toggleFollow(p.authorId) }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Add, "Suivre", tint = Color.White, modifier = Modifier.size(16.dp)) }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(if (p.likedByMe) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, "J'aime", tint = if (p.likedByMe) Love else Color.White,
                    modifier = Modifier.size(38.dp).clickable { FeedRepo.toggleLike(p.id) })
                Text("${p.likes}", color = Color.White, fontSize = 13.sp)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(if (p.saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder, "Enregistrer", tint = Color.White,
                    modifier = Modifier.size(36.dp).clickable { FeedRepo.toggleSave(p.id) })
                Text(if (p.saved) "Enregistré" else "Enregistrer", color = Color.White, fontSize = 11.sp)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Outlined.ChatBubbleOutline, "Commentaires", tint = Color.White, modifier = Modifier.size(34.dp).clickable { showC = true })
                Text(if (p.comments > 0) "${p.comments}" else "Commenter", color = Color.White, fontSize = 11.sp)
            }
            val ctx = androidx.compose.ui.platform.LocalContext.current
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.Download, "Télécharger", tint = Color.White, modifier = Modifier.size(36.dp).clickable { downloadVideo(ctx, p) })
                Text("Télécharger", color = Color.White, fontSize = 11.sp)
            }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(start = 14.dp, end = 90.dp, bottom = 40.dp)) {
            Text(p.authorName, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            if (p.text.isNotBlank()) Text(p.text, color = Color.White, fontSize = 14.sp, maxLines = 3, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

private fun downloadVideo(ctx: android.content.Context, p: Post) {
    val u = p.mediaUrl
    if (u == null) { android.widget.Toast.makeText(ctx, "Cette vidéo est déjà sur votre téléphone", android.widget.Toast.LENGTH_SHORT).show(); return }
    runCatching {
        val dm = ctx.getSystemService(android.content.Context.DOWNLOAD_SERVICE) as android.app.DownloadManager
        dm.enqueue(android.app.DownloadManager.Request(Uri.parse(u)).setTitle("Atlas").setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_MOVIES, "Atlas/Atlas_${System.currentTimeMillis()}.mp4"))
        android.widget.Toast.makeText(ctx, "Téléchargement de la vidéo lancé", android.widget.Toast.LENGTH_SHORT).show()
    }
}


// ===================== NOUVEAU : filigrane de fin, Originals façon YouTube, paiement par vidéo =====================
@Composable
private fun EndOfVideoCard(authorName: String) {
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(horizontalAlignment = Alignment.End) {
                Text("Vidéo produite par", color = Color.White, fontSize = 17.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Serif)
                Text("ATLAS GLOBE", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = androidx.compose.ui.text.font.FontFamily.Serif)
                Spacer(Modifier.height(6.dp))
                Box(Modifier.width(190.dp).height(1.dp).background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.Transparent, Color.White, Color.Transparent))))
            }
            Spacer(Modifier.width(10.dp))
            Box(Modifier.width(1.dp).height(56.dp).background(Color.White))
            Spacer(Modifier.width(10.dp))
            androidx.compose.foundation.Canvas(Modifier.size(70.dp)) {
                val c = center; val r = size.minDimension * 0.38f
                val st = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f)
                drawCircle(Color.White, r, c, style = st)
                for (k in listOf(0.35f, 0.7f)) drawOval(Color.White, androidx.compose.ui.geometry.Offset(c.x - r * k, c.y - r), androidx.compose.ui.geometry.Size(2 * r * k, 2 * r), style = st)
                drawLine(Color.White, androidx.compose.ui.geometry.Offset(c.x, c.y - r), androidx.compose.ui.geometry.Offset(c.x, c.y + r), 2f)
                for (k in listOf(-0.5f, 0f, 0.5f)) {
                    val y = c.y + r * k; val h = Math.sqrt((1 - k * k).toDouble()).toFloat() * r
                    drawLine(Color.White, androidx.compose.ui.geometry.Offset(c.x - h, y), androidx.compose.ui.geometry.Offset(c.x + h, y), 2f)
                }
                rotate(-20f, c) { drawOval(Color.White, androidx.compose.ui.geometry.Offset(c.x - r * 1.4f, c.y - r * 0.28f), androidx.compose.ui.geometry.Size(2.8f * r, 0.56f * r), style = st) }
            }
        }
    }
}

private data class OrigEp2(val id: Int, val label: String, val media: String?, val duration: Double, val thumb: String?, val unlocked: Boolean)

@Composable
private fun RemoteThumb(name: String?, fallback: String?, modifier: Modifier) {
    val path by androidx.compose.runtime.produceState<String?>(null, name, fallback) { value = withContext(Dispatchers.IO) { remoteMediaPath(name ?: fallback) } }
    val bmp by rememberLocalBitmap(path, 480)
    Box(modifier.background(Atlas.Card)) { bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
}

@Composable
private fun OriginalsTab(onBack: () -> Unit) {
    var list by remember { mutableStateOf<List<OrigSeries>>(emptyList()) }
    var open by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(Unit) { list = withContext(Dispatchers.IO) { fetchOriginals() } }
    if (open != null) { OriginalsDetail(open!!) { open = null }; return }
    Column(Modifier.fillMaxSize().background(Atlas.Black).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour", tint = Color.White, modifier = Modifier.size(26.dp).clickable { onBack() })
            Spacer(Modifier.width(14.dp)); Text("Atlas Originals", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        if (list.isEmpty()) Text("Rien de publié pour le moment.", color = Atlas.Grey, fontSize = 14.sp, modifier = Modifier.padding(30.dp))
        androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f)) {
            items(list, key = { it.id }) { s ->
                Column(Modifier.fillMaxWidth().clickable { open = s.id }.padding(bottom = 18.dp)) {
                    RemoteThumb(s.poster, null, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                    Text(s.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp))
                    Text(s.episodes.toString() + " vidéo(s) · 100 CDF par vidéo", color = Atlas.Grey, fontSize = 12.sp, modifier = Modifier.padding(start = 14.dp, top = 2.dp))
                }
            }
        }
    }
}

@Composable
private fun OriginalsDetail(seriesId: Int, onBack: () -> Unit) {
    var series by remember { mutableStateOf<OrigSeries?>(null) }
    var eps by remember { mutableStateOf<List<OrigEp2>>(emptyList()) }
    var selected by remember { mutableStateOf(setOf<Int>()) }
    var msg by remember { mutableStateOf("") }
    var playPath by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope(); val ctx = LocalContext.current
    fun reload() { scope.launch { val (s, e) = withContext(Dispatchers.IO) { fetchOrigDetail2(seriesId) }; series = s; eps = e; selected = selected.filter { id -> e.any { it.id == id && !it.unlocked } }.toSet() } }
    LaunchedEffect(seriesId) { reload() }
    val locked = eps.count { !it.unlocked }
    Column(Modifier.fillMaxSize().background(Atlas.Black).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour", tint = Color.White, modifier = Modifier.size(26.dp).clickable { onBack() })
            Spacer(Modifier.width(14.dp)); Text(series?.title ?: "", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("Actualiser", color = Atlas.Grey, fontSize = 13.sp, modifier = Modifier.clickable { reload() })
        }
        androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f)) {
            items(eps, key = { it.id }) { ep ->
                Column(Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clickable {
                        if (ep.unlocked && ep.media != null) {
                            scope.launch { msg = "Chargement…"; val p = withContext(Dispatchers.IO) { remoteMediaPath(ep.media) }; msg = if (p == null) "Vidéo indisponible, réessayez." else ""; playPath = p }
                        } else selected = if (ep.id in selected) selected - ep.id else selected + ep.id
                    }) {
                        RemoteThumb(ep.thumb, series?.poster, Modifier.fillMaxSize())
                        if (!ep.unlocked) {
                            Box(Modifier.fillMaxSize().background(Color(0x66000000)))
                            Box(Modifier.align(Alignment.Center).size(46.dp).clip(CircleShape).background(Color(0x99000000)), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Lock, null, tint = Color.White, modifier = Modifier.size(24.dp)) }
                            Box(Modifier.align(Alignment.TopEnd).padding(10.dp).size(26.dp).clip(CircleShape).background(if (ep.id in selected) Color(0xFF2ECC71) else Color(0x66FFFFFF)), contentAlignment = Alignment.Center) {
                                if (ep.id in selected) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        } else {
                            Box(Modifier.align(Alignment.Center).size(46.dp).clip(CircleShape).background(Color(0x99000000)), contentAlignment = Alignment.Center) { Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(28.dp)) }
                        }
                        if (ep.duration > 0) Text(fmtDur(ep.duration), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xAA000000)).padding(horizontal = 4.dp, vertical = 1.dp))
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(ep.label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
                            Text("Atlas Globe", color = Atlas.Grey, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
                        }
                        if (ep.unlocked) Text("Télécharger", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { downloadEp2(ctx, ep) })
                    }
                }
            }
        }
        if (msg.isNotEmpty()) Text(msg, color = Atlas.Grey, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        if (locked > 0) Column(Modifier.padding(16.dp)) {
            if (selected.isEmpty()) Text("Touchez les vidéos verrouillées pour les choisir. 100 CDF par vidéo, un seul paiement.", color = Atlas.Grey, fontSize = 12.sp)
            else {
                Text(selected.size.toString() + " vidéo(s) choisie(s)", color = Atlas.Grey, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                WhiteButton("Payer " + (selected.size * 100) + " CDF", true) {
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { Api.signed("POST", "/v1/originals/$seriesId/pay", JSONObject().put("episodes", org.json.JSONArray(selected.toList()))) }
                        if (r.ok) { msg = "Commande envoyée. Payez dans votre messagerie Atlas, puis touchez Actualiser : les cadenas disparaîtront."; selected = emptySet() }
                        else msg = "Erreur, réessayez."
                    }
                }
            }
        }
    }
    playPath?.let { p -> OriginalsPlayer(p) { playPath = null } }
}

private fun fetchOrigDetail2(id: Int): Pair<OrigSeries?, List<OrigEp2>> {
    val r = Api.signed("GET", "/v1/originals/$id", null); val o = r.json ?: return Pair(null, emptyList())
    val s = o.optJSONObject("series") ?: return Pair(null, emptyList())
    val series = OrigSeries(s.getInt("id"), s.getString("title"), s.optString("bio"), s.optString("poster").takeIf { it.isNotEmpty() && it != "null" }, s.optDouble("price", 0.0), s.optString("currency"), 0)
    val a = o.optJSONArray("episodes") ?: org.json.JSONArray()
    val list = (0 until a.length()).map { i ->
        val e = a.getJSONObject(i)
        OrigEp2(e.getInt("id"), e.optString("label"), e.optString("media").takeIf { it.isNotEmpty() && it != "null" }, e.optDouble("duration", 0.0),
            e.optString("thumb").takeIf { it.isNotEmpty() && it != "null" }, e.optBoolean("unlocked", false))
    }
    return Pair(series, list)
}

private fun downloadEp2(ctx: android.content.Context, ep: OrigEp2) {
    val m = ep.media ?: return
    runCatching {
        val dm = ctx.getSystemService(android.content.Context.DOWNLOAD_SERVICE) as android.app.DownloadManager
        dm.enqueue(android.app.DownloadManager.Request(Uri.parse(Api.SERVER_URL + "/media/" + m)).setTitle("Atlas Originals")
            .setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_MOVIES, "Atlas/${ep.label}.mp4"))
    }
}
