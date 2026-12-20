package com.atlasglobe.app.ui.screens.connect

import android.app.Activity
import android.net.VpnService
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atlasglobe.app.connect.AcServer
import com.atlasglobe.app.connect.AcTariff
import com.atlasglobe.app.connect.AtlasConfig
import com.atlasglobe.app.connect.AtlasConnectManager
import com.atlasglobe.app.connect.AtlasConnectManager.Status
import com.atlasglobe.app.ui.components.SpinningGlobe
import com.atlasglobe.app.ui.components.Text
import com.atlasglobe.app.ui.screens.register.LineField
import com.atlasglobe.app.ui.screens.register.WhiteButton
import com.atlasglobe.app.ui.theme.Atlas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun fc(n: Int) = "%,d FC".format(n).replace(',', ' ')

@Composable
fun AtlasConnectScreen(onOpenChat: (String) -> Unit) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { AtlasConnectManager.init(ctx) }
    var welcome by remember { mutableStateOf(false) }
    when {
        !AtlasConnectManager.activated || welcome -> TokenStage(welcome) { welcome = it }
        else -> HomeStage(onOpenChat)
    }
}

// ---------------- 1. Le client colle son token ----------------
@Composable
private fun TokenStage(welcome: Boolean, setWelcome: (Boolean) -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var err by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(Atlas.Black).statusBarsPadding().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        SpinningGlobe(if (busy || welcome) 150.dp else 110.dp)
        Spacer(Modifier.height(24.dp))
        when {
            welcome -> { Text("Félicitations, vous êtes connecté dans l'espace Atlas Connect", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                LaunchedEffect(Unit) { delay(1800); setWelcome(false) } }
            busy -> Text("Vérification du token…", color = Color.White, fontSize = 16.sp)
            else -> {
                Text("Atlas Connect", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text("Collez le token que vous a remis Atlas", color = Atlas.Grey, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp, bottom = 20.dp))
                LineField(token, { token = it.trim(); err = "" }, "Atlas-XXXX-XXXX-XXXX-XXXX", error = err.isNotEmpty())
                if (err.isNotEmpty()) Text(err, color = Atlas.Alert, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
                Spacer(Modifier.height(24.dp))
                WhiteButton("Continuer", token.startsWith("Atlas", ignoreCase = true) && token.length >= 12) {
                    busy = true
                    scope.launch { val e = withContext(Dispatchers.IO) { AtlasConnectManager.activate(ctx, token) }
                        busy = false; if (e == null) setWelcome(true) else err = e } }
            }
        }
    }
}

// ---------------- 2. Accueil : pays, serveurs, bouton power ----------------
@Composable
private fun HomeStage(onOpenChat: (String) -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val m = AtlasConnectManager
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    LaunchedEffect(m.status) { if (m.status == Status.ON) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress) }
    var page by remember { mutableStateOf("home") }
    var iso by remember { mutableStateOf("") }
    var tick by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); tick = System.currentTimeMillis() } }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { runCatching { m.refresh(ctx); m.loadServers(ctx) } } }
    val vpn = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) scope.launch(Dispatchers.IO) { m.connect(ctx) } }
    BackHandler(enabled = page != "home") { page = if (page == "country") "countries" else if (page == "trial" || page == "net") "profile" else "home" }

    fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_LONG).show()
    fun paid() = (m.state?.paidMs ?: 0L) > 0L

    fun pickServer(s: AcServer) {
        m.select(s)
        if (!s.free && !paid()) { toast("Serveur payant : choisissez un tarif pour l'utiliser"); page = "tariffs" } else page = "home"
    }
    fun power() {
        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
        if (m.status == Status.ON || m.status == Status.CONNECTING) { scope.launch(Dispatchers.IO) { m.disconnect() }; return }
        val s = m.state ?: return
        if (m.selected == null && m.servers.isNotEmpty()) m.select(m.servers.firstOrNull { it.free || paid() } ?: m.servers.first())   // un seul clic suffit : un serveur est choisi d'office
        when {
            m.status == Status.ON || m.status == Status.CONNECTING -> scope.launch(Dispatchers.IO) { m.disconnect() }
            s.suspended -> toast("Ce compte est suspendu")
            m.servers.isEmpty() && !s.hasConfig -> toast("Aucun serveur disponible pour le moment. Touchez \u21BB pour actualiser.")
            m.servers.isNotEmpty() && m.selected == null -> { toast("Choisissez d'abord un pays et un serveur"); page = "countries" }
            m.selected?.free == false && !paid() -> { toast("Ce serveur est payant : choisissez un tarif"); page = "tariffs" }
            m.selected?.free == true && !paid() && s.freeMs <= 0L -> { toast("Plus de temps gratuit : regardez des vidéos pour en gagner"); page = "trial" }
            m.servers.isEmpty() && !paid() -> { toast("Aucun abonnement actif : choisissez un tarif"); page = "tariffs" }
            else -> { val i = VpnService.prepare(ctx); if (i != null) vpn.launch(i) else scope.launch(Dispatchers.IO) { m.connect(ctx) } }
        }
    }

    when (page) {
        "countries" -> CountriesPage({ page = "home" }) { iso = it; page = "country" }
        "country" -> CountryServersPage(iso, { page = "countries" }) { pickServer(it) }
        "speed" -> SpeedPage { page = "home" }
        "profile" -> ProfilePage({ page = "home" }, { page = "trial" }, { page = "tariffs" }, { page = "net" }, { page = "custom" })
        "custom" -> CustomPage({ page = "home" }) { page = "home" }
        "trial" -> TrialPage { page = "profile" }
        "net" -> NetPage { page = "profile" }
        "tariffs" -> { val st = m.state; if (st != null) TariffStage(st.tariffs, st.balance, onOpenChat) { page = "home" } }
        else -> ConnectHome(tick, { power() }, { page = it }, { iso = it; page = "country" },
            { scope.launch(Dispatchers.IO) { val a = m.refresh(ctx); m.loadServers(ctx); withContext(Dispatchers.Main) { toast(if (a) "Actualisé" else "Impossible de joindre Atlas. Vérifiez votre connexion Internet.") } } },
            { val u = m.state?.updateUrl.orEmpty(); if (u.isNotEmpty()) openUrl(ctx, u) else toast("Mise à jour disponible : demandez le lien à Atlas.") })
    }
}

// ---------------- 3. Tarifs ----------------
@Composable
private fun TariffStage(list: List<AcTariff>, balance: Int, onOpenChat: (String) -> Unit, back: () -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    BackHandler { back() }
    var confirm by remember { mutableStateOf<AcTariff?>(null) }; var msg by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Atlas.Black).statusBarsPadding()) {
        Text("Tarif", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(20.dp))
        Text("Votre solde : ${fc(AtlasConnectManager.state?.balance ?: balance)}", color = Atlas.Grey, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 20.dp))
        if (msg.isNotEmpty()) Text(msg, color = if (msg.startsWith("Abonnement")) Color.White else Atlas.Alert, fontSize = 14.sp, modifier = Modifier.padding(20.dp))
        if (list.isEmpty()) Text("Aucun tarif disponible pour le moment.", color = Atlas.Grey, modifier = Modifier.padding(20.dp))
        LazyColumn { items(list, key = { it.id }) { t ->
            Row(Modifier.fillMaxWidth().clickable { confirm = t }.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(t.label, color = Color.White, fontSize = 17.sp); Text("${t.days} jour(s) de connexion", color = Atlas.Grey, fontSize = 12.sp) }
                Text(fc(t.price), color = Color.White, fontWeight = FontWeight.SemiBold) }
            Divider(color = Atlas.Line) } }
        Spacer(Modifier.weight(1f))
        Column(Modifier.padding(20.dp).navigationBarsPadding()) { WhiteButton("Recharger mon solde", true) { AtlasConfig.install(ctx); onOpenChat(AtlasConfig.ASSISTANT_ID) } }
    }
    confirm?.let { t -> AlertDialog(onDismissRequest = { confirm = null }, containerColor = Atlas.Card, title = { Text("Payer ${fc(t.price)} ?", color = Color.White) },
        text = { Text("${t.label} sera payé avec votre solde (${fc(AtlasConnectManager.state?.balance ?: balance)}).", color = Atlas.Grey) },
        confirmButton = { TextButton({ if (!busy) { busy = true; confirm = null
            scope.launch { val e = withContext(Dispatchers.IO) { AtlasConnectManager.buy(ctx, t) }; busy = false
                msg = e ?: "Abonnement activé : ${t.label}."; if (e == null) back() } } }) { Text("Payer", color = Color.White) } },
        dismissButton = { TextButton({ confirm = null }) { Text("Annuler", color = Atlas.Grey) } }) }
}