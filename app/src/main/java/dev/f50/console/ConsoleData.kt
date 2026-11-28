package dev.f50.console

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import android.net.wifi.WifiManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.SparseArray
import android.webkit.WebView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class ConsoleApp : Application() {
    override fun onCreate() {
        super.onCreate()
        getProcessName().substringAfter(':', "").takeIf(String::isNotEmpty)?.let {
            WebView.setDataDirectorySuffix(it)
        }
    }
}

enum class Service(val title: String, val host: String, val port: Int) {
    LUCI("OpenWrt", "192.168.77.1", 80),
    CLASH("Mihomo 控制器", "192.168.77.1", 9090),
    FILES("OpenList", "192.168.77.1", 5244),
    STOCK("原厂后台", "192.168.0.1", 80),
    TOOLS("UFI 工具箱", "192.168.0.1", 2333);

    val origin get() = "http://$host" + if (port == 80) "" else ":$port"

    fun accepts(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        return uri.scheme == "http" && uri.host == host &&
            (if (uri.port == -1) 80 else uri.port) == port && uri.rawUserInfo == null
    }
}

enum class Entry(val title: String, val caption: String, val service: Service?, val path: String) {
    ZASH("Zashboard", "代理选择", Service.CLASH, "/ui/zashboard/"),
    META("MetaCubeXD", "控制器概览", Service.CLASH, "/ui/metacubexd/"),
    FILES("TF 卡文件", "/F50", Service.FILES, "/F50"),
    FILE_ADMIN("OpenList 管理", "存储与账户", Service.FILES, "/@manage"),
    CLASH("OpenClash 管理", "配置与运行状态", Service.LUCI, "/cgi-bin/luci/admin/services/openclash"),
    LUCI("路由管理", "OpenWrt LuCI", Service.LUCI, "/"),
    LOG("故障记录", "连接异常与规则命中", null, ""),
    STOCK("原厂后台", "192.168.0.1", Service.STOCK, "/"),
    TOOLS("UFI 工具箱", "192.168.0.1:2333", Service.TOOLS, "/");

    val url get() = service?.origin.orEmpty() + path
    val supportsExternalBrowser get() = service == Service.CLASH

    val panelSetupUrl: String?
        get() = when (this) {
            META -> if (EXPERIMENTAL_GLASS) url else "$url#/setup"
            ZASH -> "$url#/setup"
            else -> null
        }
}

fun openBrowser(context: Context, service: Service, url: String, theme: String): Boolean {
    if (!service.accepts(url)) return false
    val darkColor = when {
        url.startsWith(Entry.META.url) -> 0xff101820.toInt()
        service == Service.CLASH -> 0xff161719.toInt()
        service == Service.FILES -> 0xff181a1b.toInt()
        else -> 0xff102325.toInt()
    }
    val lightColor = if (service == Service.FILES) 0xfff6f7f7.toInt() else 0xfff2f6f1.toInt()
    fun barColors(color: Int) = Bundle().apply {
        putInt("android.support.customtabs.extra.TOOLBAR_COLOR", color)
        putInt("androidx.browser.customtabs.extra.NAVIGATION_BAR_COLOR", color)
        putInt("androidx.browser.customtabs.extra.NAVIGATION_BAR_DIVIDER_COLOR", color)
    }
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).putExtras(Bundle().apply {
        putBinder("android.support.customtabs.extra.SESSION", null as IBinder?)
        putInt("android.support.customtabs.extra.TITLE_VISIBILITY", 1)
        putInt("androidx.browser.customtabs.extra.COLOR_SCHEME",
            when (theme) { "light" -> 1; "dark" -> 2; else -> 0 })
        putSparseParcelableArray("androidx.browser.customtabs.extra.COLOR_SCHEME_PARAMS",
            SparseArray<Bundle>().apply {
                put(1, barColors(lightColor))
                put(2, barColors(darkColor))
            })
    })
    for (packageName in listOf("com.android.chrome", null)) {
        try {
            context.startActivity(intent.setPackage(packageName))
            return true
        } catch (_: ActivityNotFoundException) {
            // Another installed browser can handle the same local URL.
        } catch (_: SecurityException) {
            // If no browser is available, the caller can use the embedded view.
        }
    }
    return false
}

const val LAN_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

fun needsLanPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT >= 37 &&
        context.packageManager.getPermissionInfoOrNull(LAN_PERMISSION) &&
        context.checkSelfPermission(LAN_PERMISSION) != PackageManager.PERMISSION_GRANTED

private fun PackageManager.getPermissionInfoOrNull(name: String) =
    runCatching { getPermissionInfo(name, 0) }.isSuccess

data class F50Wifi(val network: Network, val bssid: String)

@Suppress("DEPRECATION")
fun currentWifi(context: Context): F50Wifi? {
    if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
        return null
    }
    val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
    val connectivity = context.getSystemService(ConnectivityManager::class.java)
    val bssid = runCatching { wifi.connectionInfo.bssid }.getOrNull()?.lowercase() ?: return null
    if (bssid == "02:00:00:00:00:00" || bssid == "00:00:00:00:00:00") return null
    val network = connectivity.allNetworks.singleOrNull {
        connectivity.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    } ?: return null
    return F50Wifi(network, bssid)
}

class Vault(context: Context, private val scope: String) {
    private val prefs = context.getSharedPreferences("vault_$scope", Context.MODE_PRIVATE)
    private val alias = "f50_console_$scope"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build())
        }.generateKey()
    }

    fun save(data: JSONObject) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val encoded = Base64.encodeToString(cipher.iv + cipher.doFinal(data.toString().toByteArray()), Base64.NO_WRAP)
        check(prefs.edit().putString("encrypted", encoded).commit())
    }

    fun read(): JSONObject? {
        val encoded = prefs.getString("encrypted", null) ?: return null
        return runCatching {
            val bytes = Base64.decode(encoded, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            }
            JSONObject(cipher.doFinal(bytes.copyOfRange(12, bytes.size)).decodeToString())
        }.getOrNull()
    }

    fun forget() = prefs.edit().clear().commit()
}

fun connection(address: String, network: Network? = null): HttpURLConnection {
    val url = URL(address)
    return ((network?.openConnection(url) ?: url.openConnection()) as HttpURLConnection).apply {
        instanceFollowRedirects = false
        connectTimeout = 3500
        readTimeout = 5000
        useCaches = false
    }
}

enum class Reach(val label: String) {
    CHECKING("检测中"), AVAILABLE("可达"), UNKNOWN("响应待确认"), OFFLINE("未连通"), PERMISSION("需局域网权限")
}

fun probe(service: Service): Reach {
    val conn = runCatching {
        connection(service.origin + if (service == Service.LUCI) "/cgi-bin/luci/" else "/")
    }.getOrElse { return Reach.OFFLINE }
    return try {
        val status = conn.responseCode
        val redirect = runCatching {
            URI(service.origin).resolve(conn.getHeaderField("Location") ?: "").toString()
        }.getOrNull()
        when (status) {
            401, 403 -> Reach.AVAILABLE
            in 300..399 -> if (conn.getHeaderField("Location") != null && redirect != null && service.accepts(redirect)) {
                Reach.AVAILABLE
            } else Reach.UNKNOWN
            in 200..299 -> {
                val html = conn.inputStream.buffered().use { stream ->
                    val buffer = ByteArray(24 * 1024)
                    var offset = 0
                    while (offset < buffer.size) {
                        val read = stream.read(buffer, offset, buffer.size - offset)
                        if (read < 0) break
                        offset += read
                    }
                    buffer.decodeToString(endIndex = offset)
                }
                val markers = if (service == Service.LUCI) {
                    listOf("luci", "openwrt")
                } else listOf("zte", "goform", "uFi", "mifi", "mu300", "index.html", "index.js")
                if (markers.any { html.contains(it, ignoreCase = true) }) Reach.AVAILABLE else Reach.UNKNOWN
            }
            else -> Reach.UNKNOWN
        }
    } catch (_: Exception) {
        Reach.OFFLINE
    } finally {
        conn.disconnect()
    }
}
