package com.atlasglobe.app.ui.screens.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.atlasglobe.app.data.FeedRepo
import com.atlasglobe.app.data.Profile
import com.atlasglobe.app.sync.ServerSync
import com.atlasglobe.app.ui.components.Avatar
import com.atlasglobe.app.ui.components.Text
import com.atlasglobe.app.ui.components.rememberLocalBitmap
import com.atlasglobe.app.ui.theme.Atlas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Profil de n'importe quelle personne : grande photo (touchez pour l'agrandir), abonnés, tout ce qu'elle a publié. */
@Composable
fun ProfileScreen(userId: String, me: Profile, onOpenPost: (String) -> Unit, onOpenStory: (String) -> Unit) {
    val own = userId == me.atlasId
    var info by remember { mutableStateOf<JSONObject?>(null) }
    var remotePhoto by remember { mutableStateOf<String?>(null) }
    var big by remember { mutableStateOf(false) }
    LaunchedEffect(userId) {
        val o = withContext(Dispatchers.IO) { ServerSync.fetchProfile(userId) }
        if (o != null) {
            val f = o.optString("photo", "").takeIf { it.isNotEmpty() && it != "null" }
            remotePhoto = if (f != null) withContext(Dispatchers.IO) { ServerSync.remoteFile(f) } else null
        }
        info = o
    }
    val posts = FeedRepo.posts.filter { it.authorId == userId && !it.official }
    val name = if (own) "${me.prenom} ${me.nom}".trim() else info?.optString("name").orEmpty().ifEmpty { posts.firstOrNull()?.authorName ?: "Profil" }
    val photo = if (own) me.photoPath else remotePhoto ?: posts.firstOrNull { it.authorPhoto != null }?.authorPhoto
    val following = userId in FeedRepo.following
    val serverFollows = info?.optBoolean("follows") ?: false
    val followers = (info?.optInt("followers") ?: 0) + (if (following && !serverFollows) 1 else if (!following && serverFollows) -1 else 0)
    val hasStory = FeedRepo.stories.any { it.authorId == userId }
    val cert = info?.optInt("cert") ?: 0

    LazyColumn(Modifier.fillMaxSize().background(Atlas.Black).statusBarsPadding()) {
        item {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.border(if (hasStory) 3.dp else 0.dp, Color.White, CircleShape).padding(if (hasStory) 4.dp else 0.dp)
                    .clickable { if (hasStory) onOpenStory(userId) else big = true }) { Avatar(name, photo, 132.dp) }
                if (hasStory) Text("Touchez la photo pour voir sa story", color = Atlas.Grey, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    if (cert > 0) { Spacer(Modifier.width(6.dp)); Icon(Icons.Filled.Verified, "Certifié", tint = Color.White, modifier = Modifier.size(20.dp)) }
                }
                val where = listOf(info?.optString("city").orEmpty(), info?.optString("country").orEmpty()).filter { it.isNotEmpty() && it != "null" }.joinToString(", ")
                if (where.isNotEmpty()) Text(where, color = Atlas.Grey, fontSize = 13.sp)
                info?.optString("bio")?.takeIf { it.isNotBlank() && it != "null" }?.let { Text(it, color = Color.White, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp)) }
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Stat(posts.size.coerceAtLeast(info?.optJSONArray("posts")?.length() ?: 0), "Publications")
                    Stat(followers.coerceAtLeast(0), "Abonnés")
                    Stat(info?.optInt("following") ?: 0, "Abonnements")
                }
                if (!own) {
                    Spacer(Modifier.height(18.dp))
                    Box(Modifier.fillMaxWidth().border(1.dp, if (following) Atlas.Grey else Color.White, RoundedCornerShape(6.dp))
                        .background(if (following) Color.Transparent else Color.White, RoundedCornerShape(6.dp))
                        .clickable { FeedRepo.toggleFollow(userId) }.padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                        Text(if (following) "Abonné" else "Suivre", color = if (following) Atlas.Grey else Color.Black, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    }
                }
            }
            HorizontalDivider(color = Atlas.Line)
        }
        if (posts.isEmpty()) item { Text(if (info == null) "Chargement…" else "Aucune publication pour le moment", color = Atlas.Grey, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(40.dp)) }
        else items(posts.chunked(3)) { row ->
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                row.forEach { p -> Thumb(p, Modifier.weight(1f).aspectRatio(1f)) { onOpenPost(p.id) } }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    if (big) {
        val bmp by rememberLocalBitmap(photo, 1600)
        Dialog(onDismissRequest = { big = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black).clickable { big = false }, contentAlignment = Alignment.Center) {
                bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth(), contentScale = ContentScale.Fit) }
            }
        }
    }
}

@Composable
private fun Stat(n: Int, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$n", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Atlas.Grey, fontSize = 12.sp)
    }
}

@Composable
private fun Thumb(p: com.atlasglobe.app.data.Post, modifier: Modifier, onClick: () -> Unit) {
    val bmp by rememberLocalBitmap(if (p.kind == "image") p.mediaPath else null, 400)
    Box(modifier.background(Atlas.Card).clickable { onClick() }, contentAlignment = Alignment.Center) {
        bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (p.kind == "video") Icon(Icons.Filled.PlayArrow, "Vidéo", tint = Color.White, modifier = Modifier.size(34.dp))
        if (p.kind == "text") Text(p.text, color = Color.White, fontSize = 11.sp, maxLines = 5, modifier = Modifier.padding(6.dp))
    }
}
