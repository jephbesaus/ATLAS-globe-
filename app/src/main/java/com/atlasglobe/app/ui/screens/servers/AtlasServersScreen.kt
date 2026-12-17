package com.atlasglobe.app.ui.screens.servers
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.horizontalScroll

import android.content.ClipData
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atlasglobe.app.connect.AtlasConfig
import com.atlasglobe.app.data.Api
import com.atlasglobe.app.ui.components.GlobeCanvas
import com.atlasglobe.app.ui.screens.connect.AcGreen
import com.atlasglobe.app.ui.screens.connect.PageScaffold
import com.atlasglobe.app.ui.screens.connect.Pill
import com.atlasglobe.app.ui.screens.register.LineField
import com.atlasglobe.app.ui.screens.register.WhiteButton
import com.atlasglobe.app.ui.theme.Atlas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

// ============================================================ données + appels serveur
data class AsNode(val id: Int, val country: String, val city: String, val flag: String, val ratedMbps: Int, val weekUsedGb: Int, val weekCapGb: Int, val level: String)
data class AsTier(val tier: String, val color: String, val progress: Float, val referrals: Int, val nextThreshold: Int, val activeAccounts: Int, val slots: Int, val freeAvailable: Boolean, val code: String)
data class AsSsh(val username: String, val password: String, val host: String, val port: Int, val payload: String)
data class AsAccount(val id: Int, val label: String, val country: String, val city: String, val flag: String,
    val expiresAt: Long, val expired: Boolean, val published: Boolean, val sni: String, val payload: String, val hostHeader: String,
    val hasSsh: Boolean, val links: Map<String, String>?, val ssh: AsSsh?)
data class AsPlan(val days: Int, val local: Double, val currency: String, val usd: Double)
data class AsCreated(val id: Int, val label: String, val expiresAt: Long, val host: String, val uuid: String, val password: String,
    val sshUser: String?, val sshHost: String, val sshPort: Int, val ports: Map<String, Int>, val sni: String, val payload: String, val hostHeader: String)

private fun tierColor(c: String) = when (c) { "green" -> AcGreen; "yellow" -> Color(0xFFE8B931); else -> Atlas.Alert }
private fun genPassword(): String {
    val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789&#@%"
    val r = SecureRandom(); return (1..10).map { chars[r.nextInt(chars.length)] }.joinToString("")
}

object AtlasServersApi {
    suspend fun nodes(): List<AsNode> = withContext(Dispatchers.IO) {
        val r = Api.signed("GET", "/v1/as/nodes", null); val a = r.json?.optJSONArray("nodes") ?: return@withContext emptyList()
        (0 until a.length()).map { i -> val o = a.getJSONObject(i)
            AsNode(o.getInt("id"), o.getString("country"), o.getString("city"), o.getString("flag"), o.optInt("ratedMbps", 100),
                o.optInt("weekUsedGb", 0), o.optInt("weekCapGb", 1200), o.optString("level", "bas")) }
    }
    suspend fun tier(): AsTier? = withContext(Dispatchers.IO) {
        val r = Api.signed("GET", "/v1/as/tier", null); val o = r.json ?: return@withContext null
        if (!r.ok) return@withContext null
        AsTier(o.optString("tier"), o.optString("color"), o.optDouble("progress", 0.0).toFloat(), o.optInt("referrals"),
            o.optInt("nextThreshold"), o.optInt("activeAccounts"), o.optInt("slots"), o.optBoolean("freeAvailable", true), o.optString("code"))
    }
    suspend fun mine(): List<AsAccount> = withContext(Dispatchers.IO) {
        val r = Api.signed("GET", "/v1/as/mine", null); val a = r.json?.optJSONArray("accounts") ?: return@withContext emptyList()
        (0 until a.length()).map { i -> val o = a.getJSONObject(i)
            val linksObj = o.optJSONObject("links")
            val links = if (linksObj == null) null else linksObj.keys().asSequence().associateWith { k -> linksObj.getString(k) }
            val sshObj = o.optJSONObject("ssh")
            val ssh = if (sshObj == null) null else AsSsh(sshObj.getString("username"), sshObj.getString("password"), sshObj.getString("host"), sshObj.getInt("port"), sshObj.optString("payload"))
            AsAccount(o.getInt("id"), o.getString("label"), o.optString("country"), o.optString("city"), o.optString("flag"),
                o.optLong("expiresAt"), o.optBoolean("expired"), o.optBoolean("published"), o.optString("sni"), o.optString("payload"), o.optString("hostHeader"),
                o.optBoolean("hasSsh"), links, ssh) }
    }
    suspend fun create(nodeId: Int, name: String, host: String): Pair<AsCreated?, String?> = withContext(Dispatchers.IO) {
        val body = JSONObject().put("node", nodeId).put("name", name); if (host.isNotBlank()) body.put("host", host)
        val r = Api.signed("POST", "/v1/as/create", body)
        if (!r.ok) return@withContext null to friendlyCreate(r.code, r.json?.optString("error"))
        val o = r.json!!
        val portsObj = o.getJSONObject("ports")
        val ports = portsObj.keys().asSequence().associateWith { k -> portsObj.getInt(k) }
        AsCreated(o.getInt("id"), o.getString("label"), o.getLong("expiresAt"), o.getString("host"), o.getString("uuid"), o.getString("password"),
            if (o.isNull("sshUser")) null else o.optString("sshUser"), o.optString("sshHost"), o.optInt("sshPort"), ports,
            o.getString("sni"), o.getString("payload"), o.getString("hostHeader")) to null
    }
    private fun friendlyCreate(code: Int, err: String?) = when (err) {
        "slots_full" -> "Vous avez atteint votre limite de serveurs actifs pour votre palier. Attendez l'expiration d'un serveur ou invitez plus de filleuls."
        "free_used" -> "Votre essai gratuit sur cet appareil est déjà utilisé. Invitez 5 filleuls actifs pour débloquer plus de serveurs."
        "panel_unreachable" -> "Ce serveur est momentanément injoignable. Réessayez dans un instant."
        "name" -> "Ce nom n'est pas valable (3 à 20 lettres/chiffres, minuscules)."
        else -> "Création impossible pour le moment. Vérifiez votre connexion et réessayez."
    }
    suspend fun saveConfig(id: Int, sni: String, payload: String, hostHeader: String) = withContext(Dispatchers.IO) {
        Api.signed("POST", "/v1/as/account/$id/config", JSONObject().put("sni", sni).put("payload", payload).put("hostHeader", hostHeader)).ok
    }
    suspend fun reveal(id: Int) = withContext(Dispatchers.IO) { Api.signed("POST", "/v1/as/account/$id/reveal", JSONObject()).ok }
    suspend fun delete(id: Int) = withContext(Dispatchers.IO) { Api.signed("POST", "/v1/as/account/$id/delete", JSONObject()).ok }
    suspend fun publish(id: Int, country: String, operator: String, protocol: String): Boolean = withContext(Dispatchers.IO) {
        Api.signed("POST", "/v1/as/account/$id/publish", JSONObject().put("country", country).put("operator", operator).put("protocol", protocol)).ok
    }
    suspend fun prices(): Pair<String, List<AsPlan>> = withContext(Dispatchers.IO) {
        val r = Api.signed("GET", "/v1/as/prices", null); val o = r.json ?: return@withContext "" to emptyList()
        val arr = o.optJSONArray("plans") ?: JSONArray()
        o.optString("country") to (0 until arr.length()).map { i -> val p = arr.getJSONObject(i)
            AsPlan(p.getInt("days"), p.getDouble("local"), p.getString("currency"), p.getDouble("usd")) }
    }
    suspend fun pay(days: Int) = withContext(Dispatchers.IO) { Api.signed("POST", "/v1/as/pay", JSONObject().put("days", days)).ok }
    suspend fun claim() = withContext(Dispatchers.IO) { Api.signed("POST", "/v1/as/claim", JSONObject()).ok }
    suspend fun referral(): Pair<String, List<Pair<String, Boolean>>> = withContext(Dispatchers.IO) {
        val r = Api.signed("GET", "/v1/as/referral", null); val o = r.json ?: return@withContext "" to emptyList()
        val arr = o.optJSONArray("invitees") ?: JSONArray()
        o.optString("code") to (0 until arr.length()).map { i -> val x = arr.getJSONObject(i); x.getString("name") to x.getBoolean("counted") }
    }
}

// ============================================================ écran principal
@Composable
fun AtlasServersScreen(onBack: () -> Unit, onOpenChat: (String) -> Unit) {
    var page by remember { mutableStateOf("home") }       // home | create/{nodeId} | result | pricing | referral
    var nodes by remember { mutableStateOf<List<AsNode>>(emptyList()) }
    var tier by remember { mutableStateOf<AsTier?>(null) }
    var mine by remember { mutableStateOf<List<AsAccount>>(emptyList()) }
    var selectedNode by remember { mutableStateOf<AsNode?>(null) }
    var created by remember { mutableStateOf<AsCreated?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun reload() { scope.launch { nodes = AtlasServersApi.nodes(); tier = AtlasServersApi.tier(); mine = AtlasServersApi.mine() } }
    LaunchedEffect(Unit) { reload() }

    when {
        page == "pricing" -> PricingPage({ page = "home" }, onOpenChat)
        page == "referral" -> ReferralPage({ page = "home" })
        page.startsWith("create/") && selectedNode != null ->
            CreateAccountPage(selectedNode!!, tier, onBack = { page = "home" }, busy = busy, setBusy = { busy = it },
                onCreated = { c -> created = c; page = "result" })
        page == "result" && created != null ->
            ResultPage(created!!, onBack = { page = "home"; reload() })
        else -> HomePage(nodes, tier, mine, onBack,
            onPickNode = { n -> selectedNode = n; page = "create/${n.id}" },
            onPricing = { page = "pricing" }, onReferral = { page = "referral" },
            onDelete = { id -> scope.launch { if (AtlasServersApi.delete(id)) reload() } },
            onReveal = { id -> scope.launch { AtlasServersApi.reveal(id); reload() } })
    }
}

@Composable
private fun HomePage(nodes: List<AsNode>, tier: AsTier?, mine: List<AsAccount>, onBack: () -> Unit,
                      onPickNode: (AsNode) -> Unit, onPricing: () -> Unit, onReferral: () -> Unit,
                      onDelete: (Int) -> Unit, onReveal: (Int) -> Unit) {
    PageScaffold("Atlas Serveurs", onBack) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
            Spacer(Modifier.height(10.dp))
            // ---- palier du créateur : barre rouge/jaune/verte + code de parrainage ----
            if (tier != null) {
                val col = tierColor(tier.color)
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.06f)).padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Palier " + tier.tier.replaceFirstChar { it.uppercase() }, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(tier.activeAccounts.toString() + " / " + tier.slots + " serveurs actifs", color = Atlas.Grey, fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.1f))) {
                        Box(Modifier.fillMaxWidth(tier.progress.coerceIn(0.03f, 1f)).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(col))
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(tier.referrals.toString() + " filleuls actifs sur " + tier.nextThreshold, color = Atlas.Grey, fontSize = 12.sp)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LinkChip("Mon code : " + tier.code, Icons.Filled.Share, Modifier.weight(1f)) { onReferral() }
                        LinkChip("Payer un forfait", Icons.Filled.Payments, Modifier.weight(1f)) { onPricing() }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
            // ---- serveurs disponibles, défilement horizontal ----
            Text("Serveurs disponibles", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            if (nodes.isEmpty()) Text("Aucun serveur pour le moment.", color = Atlas.Grey, fontSize = 13.sp)
            else LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(nodes, key = { it.id }) { n -> NodeCard(n) { onPickNode(n) } }
            }
            Spacer(Modifier.height(24.dp))
            // ---- mes serveurs ----
            Text("Mes serveurs", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            if (mine.isEmpty()) Text("Vous n'avez encore créé aucun serveur.", color = Atlas.Grey, fontSize = 13.sp)
            else mine.forEach { a -> MineRow(a, onDelete, onReveal); Spacer(Modifier.height(8.dp)) }
            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun NodeCard(n: AsNode, onClick: () -> Unit) {
    val levelColor = when (n.level) { "eleve" -> Atlas.Alert; "moyen" -> Color(0xFFE8B931); else -> AcGreen }
    val levelText = when (n.level) { "eleve" -> "Trafic élevé"; "moyen" -> "Trafic moyen"; else -> "Trafic faible" }
    Column(Modifier.width(170.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.05f))
        .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp)).clickable { onClick() }.padding(14.dp)) {
        Text(n.flag, fontSize = 30.sp)
        Spacer(Modifier.height(8.dp))
        Text(n.country, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(n.city, color = Atlas.Grey, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        Text(n.ratedMbps.toString() + " Mbps", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(levelColor)); Spacer(Modifier.width(5.dp))
            Text(levelText, color = levelColor, fontSize = 11.sp)
        }
        Spacer(Modifier.height(6.dp))
        Text(n.weekUsedGb.toString() + " / " + n.weekCapGb + " Go cette semaine", color = Atlas.Grey, fontSize = 10.sp)
        Box(Modifier.fillMaxWidth().padding(top = 4.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.08f))) {
            Box(Modifier.fillMaxWidth((n.weekUsedGb.toFloat() / n.weekCapGb.toFloat().coerceAtLeast(1f)).coerceIn(0.02f, 1f)).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(levelColor))
        }
    }
}

@Composable
private fun MineRow(a: AsAccount, onDelete: (Int) -> Unit, onReveal: (Int) -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.05f)).clickable(enabled = a.links != null && !a.expired) { details = true }
        .padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(a.flag, fontSize = 22.sp); Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(a.label + if (a.hasSsh) "  ·  SSH + V2RAY" else "  ·  V2RAY", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(if (a.expired) "Expiré" else "Expire le " + day(a.expiresAt), color = if (a.expired) Atlas.Alert else Atlas.Grey, fontSize = 12.sp)
            if (a.published) Text("Publié dans Atlas Connect", color = AcGreen, fontSize = 11.sp)
            else if (a.links == null && !a.expired) Text("Configurations déjà copiées", color = Atlas.Grey, fontSize = 11.sp)
        }
        if (!a.expired && a.links != null) Icon(Icons.Filled.VisibilityOff, "Voir les configurations", tint = Color.White, modifier = Modifier.size(22.dp).clickable { details = true })
        Spacer(Modifier.width(14.dp))
        Icon(Icons.Filled.Delete, "Supprimer", tint = Atlas.Alert, modifier = Modifier.size(22.dp).clickable { confirm = true })
    }
    if (details && a.links != null) AccountDetailsDialog(a) { details = false; onReveal(a.id) }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, containerColor = Atlas.Card,
        title = { Text("Supprimer ce serveur ?", color = Color.White) }, text = { Text("Le compte sera retiré du serveur distant immédiatement.", color = Atlas.Grey) },
        confirmButton = { TextButton({ confirm = false; onDelete(a.id) }) { Text("Supprimer", color = Atlas.Alert) } },
        dismissButton = { TextButton({ confirm = false }) { Text("Annuler", color = Color.White) } })
}

@Composable
private fun AccountDetailsDialog(a: AsAccount, onClose: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Atlas.Black).statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(a.label, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Icon(Icons.Filled.Close, "Fermer", tint = Color.White, modifier = Modifier.clickable { onClose() })
            }
            ConfigTabs(a.links ?: emptyMap(), a.ssh, a.label, Modifier.weight(1f))
        }
    }
}
private fun day(ms: Long): String { val d = java.util.Date(ms); return java.text.SimpleDateFormat("dd/MM/yyyy").format(d) }

@Composable
private fun LinkChip(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(modifier.clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.08f)).clickable { onClick() }.padding(vertical = 10.dp, horizontal = 10.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
        Text(text, color = Color.White, fontSize = 12.sp, maxLines = 1)
    }
}

// ============================================================ création d'un compte
@Composable
private fun CreateAccountPage(node: AsNode, tier: AsTier?, onBack: () -> Unit, busy: Boolean, setBusy: (Boolean) -> Unit, onCreated: (AsCreated) -> Unit) {
    var name by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val valid = Regex("^[a-z0-9_]{3,20}$").matches(name.lowercase())

    if (busy) { LoadingCreate(); return }

    PageScaffold(node.flag + "  " + node.city, onBack) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp)) {
            Text("Nom de votre compte", color = Atlas.Grey, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("atlas", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(2.dp))
                Box(Modifier.weight(1f)) { LineField(name, { name = it.filter { c -> c.isLetterOrDigit() || c == '_' }.take(20).lowercase() }, "votrenom") }
            }
            Spacer(Modifier.height(18.dp))
            Text("Un seul compte vous donne accès à la fois : SSH, VLESS, VMess, Trojan et Shadowsocks. Choisissez simplement l'onglet qui vous intéresse une fois créé.",
                color = Atlas.Grey, fontSize = 12.sp)
            Spacer(Modifier.height(18.dp))
            Text("Votre propre hôte (domaine ou CDN, facultatif)", color = Atlas.Grey, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            LineField(host, { host = it.take(200) }, "Laissez vide pour utiliser l'adresse du serveur")
            Text("Sans hôte personnel, Atlas utilise l'adresse du serveur lui-même comme hôte provisoire.", color = Atlas.Grey, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
            if (err.isNotEmpty()) Text(err, color = Atlas.Alert, fontSize = 13.sp, modifier = Modifier.padding(top = 16.dp))
            Spacer(Modifier.height(26.dp))
            WhiteButton("Créer mon compte", valid) {
                setBusy(true); err = ""
                scope.launch {
                    val (c, e) = AtlasServersApi.create(node.id, name, host)
                    setBusy(false)
                    if (c != null) onCreated(c) else err = e ?: "Erreur inconnue"
                }
            }
        }
    }
}

@Composable
private fun LoadingCreate() {
    val rot = remember { Animatable(0f) }
    LaunchedEffect(Unit) { rot.animateTo(360f, animationSpec = androidx.compose.animation.core.infiniteRepeatable(
        androidx.compose.animation.core.tween(2200, easing = androidx.compose.animation.core.LinearEasing))) }
    Column(Modifier.fillMaxSize().background(Atlas.Black), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        GlobeCanvas(rot.value, 140.dp, color = AcGreen)
        Spacer(Modifier.height(20.dp))
        Text("Création en cours…", color = Color.White, fontSize = 16.sp)
    }
}

/** Les cinq onglets (SSH, VLESS, VMESS, Trojan, SS), chacun avec son bloc de configuration et un bouton Copier, comme sur une fiche de panel VPN classique. */
@Composable
private fun ConfigTabs(links: Map<String, String>, ssh: AsSsh?, label: String, modifier: Modifier = Modifier) {
    val tabs = (if (ssh != null) listOf("ssh") else emptyList()) + listOf("vless", "vmess", "trojan", "shadowsocks").filter { links.containsKey(it) }
    var tab by remember(tabs) { mutableStateOf(tabs.firstOrNull() ?: "") }
    val clip = LocalClipboardManager.current
    Column(modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text("Vos configurations", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text("Choisissez un protocole", color = Atlas.Grey, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tabs.forEach { t ->
                val sel = tab == t
                Box(Modifier.clip(RoundedCornerShape(8.dp)).background(if (sel) AcGreen else Color.White.copy(alpha = 0.08f))
                    .clickable { tab = t }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(t.uppercase().let { if (it == "SHADOWSOCKS") "SS" else it }, color = if (sel) Color.Black else Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        if (tab == "ssh" && ssh != null) {
            ConfigBlock("SSH par-dessus WebSocket", "Utilisez l'hôte et le payload avec vos identifiants.") {
                KV("Hôte", ssh.host); KV("Port", ssh.port.toString()); KV("Utilisateur", ssh.username); KV("Mot de passe", ssh.password)
                Spacer(Modifier.height(10.dp))
                MonoBox(ssh.payload)
                Spacer(Modifier.height(10.dp))
                LinkChip("Copier les identifiants SSH", Icons.Filled.ContentCopy, Modifier.fillMaxWidth()) {
                    clip.setText(AnnotatedString("Host: ${ssh.host}\nPort: ${ssh.port}\nUser: ${ssh.username}\nPassword: ${ssh.password}\nPayload: ${ssh.payload}"))
                }
            }
        } else if (tab.isNotEmpty() && links[tab] != null) {
            ConfigBlock(tab.uppercase() + " (lien prêt à coller)", "Collez ce lien directement dans votre application VPN.") {
                MonoBox(links[tab]!!)
                Spacer(Modifier.height(10.dp))
                LinkChip("Copier le lien " + tab.uppercase(), Icons.Filled.ContentCopy, Modifier.fillMaxWidth()) { clip.setText(AnnotatedString(links[tab]!!)) }
            }
        }
    }
}
@Composable private fun ConfigBlock(title: String, subtitle: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp)).padding(16.dp)) {
        Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, color = Atlas.Grey, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
        content()
    }
}
@Composable private fun MonoBox(text: String) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.06f)).padding(12.dp)) {
        Text(text, color = Color.White, fontSize = 12.sp)
    }
}

// ============================================================ résultat : identifiants, SNI/payload, publication
@Composable
private fun ResultPage(c: AsCreated, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var sni by remember { mutableStateOf(c.sni) }
    var payload by remember { mutableStateOf(c.payload) }
    var hostHeader by remember { mutableStateOf(c.hostHeader) }
    var saved by remember { mutableStateOf(false) }
    var showPublish by remember { mutableStateOf(false) }
    BackHandler { onBack() }
    val links = remember(c, sni, hostHeader) { buildAllLinksLocal(c, sni, hostHeader) }
    val ssh = c.sshUser?.let { AsSsh(it, c.password, c.sshHost, c.sshPort, payload) }
    PageScaffold("Votre compte est prêt", onBack) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp)) {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AcGreen.copy(alpha = 0.1f)).border(1.dp, AcGreen, RoundedCornerShape(16.dp)).padding(16.dp)) {
                Column {
                    Row { Text("✓ ", color = AcGreen, fontSize = 15.sp); Text("Compte créé avec succès", color = AcGreen, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
                    Spacer(Modifier.height(10.dp))
                    KV("Nom", c.label); KV("Hôte", c.host); KV("Validité", "jusqu'au " + day(c.expiresAt))
                    if (c.sshUser == null) Text("SSH non proposé sur ce serveur pour le moment.", color = Atlas.Grey, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
            Spacer(Modifier.height(20.dp))
            Text("Réglages (modifiables avant de publier)", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            LineField(sni, { sni = it; saved = false }, "SNI")
            Spacer(Modifier.height(10.dp))
            LineField(hostHeader, { hostHeader = it; saved = false }, "Host")
            Spacer(Modifier.height(10.dp))
            LineField(payload, { payload = it; saved = false }, "Payload")
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LinkChip("Régénérer par défaut", Icons.Filled.Autorenew, Modifier.weight(1f)) {
                    val def = smartDefaultsLocal(); sni = def.first; hostHeader = def.second; payload = def.third; saved = false
                }
                LinkChip(if (saved) "Enregistré ✓" else "Enregistrer et sécuriser", Icons.Filled.Lock, Modifier.weight(1f)) {
                    scope.launch { if (AtlasServersApi.saveConfig(c.id, sni, payload, hostHeader)) saved = true }
                }
            }
            Spacer(Modifier.height(22.dp))
            ConfigTabs(links, ssh, c.label)
            Spacer(Modifier.height(10.dp))
            WhiteButton("Publier dans Atlas Connect", true) { showPublish = true }
            Spacer(Modifier.height(10.dp))
            Text("Une fois publié, ce serveur apparaît tout de suite pour les clients du pays choisi, dans l'écran Atlas Connect.", color = Atlas.Grey, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(30.dp))
        }
    }
    if (showPublish) PublishDialog(c.id, { showPublish = false }, { showPublish = false; onBack() })
}
@Composable private fun KV(k: String, v: String) {
    Row(Modifier.padding(vertical = 2.dp)) { Text(k + " : ", color = Atlas.Grey, fontSize = 13.sp); Text(v, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
}
private fun smartDefaultsLocal(): Triple<String, String, String> {
    val h = "whatsapp.net"; return Triple(h, h, "GET / HTTP/1.1[crlf]Host: $h[crlf]Upgrade: websocket[crlf][crlf]")
}
private fun buildAllLinksLocal(c: AsCreated, sni: String, hostHeader: String): Map<String, String> {
    fun qp(proto: String) = "type=ws&host=" + hostHeader + "&path=%2Fatlas-" + proto + "&sni=" + sni + "&security=tls"
    val out = HashMap<String, String>()
    c.ports["vless"]?.let { out["vless"] = "vless://" + c.uuid + "@" + c.host + ":" + it + "?" + qp("vless") + "&flow=xtls-rprx-vision#" + c.label }
    c.ports["trojan"]?.let { out["trojan"] = "trojan://" + c.password + "@" + c.host + ":" + it + "?" + qp("trojan") + "#" + c.label }
    c.ports["vmess"]?.let { p -> val j = org.json.JSONObject().put("v", "2").put("ps", c.label).put("add", c.host).put("port", p)
        .put("id", c.uuid).put("net", "ws").put("path", "/atlas-vmess").put("host", hostHeader).put("tls", "tls").put("sni", sni)
        out["vmess"] = "vmess://" + android.util.Base64.encodeToString(j.toString().toByteArray(), android.util.Base64.NO_WRAP) }
    c.ports["shadowsocks"]?.let { out["shadowsocks"] = "ss://" + android.util.Base64.encodeToString(("aes-256-gcm:" + c.password).toByteArray(), android.util.Base64.NO_WRAP) + "@" + c.host + ":" + it + "#" + c.label }
    return out
}
@Composable
private fun PublishDialog(accountId: Int, onDismiss: () -> Unit, onDone: () -> Unit) {
    var country by remember { mutableStateOf("") }
    var operator by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    AlertDialog(onDismissRequest = onDismiss, containerColor = Atlas.Card,
        title = { Text("Publier dans Atlas Connect", color = Color.White) },
        text = {
            Column {
                Text("Choisissez le pays et l'opérateur où cette URL fonctionne.", color = Atlas.Grey, fontSize = 13.sp)
                Spacer(Modifier.height(14.dp))
                LineField(country, { country = it.uppercase().take(2) }, "Code pays (ex. CD)")
                Spacer(Modifier.height(10.dp))
                LineField(operator, { operator = it.take(30) }, "Opérateur (ex. Orange, Vodacom)")
                Spacer(Modifier.height(10.dp))
                Text("Protocole publié : VLESS (le plus rapide et le plus discret)", color = Atlas.Grey, fontSize = 12.sp)
            }
        },
        confirmButton = { TextButton({ scope.launch { if (AtlasServersApi.publish(accountId, country, operator, "vless")) onDone() } }, enabled = country.length == 2) { Text("Publier", color = AcGreen) } },
        dismissButton = { TextButton(onDismiss) { Text("Annuler", color = Color.White) } })
}

// ============================================================ tarifs + paiement
@Composable
private fun PricingPage(onBack: () -> Unit, onOpenChat: (String) -> Unit) {
    var country by remember { mutableStateOf("") }
    var plans by remember { mutableStateOf<List<AsPlan>>(emptyList()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { val (c, p) = AtlasServersApi.prices(); country = c; plans = p }
    PageScaffold("Tarifs" + if (country.isNotEmpty()) " · $country" else "", onBack) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp)) {
            Text("Sans parrainage, vous pouvez créer un serveur en payant directement, pour la durée de votre choix.", color = Atlas.Grey, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))
            if (plans.isEmpty()) Text("Tarif non disponible pour votre pays pour le moment.", color = Atlas.Grey, fontSize = 13.sp)
            plans.forEach { p ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.05f)).padding(16.dp).padding(bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.days.toString() + " jours", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text((if (p.currency == "USD") "%.2f" else "%.0f").format(p.local) + " " + p.currency + "  (≈ $" + "%.2f".format(p.usd) + ")", color = Atlas.Grey, fontSize = 13.sp)
                    }
                    Box(Modifier.width(110.dp)) { WhiteButton("Payer", true) { scope.launch { if (AtlasServersApi.pay(p.days)) { com.atlasglobe.app.data.ChatRepo.addContact("ATL-ZCLM-YR9B", "Atlas Globe"); onOpenChat("ATL-ZCLM-YR9B") } } } }
                }
                Spacer(Modifier.height(10.dp))
            }
            Text("En touchant « Payer », vous discutez avec Atlas Globe pour finaliser le paiement. Après avoir payé et envoyé votre capture d'écran dans la discussion, touchez « J'ai payé ».", color = Atlas.Grey, fontSize = 12.sp)
            Spacer(Modifier.height(10.dp))
            val ctxp = androidx.compose.ui.platform.LocalContext.current
            WhiteButton("J'ai payé, confirmer", true) { scope.launch { val ok = AtlasServersApi.claim(); android.widget.Toast.makeText(ctxp, if (ok) "Demande envoyée. Vous serez notifié." else "Aucune commande en attente.", android.widget.Toast.LENGTH_LONG).show() } }
            Spacer(Modifier.height(24.dp))
        }
    }
}

// ============================================================ parrainage
@Composable
private fun ReferralPage(onBack: () -> Unit) {
    var code by remember { mutableStateOf("") }
    var invitees by remember { mutableStateOf<List<Pair<String, Boolean>>>(emptyList()) }
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { val (c, l) = AtlasServersApi.referral(); code = c; invitees = l }
    PageScaffold("Mon parrainage", onBack) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp)) {
            Text("Partagez votre code. Un filleul compte dès qu'il a publié quelque chose (une photo, une vidéo, un texte) dans Atlas Globe.",
                color = Atlas.Grey, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.06f)).padding(18.dp), contentAlignment = Alignment.Center) {
                Text(code, color = AcGreen, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
            WhiteButton("Partager mon code", code.isNotEmpty()) {
                val i = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, "Rejoins Atlas Globe avec mon code $code et profite d'Atlas Connect : https://atlasglobe.itch.io/atlas-globe")
                ctx.startActivity(Intent.createChooser(i, null))
            }
            Spacer(Modifier.height(24.dp))
            Text("Mes filleuls (" + invitees.count { it.second } + " actifs sur " + invitees.size + ")", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            if (invitees.isEmpty()) Text("Personne pour le moment.", color = Atlas.Grey, fontSize = 13.sp)
            invitees.forEach { (name, counted) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (counted) Icons.Filled.CheckCircle else Icons.Filled.HourglassEmpty, null, tint = if (counted) AcGreen else Atlas.Grey, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(name, color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text(if (counted) "Actif" else "En attente d'une publication", color = if (counted) AcGreen else Atlas.Grey, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}
