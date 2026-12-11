package com.atlasglobe.app.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atlasglobe.app.data.FeedRepo
import com.atlasglobe.app.data.Post
import com.atlasglobe.app.data.Profile
import com.atlasglobe.app.sync.ServerSync
import com.atlasglobe.app.ui.components.Text
import com.atlasglobe.app.ui.theme.Atlas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Une publication ouverte seule (depuis une notification). */
@Composable
fun PostDetailScreen(id: String, me: Profile, onOpenProfile: (String) -> Unit, onOpenImage: (String) -> Unit) {
    var tried by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf<Post?>(null) }
    LaunchedEffect(id) {
        if (FeedRepo.posts.none { it.id == id }) withContext(Dispatchers.IO) { ServerSync.refreshNow() }
        tried = true
    }
    val post = FeedRepo.posts.firstOrNull { it.id == id }
    Column(Modifier.fillMaxSize().background(Atlas.Black).statusBarsPadding()) {
        if (post == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (!tried) CircularProgressIndicator(color = Color.White) else Text("Cette publication n'est plus disponible.", color = Atlas.Grey, fontSize = 15.sp, modifier = Modifier.padding(30.dp))
        } else LazyColumn(Modifier.fillMaxSize()) {
            item { PostCard(post, me.atlasId, post.authorId in FeedRepo.following, onOpenVideo = { playing = post }, onOpenProfile = onOpenProfile) { onOpenImage(post.id) } }
        }
    }
    playing?.let { VideoDialog(it) { playing = null } }
}
