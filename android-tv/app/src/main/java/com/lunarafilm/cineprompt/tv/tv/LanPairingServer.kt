package com.lunarafilm.cineprompt.tv.tv

import android.content.Context
import android.net.wifi.WifiManager
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean

data class LanPairingConfig(
    val siteUrl: String,
    val clientId: String,
    val clientSecret: String,
)

/**
 * Tiny temporary LAN-only HTTP setup page hosted on the NVIDIA Shield while the
 * Setup screen's "Pair from Phone" dialog is open.
 *
 * Lets you scan a QR code from your phone and paste your Cloudflare Access
 * `CF-Access-Client-Id` and `CF-Access-Client-Secret` in 5 seconds instead of
 * typing 60-character secrets with a Shield D-pad remote!
 *
 * Security:
 *  - Only runs while explicitly started from Setup, and stops immediately on save or screen exit.
 *  - Requires a one-time 4-digit PIN displayed on the TV screen before accepting POSTs.
 */
class LanPairingServer(
    private val context: Context,
    private val currentSiteUrl: String,
    private val onConfigReceived: (LanPairingConfig) -> Unit,
) {
    val pin: String = (1000 + SecureRandom().nextInt(9000)).toString()
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var workerThread: Thread? = null

    var boundUrl: String? = null
        private set

    fun start(): String? {
        if (!running.compareAndSet(false, true)) return boundUrl
        val ip = resolveLocalIpv4(context) ?: run {
            running.set(false)
            return null
        }
        val socket = runCatching { ServerSocket(0) }.getOrElse {
            running.set(false)
            return null
        }
        serverSocket = socket
        val url = "http://$ip:${socket.localPort}/?pin=$pin"
        boundUrl = url

        workerThread = Thread({
            while (running.get()) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                runCatching {
                    client.soTimeout = 5000
                    handleClient(client)
                }
                runCatching { client.close() }
            }
        }, "CinepromptLanPairing").apply {
            isDaemon = true
            start()
        }
        return url
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        boundUrl = null
    }

    private fun handleClient(socket: java.net.Socket) {
        val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
        val requestLine = reader.readLine() ?: return
        val parts = requestLine.split(" ")
        val method = parts.getOrNull(0) ?: "GET"

        var contentLength = 0
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
            if (line.startsWith("Content-Length:", ignoreCase = true)) {
                contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
            }
        }

        val out = socket.getOutputStream()
        if (method.equals("GET", ignoreCase = true)) {
            writeHtml(out, 200, "OK", renderFormPage(status = null))
            return
        }

        if (method.equals("POST", ignoreCase = true)) {
            val len = contentLength.coerceIn(0, 16_384)
            val buf = CharArray(len)
            var read = 0
            while (read < len) {
                val n = reader.read(buf, read, len - read)
                if (n <= 0) break
                read += n
            }
            val body = String(buf, 0, read)
            val params = parseForm(body)
            val submittedPin = params["pin"].orEmpty().trim()
            val siteUrl = params["site_url"].orEmpty().trim().ifBlank { currentSiteUrl }
            val clientId = params["client_id"].orEmpty().trim()
            val clientSecret = params["client_secret"].orEmpty().trim()

            if (submittedPin != pin) {
                writeHtml(out, 403, "Forbidden", renderFormPage("Wrong 4-digit TV PIN. Check your LG OLED screen."))
                return
            }
            if (clientId.isBlank() || clientSecret.isBlank()) {
                writeHtml(out, 400, "Bad Request", renderFormPage("Both CF-Access-Client-Id and CF-Access-Client-Secret are required."))
                return
            }

            writeHtml(
                out,
                200,
                "OK",
                renderSuccessPage(siteUrl),
            )
            onConfigReceived(LanPairingConfig(siteUrl, clientId, clientSecret))
            return
        }

        writeHtml(out, 405, "Method Not Allowed", renderFormPage("Unsupported method"))
    }

    private fun parseForm(raw: String): Map<String, String> =
        raw.split("&")
            .mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) return@mapNotNull null
                val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                k to v
            }.toMap()

    private fun writeHtml(out: java.io.OutputStream, code: Int, reason: String, html: String) {
        val bytes = html.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            append("Content-Type: text/html; charset=utf-8\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.US_ASCII)
        out.write(header)
        out.write(bytes)
        out.flush()
    }

    private fun esc(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun renderFormPage(status: String?): String = """
        <!doctype html>
        <html lang="en">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width,initial-scale=1" />
          <title>Pair Cineprompt TV</title>
          <style>
            body{background:#09090b;color:#f0ece4;font-family:-apple-system,system-ui,sans-serif;margin:0;padding:24px;line-height:1.5}
            .card{max-width:460px;margin:0 auto;background:#121216;border:1px solid #2a2824;border-radius:10px;padding:24px}
            h1{font-family:Georgia,serif;font-weight:500;margin:0 0 6px;color:#f5efe4}
            .kicker{font-family:monospace;font-size:11px;letter-spacing:.18em;text-transform:uppercase;color:#d9a45b;margin-bottom:8px}
            p{color:#a8a298;font-size:14px;margin:0 0 18px}
            label{display:block;font-family:monospace;font-size:11px;text-transform:uppercase;letter-spacing:.12em;color:#d9a45b;margin:14px 0 6px}
            input{width:100%;box-sizing:border-box;background:#08080a;color:#f0ece4;border:1px solid #302d28;border-radius:6px;padding:12px;font-size:15px}
            input:focus{outline:none;border-color:#d9a45b}
            button{margin-top:20px;width:100%;background:#d9a45b;color:#0a0a0c;border:0;border-radius:6px;padding:13px;font-size:15px;font-weight:700;cursor:pointer}
            .err{background:#3a1616;border:1px solid #7f2929;color:#ffd2d2;padding:10px 12px;border-radius:6px;font-size:13px;margin-bottom:14px}
          </style>
        </head>
        <body>
          <div class="card">
            <div class="kicker">Cineprompt · NVIDIA Shield Setup</div>
            <h1>Send Service Token to TV</h1>
            <p>Paste your Cloudflare Access Service Token here so your Shield syncs privately with zero email PIN prompts.</p>
            ${if (status != null) "<div class='err'>${esc(status)}</div>" else ""}
            <form method="POST" action="/">
              <label for="pin">TV Pairing PIN</label>
              <input id="pin" name="pin" value="${esc(pin)}" required />
              <label for="site_url">Cineprompt URL</label>
              <input id="site_url" name="site_url" value="${esc(currentSiteUrl)}" required />
              <label for="client_id">CF-Access-Client-Id</label>
              <input id="client_id" name="client_id" placeholder="xxxxxxxxxxxx.access" autocomplete="off" required />
              <label for="client_secret">CF-Access-Client-Secret</label>
              <input id="client_secret" name="client_secret" type="password" placeholder="cfast_..." autocomplete="off" required />
              <button type="submit">Save to NVIDIA Shield</button>
            </form>
          </div>
        </body>
        </html>
    """.trimIndent()

    private fun renderSuccessPage(siteUrl: String): String = """
        <!doctype html>
        <html lang="en">
        <head><meta charset="utf-8" /><meta name="viewport" content="width=device-width,initial-scale=1" />
        <title>Paired!</title>
        <style>body{background:#09090b;color:#f0ece4;font-family:-apple-system,system-ui,sans-serif;padding:32px;text-align:center}
        .card{max-width:420px;margin:40px auto;background:#121216;border:1px solid #d9a45b;border-radius:10px;padding:28px}
        h1{font-family:Georgia,serif;color:#d9a45b;margin-top:0}p{color:#c9c2b8}</style></head>
        <body><div class="card"><h1>Sent to Shield</h1>
        <p>Cineprompt TV received your Cloudflare Access Service Token for <b>${esc(siteUrl)}</b>, encrypted it in Android Keystore, and is syncing your picks now.</p>
        <p>You can close this tab and look up at your TV.</p></div></body></html>
    """.trimIndent()

    companion object {
        fun resolveLocalIpv4(context: Context): String? {
            // Enumerate active non-loopback IPv4 interfaces (works for Shield Ethernet AND Wi-Fi!)
            val ifaces = runCatching { NetworkInterface.getNetworkInterfaces()?.toList().orEmpty() }.getOrDefault(emptyList())
            val candidates = mutableListOf<String>()
            for (iface in ifaces) {
                if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                for (addr in iface.inetAddresses.toList()) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) {
                            candidates.add(ip)
                        }
                    }
                }
            }
            if (candidates.isNotEmpty()) return candidates.first()

            @Suppress("DEPRECATION")
            return runCatching {
                val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                val ipInt = wm?.connectionInfo?.ipAddress ?: 0
                if (ipInt == 0) return@runCatching null
                "${ipInt and 0xff}.${ipInt shr 8 and 0xff}.${ipInt shr 16 and 0xff}.${ipInt shr 24 and 0xff}"
            }.getOrNull()
        }
    }
}
