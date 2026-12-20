package com.atlasglobe.app.connect

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder

/**
 * Lecture locale d'une configuration collée, SANS Internet et SANS serveur Atlas (comme DarkTunnel) :
 * liens vless / vmess / trojan / ss / hysteria2 / tuic / ssh, sorties sing-box en JSON, listes de liens, abonnements encodés en base64.
 * Le résultat est une liste de « sorties » sing-box que le moteur de l'application lit directement.
 */
object LocalConfig {
    class Result(val outbounds: List<JSONObject>, val info: String)

    private val RAW_OK = setOf("vless", "vmess", "trojan", "shadowsocks", "hysteria2", "hysteria", "tuic", "ssh", "anytls", "socks", "http")
    private val RAW_DROP = listOf("tag", "detour", "bind_interface", "inet4_bind_address", "inet6_bind_address", "routing_mark", "reuse_addr", "netns",
        "connect_timeout", "tcp_fast_open", "tcp_multi_path", "udp_fragment", "domain_resolver", "domain_strategy", "fallback_delay")
    private val FP_OK = setOf("chrome", "firefox", "safari", "ios", "android", "edge", "360", "qq", "random", "randomized")

    fun parse(input: String): Result? {
        val text = (AtlasVault.open(input) ?: input).trim()
        if (text.isEmpty()) return null
        val outs = ArrayList<JSONObject>()
        if (text.startsWith("{") || text.startsWith("[")) runCatching { fromJson(text, outs) }
        if (outs.isEmpty()) {
            var links = text.split(Regex("\\s+")).filter { it.contains("://") }
            if (links.isEmpty()) {                                           // abonnement : tout le texte est en base64
                val d = b64(text.replace(Regex("\\s"), ""))
                if (d != null) links = d.split(Regex("\\s+")).filter { it.contains("://") }
            }
            for (l in links) {
                val o = runCatching { link(l) }.getOrNull()
                if (o != null) outs.add(o)
                if (outs.size >= 8) break
            }
        }
        if (outs.isEmpty()) return null
        val kinds = outs.map { it.optString("type") }.distinct().joinToString("/")
        return Result(outs, kinds + " · " + outs.size + " nœud(s)")
    }

    // ---------------- JSON sing-box ----------------
    private fun fromJson(text: String, outs: MutableList<JSONObject>) {
        val arr: JSONArray = if (text.startsWith("[")) JSONArray(text) else (JSONObject(text).optJSONArray("outbounds") ?: JSONArray())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (!RAW_OK.contains(o.optString("type")) || o.optString("server").isEmpty()) continue
            val c = JSONObject(o.toString())
            for (k in RAW_DROP) c.remove(k)
            if (!c.has("server_port") && !c.has("server_ports")) continue
            outs.add(c)
            if (outs.size >= 8) break
        }
    }

    // ---------------- liens ----------------
    private class L(val scheme: String, val user: String, val pass: String?, val host: String, val port: Int, val q: Map<String, String>)

    private fun dec(s: String): String = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)

    private fun b64(s: String): String? = runCatching {
        val t = s.replace('-', '+').replace('_', '/')
        val padded = t + "=".repeat((4 - t.length % 4) % 4)
        String(Base64.decode(padded, Base64.DEFAULT), Charsets.UTF_8)
    }.getOrNull()?.takeIf { it.isNotEmpty() }

    private fun isIp(h: String) = Regex("^[0-9.]+$").matches(h) || h.contains(':')

    private fun split(link: String, defPort: Int): L? {
        val i = link.indexOf("://"); if (i <= 0) return null
        val scheme = link.substring(0, i).lowercase()
        val rest = link.substring(i + 3).substringBefore('#')
        val query = rest.substringAfter('?', "")
        val auth = rest.substringBefore('?').trimEnd('/')
        val at = auth.lastIndexOf('@')
        val info = if (at >= 0) auth.substring(0, at) else ""
        val hp = if (at >= 0) auth.substring(at + 1) else auth
        val host: String
        val port: Int
        if (hp.startsWith("[")) {
            host = hp.substring(1, hp.indexOf(']'))
            port = hp.substringAfter("]:", "").toIntOrNull() ?: defPort
        } else {
            host = hp.substringBeforeLast(':')
            port = (if (hp.contains(':')) hp.substringAfterLast(':').toIntOrNull() else null) ?: defPort
        }
        if (host.isEmpty()) return null
        val q = HashMap<String, String>()
        for (kv in query.split('&')) { if (kv.contains('=')) q[dec(kv.substringBefore('='))] = dec(kv.substringAfter('=')) }
        return L(scheme, dec(info.substringBefore(':')), if (info.contains(':')) dec(info.substringAfter(':')) else null, host, port, q)
    }

    private fun base(type: String, l: L): JSONObject = JSONObject().put("type", type).put("server", l.host).put("server_port", l.port)

    /** TLS / Reality puis transport (ws, grpc, httpupgrade, h2) depuis les paramètres du lien. false = non pris en charge. */
    private fun secure(o: JSONObject, q: Map<String, String>, host: String, forceTls: Boolean, withTransport: Boolean): Boolean {
        val sec = (q["security"] ?: "none").lowercase()
        val hostHeader = q["host"] ?: ""
        if (forceTls || sec == "tls" || sec == "reality" || sec == "xtls") {
            var sni = q["sni"] ?: q["peer"] ?: ""
            if (sni.isEmpty()) sni = hostHeader
            if (sni.isEmpty() && !isIp(host)) sni = host
            val tls = JSONObject().put("enabled", true)
            if (sni.isNotEmpty()) tls.put("server_name", sni)
            val ins = q["allowInsecure"] ?: q["insecure"] ?: q["allow_insecure"] ?: ""
            if (ins == "1" || ins == "true") tls.put("insecure", true)
            val alpn = q["alpn"] ?: ""
            if (alpn.isNotEmpty()) tls.put("alpn", JSONArray(alpn.split(',')))
            val fp0 = (q["fp"] ?: "").lowercase()
            val fp = if (FP_OK.contains(fp0)) fp0 else ""
            if (sec == "reality") {
                val pbk = q["pbk"] ?: ""
                if (pbk.isEmpty()) return false
                tls.put("reality", JSONObject().put("enabled", true).put("public_key", pbk).put("short_id", q["sid"] ?: ""))
                tls.put("utls", JSONObject().put("enabled", true).put("fingerprint", if (fp.isEmpty()) "chrome" else fp))
            } else if (fp.isNotEmpty()) {
                tls.put("utls", JSONObject().put("enabled", true).put("fingerprint", fp))
            }
            o.put("tls", tls)
        }
        if (!withTransport) return true
        val rawPath = q["path"] ?: "/"
        val path = if (rawPath.isEmpty()) "/" else rawPath
        when ((q["type"] ?: "tcp").lowercase()) {
            "tcp", "" -> { }
            "ws", "websocket" -> {
                val t = JSONObject().put("type", "ws").put("path", path)
                if (hostHeader.isNotEmpty()) t.put("headers", JSONObject().put("Host", hostHeader))
                o.put("transport", t)
            }
            "grpc" -> o.put("transport", JSONObject().put("type", "grpc").put("service_name", q["serviceName"] ?: q["service_name"] ?: ""))
            "httpupgrade" -> {
                val t = JSONObject().put("type", "httpupgrade").put("path", path)
                if (hostHeader.isNotEmpty()) t.put("host", hostHeader)
                o.put("transport", t)
            }
            "h2", "http" -> {
                val t = JSONObject().put("type", "http").put("path", path)
                if (hostHeader.isNotEmpty()) t.put("host", JSONArray(hostHeader.split(',')))
                o.put("transport", t)
            }
            else -> return false
        }
        return true
    }

    /** Protocoles toujours en TLS (hysteria2, tuic) : alpn h3 par défaut. */
    private fun tlsOnly(o: JSONObject, q: Map<String, String>, host: String): Boolean {
        val qq = HashMap<String, String>(q)
        qq["security"] = "tls"
        if (!qq.containsKey("alpn")) qq["alpn"] = "h3"
        return secure(o, qq, host, true, false)
    }

    private fun vmess(link: String): JSONObject? {
        val body = b64(link.substringAfter("://").substringBefore('#')) ?: return null
        val j = JSONObject(body)
        val host = j.optString("add")
        if (host.isEmpty()) return null
        val port = j.optString("port").toIntOrNull() ?: 443
        val scy = j.optString("scy")
        val o = JSONObject().put("type", "vmess").put("server", host).put("server_port", port).put("uuid", j.optString("id"))
            .put("security", if (scy.isEmpty()) "auto" else scy).put("alter_id", j.optString("aid").toIntOrNull() ?: 0)
        val net = j.optString("net")
        val q = HashMap<String, String>()
        q["security"] = if (j.optString("tls") == "tls") "tls" else "none"
        q["sni"] = j.optString("sni"); q["host"] = j.optString("host"); q["path"] = j.optString("path")
        q["type"] = if (net.isEmpty()) "tcp" else net
        q["serviceName"] = j.optString("path"); q["fp"] = j.optString("fp"); q["alpn"] = j.optString("alpn")
        return if (secure(o, q, host, false, true)) o else null
    }

    private fun ss(link: String): JSONObject? {
        val rest = link.substringAfter("://").substringBefore('#').substringBefore('?')
        val method: String
        val password: String
        val hostPort: String
        val at = rest.lastIndexOf('@')
        if (at >= 0) {
            val info = rest.substring(0, at)
            hostPort = rest.substring(at + 1)
            val cred = if (info.contains(':')) dec(info) else (b64(dec(info)) ?: return null)
            method = cred.substringBefore(':'); password = cred.substringAfter(':')
        } else {
            val d = b64(rest) ?: return null
            val a = d.lastIndexOf('@')
            if (a < 0) return null
            hostPort = d.substring(a + 1)
            val cred = d.substring(0, a)
            method = cred.substringBefore(':'); password = cred.substringAfter(':')
        }
        val host = hostPort.substringBeforeLast(':').trim('[', ']')
        val port = hostPort.substringAfterLast(':').trimEnd('/').toIntOrNull() ?: return null
        if (host.isEmpty() || method.isEmpty()) return null
        return JSONObject().put("type", "shadowsocks").put("server", host).put("server_port", port).put("method", method).put("password", password)
    }

    private fun link(raw: String): JSONObject? {
        val s = raw.trim().trimEnd(',', ';')
        val scheme = s.substringBefore("://").lowercase()
        if (scheme == "vmess") return vmess(s)
        if (scheme == "ss") return ss(s)
        if (scheme != "vless" && scheme != "trojan" && scheme != "hysteria2" && scheme != "hy2" && scheme != "tuic" && scheme != "ssh") return null
        val l = split(s, if (scheme == "ssh") 22 else 443) ?: return null
        val pw = l.user + (if (l.pass != null) ":" + l.pass else "")
        return when (scheme) {
            "vless" -> {
                val o = base("vless", l).put("uuid", l.user)
                if ((l.q["flow"] ?: "").contains("xtls-rprx-vision")) o.put("flow", "xtls-rprx-vision")
                if (secure(o, l.q, l.host, false, true)) o else null
            }
            "trojan" -> {
                val o = base("trojan", l).put("password", pw)
                if (secure(o, l.q, l.host, true, true)) o else null
            }
            "hysteria2", "hy2" -> {
                val o = base("hysteria2", l).put("password", pw)
                val obfs = l.q["obfs"] ?: ""
                if (obfs.isNotEmpty()) o.put("obfs", JSONObject().put("type", obfs).put("password", l.q["obfs-password"] ?: ""))
                if (tlsOnly(o, l.q, l.host)) o else null
            }
            "tuic" -> {
                val o = base("tuic", l).put("uuid", l.user).put("password", l.pass ?: "")
                    .put("congestion_control", l.q["congestion_control"] ?: "bbr").put("udp_relay_mode", l.q["udp_relay_mode"] ?: "native")
                if (tlsOnly(o, l.q, l.host)) o else null
            }
            else -> base("ssh", l).put("user", l.user).put("password", l.pass ?: "")
        }
    }
}
