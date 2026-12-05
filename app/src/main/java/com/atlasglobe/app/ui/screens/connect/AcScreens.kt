package com.atlasglobe.app.ui.screens.connect

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atlasglobe.app.ads.RewardAds
import com.atlasglobe.app.connect.AcNet
import com.atlasglobe.app.connect.AcServer
import com.atlasglobe.app.connect.AtlasConnectManager
import com.atlasglobe.app.connect.AtlasConnectManager.Status
import com.atlasglobe.app.connect.Countries
import com.atlasglobe.app.ui.components.DotGlobe
import com.atlasglobe.app.ui.components.SpinningGlobe
import com.atlasglobe.app.ui.components.Text
import com.atlasglobe.app.ui.components.rememberGlobeRotation
import com.atlasglobe.app.ui.screens.register.LineField
import com.atlasglobe.app.ui.screens.register.WhiteButton
import com.atlasglobe.app.ui.theme.Atlas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

// ============================================================ outils partagés
internal val AcGreen = Color(0xFF39E26B)
internal const val WHATSAPP_URL = "https://whatsapp.com/channel/0029VbEAwT8Dp2Q6V6KgfX38"
internal const val TELEGRAM_URL = "https://t.me/mondeconnecte"

internal fun fmtBytes(b: Long): String {
    val u = arrayOf("o", "Ko", "Mo", "Go", "To"); var v = b.toDouble(); var i = 0
    while (v >= 1024.0 && i < 4) { v /= 1024.0; i++ }
    return if (i == 0) "$b o" else "%.1f %s".format(Locale.FRANCE, v, u[i])
}
internal fun fmtMbps(v: Float): String = "%.1f Mb/s".format(Locale.FRANCE, v)
internal fun fmtTime(ms: Long): String {
    if (ms <= 0L) return "00:00:00"
    val s = ms / 1000; val d = s / 86400; val h = (s % 86400) / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return (if (d > 0) "${d}j " else "") + "%02d:%02d:%02d".format(h, m, sec)
}
internal fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}
internal fun openUrl(ctx: Context, url: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
internal fun copyText(ctx: Context, text: String) {
    runCatching { (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Atlas", text)) }
    Toast.makeText(ctx, "Copié", Toast.LENGTH_SHORT).show()
}
private fun day(t: Long) = SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE).format(Date(t))

@Composable
internal fun PageScaffold(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(Atlas.Black).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clickable { onBack() }, contentAlignment = Alignment.Center) { Icon(Icons.Filled.ArrowBack, "Retour", tint = Color.White) }
            Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        content()
    }
}

@Composable
internal fun Pill(text: String, filled: Boolean) {
    Text(text, color = if (filled) Color.Black else Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(if (filled) Color.White else Color.Transparent)
            .border(1.dp, Color.White, RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 3.dp))
}

@Composable
private fun MenuRow(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(26.dp)); Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) { Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold); Text(sub, color = Atlas.Grey, fontSize = 12.sp) }
    }
    HorizontalDivider(color = Atlas.Line)
}

@Composable
private fun LinkChip(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Row(modifier.clip(RoundedCornerShape(14.dp)).border(1.dp, Atlas.Line, RoundedCornerShape(14.dp)).clickable { onClick() }.padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun CountryCard(iso: String, count: Int, selected: Boolean, modifier: Modifier, flagSize: Int = 28, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(modifier.clip(shape)
        .background(Brush.verticalGradient(listOf(AcGreen.copy(alpha = if (selected) 0.24f else 0.10f), Color.White.copy(alpha = 0.04f))))
        .border(if (selected) 1.5.dp else 1.dp, if (selected) AcGreen else Color.White.copy(alpha = 0.14f), shape).clickable { onClick() }.padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween) {
        Text(Countries.flag(iso), color = Color.White, fontSize = flagSize.sp)
        Column {
            Text(Countries.name(iso), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
            Text("$count serveur" + (if (count > 1) "s" else ""), color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
        }
    }
}

// ============================================================ écran d'accueil : le bouton power
@Composable
private fun PowerButton(status: Status, onClick: () -> Unit) {
    val on = status == Status.ON
    Box(Modifier.size(150.dp).clip(CircleShape).background(if (on) AcGreen else Color.Black)
        .then(if (on) Modifier else Modifier.border(3.dp, Color.White, CircleShape)).clickable { onClick() }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(128.dp).clip(CircleShape).background(Color.Black), contentAlignment = Alignment.Center) {
            if (status == Status.CONNECTING) CircularProgressIndicator(color = AcGreen, strokeWidth = 3.dp, modifier = Modifier.size(56.dp))
            else Icon(Icons.Filled.PowerSettingsNew, "Power", tint = if (on) AcGreen else Color.White, modifier = Modifier.size(72.dp))
        }
    }
}

/** Barre de consommation : trafic de la session sur un palier qui s'agrandit (100 Mo, 500 Mo, 1 Go, 5 Go…). */
@Composable
private fun TrafficCard(used: Long, on: Boolean) {
    val steps = longArrayOf(100L shl 20, 500L shl 20, 1L shl 30, 5L shl 30, 20L shl 30, 100L shl 30)
    val cap = steps.firstOrNull { used < it } ?: steps.last()
    val p = (used.toFloat() / cap.toFloat()).coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.06f))
        .border(1.dp, if (on) AcGreen.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp)).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Trafic", color = Atlas.Grey, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text(fmtBytes(used) + " / " + fmtBytes(cap), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.12f))) {
            Box(Modifier.fillMaxWidth(p).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(AcGreen))
        }
    }
}

// Position (latitude°, longitude°) d'un pays sur le globe ; un pays absent de la liste n'est simplement pas repéré.
private val GEO: Map<String, Pair<Float, Float>> = mapOf(
    "CD" to (-4.3f to 15.3f), "CG" to (-4.3f to 15.3f), "BQ" to (12.2f to -68.3f), "NL" to (52.4f to 4.9f), "DE" to (52.5f to 13.4f), "FR" to (48.9f to 2.4f),
    "GB" to (51.5f to -0.1f), "US" to (38.9f to -77.0f), "CA" to (45.4f to -75.7f), "BR" to (-15.8f to -47.9f), "AR" to (-34.6f to -58.4f), "MX" to (19.4f to -99.1f),
    "ZA" to (-25.7f to 28.2f), "NG" to (9.1f to 7.5f), "KE" to (-1.3f to 36.8f), "EG" to (30.0f to 31.2f), "MA" to (34.0f to -6.8f), "SN" to (14.7f to -17.4f),
    "CI" to (5.3f to -4.0f), "CM" to (3.9f to 11.5f), "AO" to (-8.8f to 13.2f), "RW" to (-1.9f to 30.1f), "UG" to (0.3f to 32.6f), "TZ" to (-6.8f to 39.3f),
    "ET" to (9.0f to 38.7f), "TR" to (39.9f to 32.9f), "AE" to (25.2f to 55.3f), "SA" to (24.7f to 46.7f), "IN" to (28.6f to 77.2f), "SG" to (1.35f to 103.8f),
    "JP" to (35.7f to 139.7f), "KR" to (37.6f to 127.0f), "HK" to (22.3f to 114.2f), "CN" to (39.9f to 116.4f), "AU" to (-33.9f to 151.2f), "ES" to (40.4f to -3.7f),
    "IT" to (41.9f to 12.5f), "PT" to (38.7f to -9.1f), "BE" to (50.8f to 4.4f), "CH" to (46.9f to 7.4f), "SE" to (59.3f to 18.1f), "PL" to (52.2f to 21.0f),
    "RU" to (55.8f to 37.6f), "UA" to (50.5f to 30.5f), "RO" to (44.4f to 26.1f), "FI" to (60.2f to 24.9f), "IE" to (53.3f to -6.3f), "LU" to (49.6f to 6.1f),
    "AT" to (48.2f to 16.4f), "CZ" to (50.1f to 14.4f), "ID" to (-6.2f to 106.8f), "TH" to (13.8f to 100.5f), "VN" to (21.0f to 105.8f), "MY" to (3.1f to 101.7f),
    "PH" to (14.6f to 121.0f), "PK" to (33.7f to 73.0f), "IL" to (31.8f to 35.2f), "CL" to (-33.4f to -70.7f), "CO" to (4.7f to -74.1f), "PE" to (-12.0f to -77.0f)
)

@Composable
private fun MenuLogo(onClick: () -> Unit) {
    val t = rememberInfiniteTransition(label = "tap")
    val dy by t.animateFloat(0f, -6f, infiniteRepeatable(tween(450, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "dy")
    Box(Modifier.size(56.dp).clickable { onClick() }, contentAlignment = Alignment.Center) {
        SpinningGlobe(34.dp)
        Icon(Icons.Filled.TouchApp, null, tint = Color.White, modifier = Modifier.align(Alignment.BottomEnd).offset(x = 2.dp, y = (6f + dy).dp).size(22.dp))
    }
}

@Composable
private fun Stat(label: String, value: String, on: Boolean, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.06f)).border(1.dp, if (on) AcGreen.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp)).padding(12.dp)) {
        Text(value, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(label, color = Atlas.Grey, fontSize = 11.sp)
    }
}

@Composable
internal fun ConnectHome(tick: Long, onPower: () -> Unit, onOpen: (String) -> Unit, onCountry: (String) -> Unit, onRefresh: () -> Unit, onUpdate: () -> Unit) {
    val ctx = LocalContext.current; val m = AtlasConnectManager
    val status = m.status; val on = status == Status.ON
    var menu by remember { mutableStateOf(false) }
    val rot by rememberGlobeRotation(40000)
    val rem = remember(tick, status, m.state) { m.remainingMs() }
    val update = m.updateAvailable(ctx)
    val codes = remember(m.servers) { Countries.sorted(m.servers.map { it.country }, Countries.detect(ctx)) }
    val sel = m.selected
    val marks = remember(m.servers) { m.servers.map { it.country }.distinct().mapNotNull { GEO[it] } }
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(if (on) Color(0xFF04210E) else Color.Black, Color.Black))).statusBarsPadding()
        .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // ---- en-tête : nom, actualiser, menu ----
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Atlas Connect", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Box(Modifier.size(48.dp).clickable { onRefresh() }, contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Refresh, "Actualiser", tint = Color.White, modifier = Modifier.size(24.dp))
                if (update) Box(Modifier.align(Alignment.TopEnd).padding(9.dp).size(10.dp).clip(CircleShape).background(AcGreen))
            }
            Box {
                MenuLogo { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, modifier = Modifier.background(Atlas.Card)) {
                    DropdownMenuItem(text = { Text("Serveurs", color = Color.White, fontSize = 15.sp) }, leadingIcon = { Icon(Icons.Filled.Public, null, tint = Color.White) }, onClick = { menu = false; onOpen("countries") })
                    DropdownMenuItem(text = { Text("Vitesse", color = Color.White, fontSize = 15.sp) }, leadingIcon = { Icon(Icons.Filled.Speed, null, tint = Color.White) }, onClick = { menu = false; onOpen("speed") })
                    DropdownMenuItem(text = { Text("Profil", color = Color.White, fontSize = 15.sp) }, leadingIcon = { Icon(Icons.Filled.Person, null, tint = Color.White) }, onClick = { menu = false; onOpen("profile") })
                }
            }
        }
        if (update) Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(12.dp)).background(Atlas.Card).border(1.dp, AcGreen, RoundedCornerShape(12.dp)).clickable { onUpdate() }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Mise à jour disponible", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                val note = m.state?.updateNote.orEmpty(); if (note.isNotEmpty()) Text(note, color = Atlas.Grey, fontSize = 12.sp)
            }
            Text("Télécharger", color = AcGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        // ---- suivi de consommation ----
        TrafficCard(m.rxBytes + m.txBytes, on)
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat("Download", fmtMbps(m.downMbps), on, Modifier.weight(1f))
            Stat("Upload", fmtMbps(m.upMbps), on, Modifier.weight(1f))
            Stat("Ping", if (m.pingMs >= 0) "${m.pingMs} ms" else "— ms", on, Modifier.weight(1f))
        }
        // ---- globe très grand derrière le bouton power ; le chrono se lit par-dessus ----
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(440.dp), contentAlignment = Alignment.Center) {
            DotGlobe(rot, 420.dp, if (on) AcGreen else Color.White, Modifier.requiredSize(420.dp), marks)
            Column(Modifier.align(Alignment.TopCenter).padding(top = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(fmtTime(rem), color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Light)
                Text(if (rem > 0L) "Temps restant" else "Aucun temps disponible", color = Atlas.Grey, fontSize = 12.sp)
                Text(if (on && m.serverHost.isNotEmpty()) m.serverHost else "—", color = Atlas.Grey, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
            }
            Box(Modifier.size(230.dp).drawBehind {
                if (on) drawCircle(brush = Brush.radialGradient(listOf(AcGreen.copy(alpha = 0.40f), Color.Transparent)), radius = size.minDimension / 2f)
            }, contentAlignment = Alignment.Center) { PowerButton(status, onPower) }
        }
        Text(when (status) { Status.ON -> "Connecté"; Status.CONNECTING -> "Connexion…"; else -> "Déconnecté" }, color = if (on) AcGreen else Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        Text(if (sel != null) Countries.flag(sel.country) + "  Serveur " + sel.name else "Aucun serveur choisi", color = Atlas.Grey, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
        if (m.message.isNotEmpty() && status == Status.OFF) Text(m.message, color = Atlas.Alert, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        // ---- pays ----
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Pays", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("Voir tout", color = Atlas.Grey, fontSize = 13.sp, modifier = Modifier.clickable { onOpen("countries") }.padding(8.dp))
        }
        if (codes.isEmpty()) Text(if (m.serversLoading) "Chargement des serveurs…" else "Aucun serveur disponible pour le moment. Touchez ↻ pour actualiser.", color = Atlas.Grey, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp))
        else LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            items(codes, key = { it }) { iso -> CountryCard(iso, m.servers.count { it.country == iso }, sel?.country == iso, Modifier.width(160.dp).height(112.dp)) { onCountry(iso) } }
        }
        // ---- liens Atlas ----
        Row(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LinkChip("WhatsApp", Icons.Filled.Chat, Modifier.weight(1f)) { openUrl(ctx, WHATSAPP_URL) }
            LinkChip("Telegram", Icons.Filled.Send, Modifier.weight(1f)) { openUrl(ctx, TELEGRAM_URL) }
        }
    }
}

// ============================================================ pays -> serveurs
@Composable
internal fun CountriesPage(onBack: () -> Unit, onPick: (String) -> Unit) {
    val ctx = LocalContext.current; val m = AtlasConnectManager
    var q by remember { mutableStateOf("") }
    val all = remember(m.servers) { Countries.sorted(m.servers.map { it.country }, Countries.detect(ctx)) }
    val shown = all.filter { q.isBlank() || Countries.name(it).contains(q.trim(), ignoreCase = true) }
    PageScaffold("Serveurs", onBack) {
        Column(Modifier.padding(horizontal = 16.dp)) { LineField(q, { q = it }, "Rechercher un pays", error = false) }
        if (all.isEmpty()) Text("Aucun serveur disponible pour le moment. Revenez à l'accueil et touchez ↻ pour actualiser.", color = Atlas.Grey, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(32.dp))
        LazyVerticalGrid(columns = GridCells.Fixed(2), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f)) {
            items(shown, key = { it }) { iso -> CountryCard(iso, m.servers.count { it.country == iso }, m.selected?.country == iso, Modifier.fillMaxWidth().height(120.dp), flagSize = 32) { onPick(iso) } }
        }
    }
}

@Composable
internal fun CountryServersPage(iso: String, onBack: () -> Unit, onPick: (AcServer) -> Unit) {
    val m = AtlasConnectManager; val paid = (m.state?.expiresAt ?: 0L) > System.currentTimeMillis()
    val list = m.servers.filter { it.country == iso }
    PageScaffold(Countries.flag(iso) + "  " + Countries.name(iso), onBack) {
        LazyColumn(Modifier.weight(1f)) {
            items(list, key = { it.id }) { s ->
                Row(Modifier.fillMaxWidth().clickable { onPick(s) }.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Serveur " + s.name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        if (s.speed.isNotBlank()) Text(s.speed, color = Atlas.Grey, fontSize = 13.sp)
                    }
                    if (m.selected?.id == s.id) { Icon(Icons.Filled.Check, null, tint = AcGreen, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(10.dp)) }
                    if (!s.free && !paid) { Icon(Icons.Filled.Lock, null, tint = Atlas.Grey, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(8.dp)) }
                    Pill(if (s.free) "Gratuit" else "Payant", s.free)
                }
                HorizontalDivider(color = Atlas.Line)
            }
        }
    }
}

@Composable
internal fun SpeedPage(onBack: () -> Unit) {
    val m = AtlasConnectManager
    val opts = listOf(0f to "Maximum (sans limite)", 5f to "5 Mb/s", 2f to "2 Mb/s", 1f to "1 Mb/s", 0.5f to "0,5 Mb/s — économise vos données")
    PageScaffold("Vitesse", onBack) {
        Text("Choisissez la vitesse maximale de téléchargement. Une vitesse plus basse consomme moins de données.", color = Atlas.Grey, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        opts.forEach { (v, label) ->
            Row(Modifier.fillMaxWidth().clickable { m.setLimit(v) }.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
                if (m.limitMbps == v) Icon(Icons.Filled.Check, null, tint = AcGreen)
            }
            HorizontalDivider(color = Atlas.Line)
        }
    }
}

// ============================================================ profil, essai gratuit
@Composable
internal fun ProfilePage(onBack: () -> Unit, onTrial: () -> Unit, onTariffs: () -> Unit, onNet: () -> Unit) {
    val ctx = LocalContext.current; val st = AtlasConnectManager.state
    PageScaffold("Profil", onBack) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            if (st != null) {
                Text(st.name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                Text(if (st.expiresAt > System.currentTimeMillis()) "Abonnement actif jusqu'au " + day(st.expiresAt) else "Aucun abonnement actif", color = Atlas.Grey, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
                Text("Temps gratuit : " + fmtTime(st.freeMs), color = Atlas.Grey, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
            }
            MenuRow(Icons.Filled.PlayCircle, "Essai gratuit", "Regardez des vidéos pour gagner du temps de connexion", onTrial)
            MenuRow(Icons.Filled.Receipt, "Tarifs", "Choisir un abonnement", onTariffs)
            MenuRow(Icons.Filled.Storefront, "Espace revendeur network", "Gérer vos serveurs et vos clients", onNet)
            Text("Rejoignez Atlas", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 22.dp, bottom = 10.dp))
            Row(Modifier.fillMaxWidth().padding(bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LinkChip("WhatsApp", Icons.Filled.Chat, Modifier.weight(1f)) { openUrl(ctx, WHATSAPP_URL) }
                LinkChip("Telegram", Icons.Filled.Send, Modifier.weight(1f)) { openUrl(ctx, TELEGRAM_URL) }
            }
        }
    }
}

@Composable
internal fun TrialPage(onBack: () -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }; var step by remember { mutableStateOf(0) }; var total by remember { mutableStateOf(3) }
    var msg by remember { mutableStateOf("") }; var done by remember { mutableStateOf(false) }; var wait by remember { mutableStateOf(false) }
    BackHandler(enabled = busy) { }
    val st = AtlasConnectManager.state
    PageScaffold("Essai gratuit", { if (!busy) onBack() }) {
        Column(Modifier.weight(1f).padding(20.dp)) {
            Text("Regardez des vidéos pour gagner du temps de connexion gratuite. Ce temps s'utilise sur les serveurs « Gratuit » et ne diminue que lorsque vous êtes connecté.", color = Atlas.Grey, fontSize = 14.sp)
            Text("Temps gratuit disponible : " + fmtTime(st?.freeMs ?: 0L), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 18.dp, bottom = 18.dp))
            if (busy) {
                LinearProgressIndicator(progress = { if (total > 0) step.toFloat() / total else 0f }, color = AcGreen, trackColor = Atlas.Line, modifier = Modifier.fillMaxWidth())
                Text(if (wait) "Chargement de la vidéo $step / $total…" else "Vidéo $step / $total", color = Color.White, fontSize = 15.sp, modifier = Modifier.padding(top = 10.dp))
                Text("Ne fermez pas cet écran avant la fin.", color = Atlas.Grey, fontSize = 12.sp)
            } else {
                if (msg.isNotEmpty()) Text(msg, color = Atlas.Alert, fontSize = 13.sp, modifier = Modifier.padding(bottom = 12.dp))
                WhiteButton("Regarder les vidéos", true) {
                    busy = true; msg = ""; step = 0
                    scope.launch {
                        val (ticket, err) = withContext(Dispatchers.IO) { AtlasConnectManager.rewardStart() }
                        if (ticket == null) { msg = err ?: "Impossible de démarrer."; busy = false; return@launch }
                        total = ticket.videos; val act = ctx.findActivity(); var ok = act != null
                        if (!ok) msg = "Impossible d'afficher la vidéo."
                        var i = 1
                        while (ok && i <= total) {
                            step = i; wait = true
                            val watched = suspendCancellableCoroutine<Boolean> { cont -> RewardAds.show(act!!) { r -> if (cont.isActive) cont.resume(r) } }
                            wait = false
                            if (!watched) { ok = false; msg = "Aucune vidéo disponible pour le moment, ou elle a été fermée trop tôt. Réessayez plus tard." }
                            i++
                        }
                        if (ok) { val e = withContext(Dispatchers.IO) { AtlasConnectManager.rewardClaim(ticket.nonce) }; if (e == null) done = true else msg = e }
                        busy = false
                    }
                }
            }
        }
    }
    if (done) AlertDialog(onDismissRequest = { done = false }, containerColor = Atlas.Card, title = { Text("Bravo !", color = Color.White) },
        text = { Text("Vous avez accumulé du temps de connexion gratuite. Choisissez votre serveur et connectez-vous.", color = Atlas.Grey) },
        confirmButton = { TextButton({ done = false; onBack() }) { Text("OK", color = Color.White) } })
}

// ============================================================ espace revendeur network
@Composable
internal fun NetPage(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { AcNet.load() } }
    val st = AcNet.state
    PageScaffold("Espace revendeur network", onBack) {
        when {
            !AcNet.checked -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Color.White) }
            st == null -> {
                var token by remember { mutableStateOf("") }; var err by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
                Column(Modifier.padding(24.dp)) {
                    Text("Collez le token revendeur que vous a remis Atlas (il commence par « Rev »).", color = Atlas.Grey, fontSize = 14.sp, modifier = Modifier.padding(bottom = 16.dp))
                    LineField(token, { token = it.trim(); err = "" }, "Rev-XXXX-XXXX-XXXX-XXXX", error = err.isNotEmpty())
                    if (err.isNotEmpty()) Text(err, color = Atlas.Alert, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                    Spacer(Modifier.height(20.dp))
                    WhiteButton(if (busy) "Vérification…" else "Activer", token.length >= 12 && !busy) {
                        busy = true; scope.launch { val e = withContext(Dispatchers.IO) { AcNet.activate(token) }; busy = false; if (e != null) err = e }
                    }
                }
            }
            else -> NetDashboard(st)
        }
    }
}

@Composable
private fun NetDashboard(st: com.atlasglobe.app.connect.NetState) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }; var msg by remember { mutableStateOf("") }
    fun act(block: () -> String?) { scope.launch { val e = withContext(Dispatchers.IO) { block() }; msg = e ?: "" } }
    Column(Modifier.fillMaxSize()) {
        Text(st.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp))
        Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) { st.countries.forEach { Text(Countries.flag(it) + " ", color = Color.White, fontSize = 20.sp) } }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            listOf("Serveurs", "Clients").forEachIndexed { i, t ->
                Text(t, color = if (tab == i) Color.White else Atlas.Grey, fontSize = 16.sp, fontWeight = if (tab == i) FontWeight.Bold else FontWeight.Normal, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).clickable { tab = i; msg = "" }.padding(12.dp))
            }
        }
        HorizontalDivider(color = Atlas.Line)
        if (msg.isNotEmpty()) Text(msg, color = Atlas.Alert, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        if (tab == 0) NetServers(st, onError = { msg = it }) else NetClients(st, ctx) { act(it) }
    }
}

@Composable
private fun NetServers(st: com.atlasglobe.app.connect.NetState, onError: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var adding by remember { mutableStateOf(false) }; var busy by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf("") }; var name by remember { mutableStateOf("") }; var speed by remember { mutableStateOf("") }
    var cty by remember { mutableStateOf(st.countries.firstOrNull().orEmpty()) }; var free by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Column(Modifier.padding(20.dp)) {
                if (!adding) WhiteButton("Ajouter un serveur", true) { adding = true }
                else {
                    LineField(link, { link = it.trim() }, "Collez le lien vless:// vmess:// trojan://…", error = false); Spacer(Modifier.height(8.dp))
                    Text("Pays", color = Atlas.Grey, fontSize = 12.sp, modifier = Modifier.padding(vertical = 4.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(st.countries, key = { it }) { c ->
                        Text(Countries.flag(c) + " " + Countries.name(c), color = Color.White, fontSize = 14.sp, modifier = Modifier.clip(RoundedCornerShape(12.dp))
                            .border(if (c == cty) 2.dp else 1.dp, if (c == cty) AcGreen else Atlas.Line, RoundedCornerShape(12.dp)).clickable { cty = c }.padding(10.dp)) } }
                    Spacer(Modifier.height(8.dp)); LineField(name, { name = it }, "Nom du serveur (ex. Orange)", error = false)
                    Spacer(Modifier.height(8.dp)); LineField(speed, { speed = it }, "Étiquette (ex. Ultra rapide)", error = false)
                    Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Payant", color = if (!free) Color.Black else Color.White, modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(if (!free) Color.White else Color.Transparent).border(1.dp, Color.White, RoundedCornerShape(12.dp)).clickable { free = false }.padding(horizontal = 16.dp, vertical = 8.dp))
                        Text("Gratuit", color = if (free) Color.Black else Color.White, modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(if (free) Color.White else Color.Transparent).border(1.dp, Color.White, RoundedCornerShape(12.dp)).clickable { free = true }.padding(horizontal = 16.dp, vertical = 8.dp))
                    }
                    WhiteButton(if (busy) "Enregistrement…" else "Enregistrer le serveur", !busy && link.length > 10 && name.isNotBlank() && cty.isNotEmpty()) {
                        busy = true; onError("")
                        scope.launch {
                            val e = withContext(Dispatchers.IO) { AcNet.addServer(cty, name.trim(), if (free) "free" else "paid", speed.trim(), link) }
                            busy = false; if (e == null) { adding = false; link = ""; name = ""; speed = "" } else onError(e)
                        }
                    }
                }
            }
        }
        items(st.servers, key = { it.id }) { s ->
            Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Countries.flag(s.country) + "  Serveur " + s.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Pill(if (s.access == "free") "Gratuit" else "Payant", s.access == "free")
                }
                Text((if (s.speed.isNotBlank()) s.speed + " · " else "") + (if (s.active) "Visible" else "Masqué") + " · ${s.nodes} nœud(s)", color = Atlas.Grey, fontSize = 12.sp)
                Row {
                    TextButton({ scope.launch { val e = withContext(Dispatchers.IO) { AcNet.editServer(s.id, s.name, s.country, s.access, s.speed, !s.active) }; if (e != null) onError(e) } }) { Text(if (s.active) "Masquer" else "Afficher", color = Color.White) }
                    TextButton({ scope.launch { val e = withContext(Dispatchers.IO) { AcNet.deleteServer(s.id) }; if (e != null) onError(e) } }) { Text("Supprimer", color = Atlas.Alert) }
                }
            }
            HorizontalDivider(color = Atlas.Line)
        }
    }
}

@Composable
private fun NetClients(st: com.atlasglobe.app.connect.NetState, ctx: Context, act: (() -> String?) -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }; var phone by remember { mutableStateOf("") }; var created by remember { mutableStateOf("") }; var err by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Column(Modifier.padding(20.dp)) {
                LineField(name, { name = it }, "Nom du client", error = false); Spacer(Modifier.height(8.dp))
                LineField(phone, { phone = it }, "Numéro (facultatif)", error = false)
                if (err.isNotEmpty()) Text(err, color = Atlas.Alert, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                Spacer(Modifier.height(14.dp))
                WhiteButton("Créer le client et son token", name.isNotBlank()) {
                    scope.launch { val (t, e) = withContext(Dispatchers.IO) { AcNet.addClient(name.trim(), phone.trim()) }; if (t != null) { created = t; name = ""; phone = ""; err = "" } else err = e ?: "" }
                }
            }
        }
        items(st.clients, key = { it.id }) { c ->
            Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                Text(c.name + (if (c.suspended) "  (suspendu)" else ""), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(if (c.expiresAt > System.currentTimeMillis()) "Accès jusqu'au " + day(c.expiresAt) else "Aucun accès", color = Atlas.Grey, fontSize = 12.sp)
                Text(c.token + (if (c.linked) "  · appareil lié" else "  · pas encore activé"), color = Atlas.Grey, fontSize = 12.sp, modifier = Modifier.clickable { copyText(ctx, c.token) }.padding(vertical = 4.dp))
                Row {
                    TextButton({ act { AcNet.grant(c.id, 7) } }) { Text("+7 jours", color = Color.White) }
                    TextButton({ act { AcNet.grant(c.id, 30) } }) { Text("+30 jours", color = Color.White) }
                    TextButton({ act { AcNet.suspend(c.id, !c.suspended) } }) { Text(if (c.suspended) "Réactiver" else "Suspendre", color = Color.White) }
                    TextButton({ act { AcNet.deleteClient(c.id) } }) { Text("Supprimer", color = Atlas.Alert) }
                }
            }
            HorizontalDivider(color = Atlas.Line)
        }
    }
    if (created.isNotEmpty()) AlertDialog(onDismissRequest = { created = "" }, containerColor = Atlas.Card, title = { Text("Client créé", color = Color.White) },
        text = { Text("Envoyez ce token au client :\n\n$created", color = Color.White) },
        confirmButton = { TextButton({ copyText(ctx, created); created = "" }) { Text("Copier", color = Color.White) } },
        dismissButton = { TextButton({ created = "" }) { Text("Fermer", color = Atlas.Grey) } })
}
