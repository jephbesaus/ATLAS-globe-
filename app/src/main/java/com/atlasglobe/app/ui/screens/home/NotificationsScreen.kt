package com.atlasglobe.app.ui.screens.home
import androidx.compose.material3.Divider

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import com.atlasglobe.app.ui.components.Text
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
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
import com.atlasglobe.app.data.FeedRepo
import com.atlasglobe.app.data.NotifStore
import com.atlasglobe.app.ui.components.rememberLocalBitmap
import com.atlasglobe.app.ui.components.timeAgo
import com.atlasglobe.app.ui.theme.Atlas

/** Cloche : chaque notification s'ouvre sur son contenu (publication, story, profil). */
@Composable
fun NotificationsScreen(onOpen: (String) -> Unit = {}) {
    // Ouvrir la page remet le compteur à zéro
    val firstUnread = remember { NotifStore.items.filter { !it.read }.map { it.id }.toSet() }
    LaunchedEffect(Unit) { NotifStore.markAllRead() }
    val items = NotifStore.items
    Column(Modifier.fillMaxSize().background(Atlas.Black).statusBarsPadding()) {
        Text("Notifications", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(20.dp))
        if (items.isEmpty()) Text("Aucune notification", color = Atlas.Grey, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(40.dp))
        else LazyColumn {
            items(items, key = { it.id }) { n ->
                val post = if (n.ref.startsWith("post:")) FeedRepo.posts.firstOrNull { it.id == n.ref.removePrefix("post:") } else null
                val thumb by rememberLocalBitmap(post?.mediaPath, 200)
                Row(Modifier.fillMaxWidth().background(if (n.id in firstUnread) Atlas.Card else Color.Transparent)
                    .clickable(enabled = n.ref.isNotEmpty()) { onOpen(n.ref) }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.Top) {
                    Icon(when (n.type) { "announce" -> Icons.Filled.Campaign; "connect" -> Icons.Filled.Wifi; "post" -> Icons.Filled.Image
                        "video" -> Icons.Filled.Videocam; "story" -> Icons.Filled.AutoStories; "like" -> Icons.Filled.Favorite
                        "follow" -> Icons.Filled.PersonAdd; "repost" -> Icons.Filled.Repeat; else -> Icons.Filled.Info }, null, tint = Color.White, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(n.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                        Text(n.text, color = Atlas.Grey, fontSize = 14.sp)
                        Text(timeAgo(n.createdAt), color = Atlas.Grey, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                    thumb?.let { Image(it.asImageBitmap(), null, Modifier.padding(start = 10.dp).size(56.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp)), contentScale = ContentScale.Crop) }
                }
                Divider(color = Atlas.Line)
            }
        }
    }
}
