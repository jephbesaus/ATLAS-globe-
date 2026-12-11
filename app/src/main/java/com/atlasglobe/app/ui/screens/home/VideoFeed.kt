package com.atlasglobe.app.ui.screens.home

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
import java.io.File

private val Love = Color(0xFFFF3B5C)

/** Vidéos en plein écran : on glisse vers le haut pour la suivante. Onglets Suivis / Pour toi. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoFeedScreen(me: Profile, onBack: () -> Unit, onOpenProfile: (String) -> Unit) {
    var tab by remember { mutableIntStateOf(1) }
    val all = FeedRepo.posts.filter { it.kind == "video" && (it.mediaPath != null || it.mediaUrl != null) }
    val list = if (tab == 0) all.filter { it.authorId in FeedRepo.following || it.authorId == me.atlasId } else all
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (list.isEmpty()) Text(if (tab == 0) "Les vidéos des personnes que vous suivez apparaîtront ici." else "Aucune vidéo pour le moment.",
            color = Atlas.Grey, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(40.dp))
        else key(tab) {
            val pager = rememberPagerState(pageCount = { list.size })
            VerticalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
                VideoPage(list[page], pager.currentPage == page, me.atlasId, onOpenProfile)
            }
        }
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour", tint = Color.White, modifier = Modifier.size(28.dp).clickable { onBack() })
            Spacer(Modifier.weight(1f))
            listOf("Suivis" to 0, "Pour toi" to 1).forEach { (label, i) ->
                Column(Modifier.padding(horizontal = 14.dp).clickable { tab = i }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(label, color = if (tab == i) Color.White else Color(0xB3FFFFFF), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Box(Modifier.padding(top = 4.dp).width(26.dp).height(2.dp).background(if (tab == i) Color.White else Color.Transparent))
                }
            }
            Spacer(Modifier.weight(1f)); Spacer(Modifier.size(28.dp))
        }
    }
}

@Composable
private fun VideoPage(p: Post, active: Boolean, myId: String, onOpenProfile: (String) -> Unit) {
    val uri = remember(p.id) { p.mediaPath?.let { Uri.fromFile(File(it)) } ?: p.mediaUrl?.let { Uri.parse(it) } }
    var view by remember { mutableStateOf<VideoView?>(null) }
    var paused by remember { mutableStateOf(false) }
    val wantPlay by rememberUpdatedState(active && !paused)
    LaunchedEffect(wantPlay, view) { val v = view; if (v != null) { if (wantPlay) v.start() else v.pause() } }
    val following = p.authorId in FeedRepo.following

    Box(Modifier.fillMaxSize().background(Color.Black).clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { paused = !paused }) {
        if (uri != null) AndroidView(modifier = Modifier.fillMaxSize(), factory = { c ->
            FrameLayout(c).apply {
                val v = VideoView(c)
                addView(v, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER))
                v.setVideoURI(uri)
                v.setOnPreparedListener { mp -> mp.isLooping = true; if (wantPlay) v.start() }
                view = v
            }
        })
        if (paused) Icon(Icons.Filled.PlayArrow, "Lecture", tint = Color(0xCCFFFFFF), modifier = Modifier.align(Alignment.Center).size(84.dp))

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
