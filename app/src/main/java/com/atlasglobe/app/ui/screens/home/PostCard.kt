package com.atlasglobe.app.ui.screens.home
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.verticalScroll

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import com.atlasglobe.app.ui.components.Text
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atlasglobe.app.data.FeedRepo
import com.atlasglobe.app.data.ImageUtil
import com.atlasglobe.app.data.Post
import com.atlasglobe.app.ui.components.Avatar
import com.atlasglobe.app.ui.components.rememberLocalBitmap
import com.atlasglobe.app.ui.components.timeAgo
import com.atlasglobe.app.ui.theme.Atlas
import com.atlasglobe.app.data.Api
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private val LoveRed = Color(0xFFFF3B5C)
private val viewedCache = HashSet<String>()

@Composable
fun PostCard(post: Post, myId: String, following: Boolean, onOpenVideo: () -> Unit = {}, onOpenProfile: (String) -> Unit = {}, onOpenImage: () -> Unit) {
    val ctx = LocalContext.current
    val own = post.authorId == myId
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showComments by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(post.id) {
        if (post.synced && !post.official && viewedCache.add(post.id)) withContext(Dispatchers.IO) { runCatching { Api.signed("POST", "/v1/post/view", JSONObject().put("post", post.id)) } }
    }
    val imgs = if (post.kind == "image") listOfNotNull(post.mediaPath) + post.media2 else emptyList()

    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        // En-tête : photo, nom (touchez pour voir le profil), suivre, menu
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clickable(enabled = !post.official) { onOpenProfile(post.authorId) }, verticalAlignment = Alignment.CenterVertically) {
                Avatar(post.authorName, post.authorPhoto, 40.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(post.authorName, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
                        if (post.official || post.cert > 0 || (own && com.atlasglobe.app.settings.SettingsStore.certLevel > 0)) { Spacer(Modifier.width(4.dp))
                            Icon(Icons.Filled.Verified, "Compte officiel", tint = Color.White, modifier = Modifier.size(16.dp)) }
                    }
                    Text(timeAgo(post.createdAt) + if (!post.synced) "  ·  en attente d'envoi" else "", color = Atlas.Grey, fontSize = 12.sp)
                }
            }
            if (!own && !post.official) {
                Box(Modifier.border(1.dp, if (following) Atlas.Grey else Color.White, RoundedCornerShape(4.dp))
                    .clickable { FeedRepo.toggleFollow(post.authorId) }.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Text(if (following) "Abonné" else "Suivre", color = if (following) Atlas.Grey else Color.White, fontSize = 12.sp)
                }
            }
            Box {
                Icon(Icons.Filled.MoreVert, "Options", tint = Color.White, modifier = Modifier.padding(start = 6.dp).size(26.dp).clickable { menu = true })
                DropdownMenu(menu, { menu = false }, modifier = Modifier.background(Atlas.Card)) {
                    if (own) {
                        DropdownMenuItem(text = { Text("Supprimer", color = Atlas.Alert) }, onClick = { menu = false; confirmDelete = true })
                    } else {
                        DropdownMenuItem(text = { Text("Télécharger", color = Color.White) }, onClick = { menu = false; download(ctx, post) })
                        DropdownMenuItem(text = { Text(if (post.saved) "Retirer des enregistrés" else "Enregistrer", color = Color.White) },
                            onClick = { menu = false; FeedRepo.toggleSave(post.id) })
                        DropdownMenuItem(text = { Text("Republier", color = Color.White) }, onClick = {
                            menu = false; FeedRepo.repost(post.id)
                            Toast.makeText(ctx, "Publication republiée", Toast.LENGTH_SHORT).show()
                        })
                    }
                }
            }
        }

        post.repostFrom?.let { Text("Republié de $it", color = Atlas.Grey, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 14.dp)) }

        if (imgs.isNotEmpty()) ImageGrid(imgs, onOpenImage)
        if (post.kind == "video") VideoThumb(post, onOpenVideo)

        if (post.text.isNotBlank()) Text(post.text, color = Color.White, fontSize = if (post.kind == "text") 17.sp else 15.sp,
            lineHeight = 22.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))

        // Actions : j'aime (cœur), télécharger, enregistrer
        Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (post.likedByMe) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, "J'aime",
                tint = if (post.likedByMe) LoveRed else Color.White, modifier = Modifier.size(28.dp).clickable { FeedRepo.toggleLike(post.id) })
            if (post.likes > 0) Text("  ${post.likes}", color = Color.White, fontSize = 14.sp)
            Spacer(Modifier.width(22.dp))
            Icon(Icons.Outlined.ChatBubbleOutline, "Commentaires", tint = Color.White, modifier = Modifier.size(24.dp).clickable { showComments = true })
            if (post.comments > 0) Text("  ${post.comments}", color = Color.White, fontSize = 14.sp)
            Spacer(Modifier.width(22.dp))
            Icon(Icons.Outlined.Share, "Partager", tint = Color.White, modifier = Modifier.size(24.dp).clickable { sharePost(ctx, post) })
            if (post.kind == "image" || post.kind == "video") {
                Spacer(Modifier.width(22.dp))
                Icon(Icons.Filled.Download, "Télécharger", tint = Color.White, modifier = Modifier.size(26.dp).clickable { download(ctx, post) })
            }
            Spacer(Modifier.weight(1f))
            Icon(if (post.saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder, "Enregistrer",
                tint = Color.White, modifier = Modifier.size(26.dp).clickable { FeedRepo.toggleSave(post.id) })
        }
        if (post.views > 0) Text(post.views.toString() + " vue" + (if (post.views > 1) "s" else ""), color = Atlas.Grey, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 14.dp))
        Divider(color = Atlas.Line, modifier = Modifier.padding(top = 8.dp))
    }

    if (showComments) CommentsDialog(post.id) { showComments = false }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false }, containerColor = Atlas.Card,
        title = { Text("Supprimer cette publication ?", color = Color.White) },
        text = { Text("Elle sera retirée définitivement.", color = Atlas.Grey) },
        confirmButton = { TextButton({ confirmDelete = false; FeedRepo.deletePost(post.id) }) { Text("Supprimer", color = Atlas.Alert) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Annuler", color = Color.White) } })
}

/** Enregistre les photos dans la galerie, ou lance le téléchargement de la vidéo. */
private fun download(ctx: Context, p: Post) {
    if (p.kind == "image") {
        val all = listOfNotNull(p.mediaPath) + p.media2
        val ok = all.count { ImageUtil.saveToGallery(ctx, it) }
        Toast.makeText(ctx, if (ok > 0) "$ok photo(s) enregistrée(s) dans la galerie" else "Échec de l'enregistrement", Toast.LENGTH_SHORT).show()
    } else if (p.kind == "video") {
        val u = p.mediaUrl
        if (u == null) Toast.makeText(ctx, "Cette vidéo est déjà sur votre téléphone", Toast.LENGTH_SHORT).show()
        else runCatching {
            val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.enqueue(DownloadManager.Request(Uri.parse(u)).setTitle("Atlas").setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_MOVIES, "Atlas/Atlas_${System.currentTimeMillis()}.mp4"))
            Toast.makeText(ctx, "Téléchargement de la vidéo lancé", Toast.LENGTH_SHORT).show()
        }.onFailure { Toast.makeText(ctx, "Téléchargement impossible", Toast.LENGTH_SHORT).show() }
    } else Toast.makeText(ctx, "Rien à télécharger", Toast.LENGTH_SHORT).show()
}

@Composable
private fun Cell(path: String, modifier: Modifier, more: Int = 0, onOpen: () -> Unit) {
    val bmp by rememberLocalBitmap(path, 720)
    Box(modifier.background(Atlas.Card).clickable { onOpen() }) {
        bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (more > 0) Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) {
            Text("+$more", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold) }
    }
}

/** Plusieurs photos rangées comme sur Facebook : 1 grande, 2 côte à côte, 1 + 2, 2 × 2, 2 + 3 avec « +N ». */
@Composable
private fun ImageGrid(imgs: List<String>, onOpen: () -> Unit) {
    val gap = 2.dp
    when (imgs.size) {
        1 -> {
            val bmp by rememberLocalBitmap(imgs[0])
            val b = bmp
            if (b != null) Image(b.asImageBitmap(), null,
                Modifier.fillMaxWidth().aspectRatio((b.width.toFloat() / b.height).coerceIn(0.8f, 1.5f)).clickable { onOpen() }, contentScale = ContentScale.Crop)
            else Box(Modifier.fillMaxWidth().aspectRatio(1f))
        }
        2 -> Row(Modifier.fillMaxWidth().aspectRatio(2f), horizontalArrangement = Arrangement.spacedBy(gap)) {
            imgs.forEach { Cell(it, Modifier.weight(1f).fillMaxHeight(), onOpen = onOpen) } }
        3 -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
            Cell(imgs[0], Modifier.fillMaxWidth().aspectRatio(1.7f), onOpen = onOpen)
            Row(Modifier.fillMaxWidth().aspectRatio(2f), horizontalArrangement = Arrangement.spacedBy(gap)) {
                Cell(imgs[1], Modifier.weight(1f).fillMaxHeight(), onOpen = onOpen); Cell(imgs[2], Modifier.weight(1f).fillMaxHeight(), onOpen = onOpen) } }
        4 -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
            Row(Modifier.fillMaxWidth().aspectRatio(2f), horizontalArrangement = Arrangement.spacedBy(gap)) {
                Cell(imgs[0], Modifier.weight(1f).fillMaxHeight(), onOpen = onOpen); Cell(imgs[1], Modifier.weight(1f).fillMaxHeight(), onOpen = onOpen) }
            Row(Modifier.fillMaxWidth().aspectRatio(2f), horizontalArrangement = Arrangement.spacedBy(gap)) {
                Cell(imgs[2], Modifier.weight(1f).fillMaxHeight(), onOpen = onOpen); Cell(imgs[3], Modifier.weight(1f).fillMaxHeight(), onOpen = onOpen) } }
        else -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
            Row(Modifier.fillMaxWidth().aspectRatio(2f), horizontalArrangement = Arrangement.spacedBy(gap)) {
                Cell(imgs[0], Modifier.weight(1f).fillMaxHeight(), onOpen = onOpen); Cell(imgs[1], Modifier.weight(1f).fillMaxHeight(), onOpen = onOpen) }
            Row(Modifier.fillMaxWidth().aspectRatio(3f), horizontalArrangement = Arrangement.spacedBy(gap)) {
                Cell(imgs[2], Modifier.weight(1f).fillMaxHeight(), onOpen = onOpen); Cell(imgs[3], Modifier.weight(1f).fillMaxHeight(), onOpen = onOpen)
                Cell(imgs[4], Modifier.weight(1f).fillMaxHeight(), more = imgs.size - 5, onOpen = onOpen) } }
    }
}

/** Lien à partager : ouvre l'application si elle est installée, sinon la page de téléchargement. */
private fun sharePost(ctx: Context, p: Post) {
    val link = "https://atlasglobe.itch.io/atlas-globe?post=" + p.id
    val i = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, (if (p.text.isNotBlank()) p.text.take(140) + "\n\n" else "") + "Vu sur Atlas Globe : " + link)
    ctx.startActivity(Intent.createChooser(i, null))
}

@Composable
private fun CommentsDialog(postId: String, onDismiss: () -> Unit) {
    var list by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun load() { scope.launch { val r = withContext(Dispatchers.IO) { Api.signed("GET", "/v1/comments/$postId", null) }
        val a = r.json?.optJSONArray("comments"); list = if (a == null) emptyList() else (0 until a.length()).map { i -> val o = a.getJSONObject(i); o.optString("author_name") to o.optString("text") } } }
    LaunchedEffect(Unit) { load() }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.8f).clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).background(Atlas.Card).padding(16.dp)) {
            Text("Commentaires", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Spacer(Modifier.height(10.dp))
            Column(Modifier.weight(1f, fill = false).heightIn(min = 240.dp, max = 560.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                if (list.isEmpty()) Text("Aucun commentaire pour le moment.", color = Atlas.Grey, fontSize = 13.sp)
                list.forEach { (name, txt) ->
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Text(name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(txt, color = Color.White, fontSize = 14.sp)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.text.BasicTextField(value = text, onValueChange = { text = it.take(500) }, textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White),
                    modifier = Modifier.weight(1f).background(Color.White.copy(alpha = 0.08f), androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).padding(10.dp))
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Filled.Send, "Envoyer", tint = if (text.isBlank() || busy) Atlas.Grey else Color.White, modifier = Modifier.size(26.dp).clickable(enabled = text.isNotBlank() && !busy) {
                    busy = true; val t = text; text = ""
                    scope.launch { withContext(Dispatchers.IO) { Api.signed("POST", "/v1/comments/$postId", JSONObject().put("text", t)) }; busy = false; load() }
                })
            }
        }
    }
}
