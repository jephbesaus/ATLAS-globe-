package com.atlasglobe.app.ui.screens.update
import androidx.compose.foundation.background

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atlasglobe.app.connect.AtlasConnectManager
import com.atlasglobe.app.ui.components.GlobeCanvas
import com.atlasglobe.app.ui.screens.connect.AcGreen
import com.atlasglobe.app.ui.screens.register.WhiteButton
import com.atlasglobe.app.ui.theme.Atlas

/** Plein écran, sans retour possible : s'affiche quand une version plus récente d'Atlas Globe existe. */
@Composable
fun UpdateRequiredScreen() {
    val ctx = LocalContext.current
    val note = AtlasConnectManager.state?.updateNote?.takeIf { it.isNotBlank() }
        ?: "Une nouvelle version d'Atlas Globe est disponible, avec des corrections importantes."
    val url = AtlasConnectManager.state?.updateUrl.orEmpty()
    Column(Modifier.fillMaxSize().background(Atlas.Black).padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        GlobeCanvas(0.6f, 120.dp, color = AcGreen)
        Spacer(Modifier.height(28.dp))
        Text("Mise à jour requise", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(14.dp))
        Text("Cher utilisateur, vous devez mettre à jour l'application pour continuer.", color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Text(note, color = Atlas.Grey, fontSize = 13.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(30.dp))
        WhiteButton("Mettre à jour", url.isNotBlank()) {
            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }
}
