package dev.f50.console

import android.Manifest
import android.app.Activity
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URI
import java.text.DateFormat
import java.util.Date

data class Fault(
    val time: String, val protocol: String, val destination: String, val port: String,
    val failure: String, val rule: String, val route: String,
)

fun parseFaults(text: String): List<Fault> {
    val lines = text.removePrefix("\uFEFF").lineSequence().iterator()
    val header = if (lines.hasNext()) lines.next().split('\t') else emptyList()
    val order = listOf("time", "protocol", "destination", "port", "failure", "rule", "route").map(header::indexOf)
    require(order.all { it >= 0 }) { "日志表头与采集器格式不符" }
    return lines.asSequence().mapNotNull { line ->
        val cells = line.split('\t')
        if (cells.size != header.size || cells[order[0]].isBlank()) null
        else order.map(cells::get).let { Fault(it[0], it[1], it[2], it[3], it[4], it[5], it[6]) }
    }.toList().asReversed().sortedByDescending(Fault::time)
}

fun InputStream.readBounded(maxBytes: Int): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) return output.toByteArray()
        require(output.size() + count <= maxBytes) { "文件超过大小限制" }
        output.write(buffer, 0, count)
    }
}

fun validLogUrl(value: String): Boolean = Service.FILES.accepts(value) &&
    runCatching {
        val uri = URI(value)
        val path = uri.path
        uri.rawQuery == null && uri.rawFragment == null && path.startsWith("/dav/") &&
            path.substringAfterLast('/') == "events.tsv" &&
            path.split('/').none { it == ".." || it == "." } && !path.contains('\\')
    }.getOrDefault(false)

class FaultController(val activity: MainActivity) {
    private val vault = Vault(activity, "logs")
    private val prefs = activity.getSharedPreferences("fault_cache", Activity.MODE_PRIVATE)
    private var job: Job? = null
    var events by mutableStateOf(emptyList<Fault>())
        private set
    var status by mutableStateOf("")
        private set
    var captured by mutableStateOf("")
        private set
    var loaded by mutableStateOf(false)
        private set
    var limit by mutableStateOf(100)
    val config get() = vault.read()

    fun setup(url: String, user: String, password: String): Boolean {
        val wifi = currentWifi(activity)
        if (wifi == null) {
            status = "连到 F50 Wi-Fi 并允许精确位置后再绑定"
            return false
        }
        if (!validLogUrl(url) || user.isBlank() || user.contains(':') || password.isEmpty()) {
            status = "填写 OpenList WebDAV 的 events.tsv 地址及只读账号"
            return false
        }
        return runCatching {
            vault.save(JSONObject().put("url", url).put("user", user).put("password", password).put("wifi", wifi.bssid))
            refresh()
            true
        }.getOrElse { status = "保存读取设置失败"; false }
    }

    fun refresh() {
        job?.cancel()
        job = activity.lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                prefs.getString("body", null)?.let { body ->
                    runCatching { parseFaults(body) }.getOrNull()?.let { data -> data to
                        prefs.getString("label", "").orEmpty() }
                }
            }
            if (saved != null) {
                events = saved.first
                captured = saved.second
                loaded = true
            }
            val settings = config
            if (settings == null) {
                status = "尚未连接 F50 日志。已有 events.tsv 时可直接导入。"
                return@launch
            }
            if (needsLanPermission(activity)) {
                status = "需要局域网权限"
                return@launch
            }
            val wifi = currentWifi(activity)
            if (wifi == null || wifi.bssid != settings.optString("wifi")) {
                status = "当前 Wi-Fi 与已绑定的 F50 不一致"
                return@launch
            }
            status = "正在读取"
            readAndCache("F50 实时读取") {
                val url = settings.getString("url")
                require(validLogUrl(url))
                val conn = connection(url, wifi.network)
                try {
                    val token = Base64.encodeToString(
                        "${settings.getString("user")}:${settings.getString("password")}".toByteArray(), Base64.NO_WRAP)
                    conn.setRequestProperty("Authorization", "Basic $token")
                    when (val code = conn.responseCode) {
                        200 -> conn.inputStream.use { it.readBounded(MAX_BYTES).decodeToString() }
                        401, 403 -> error("账号无法读取此日志（HTTP $code）")
                        404 -> error("未找到日志（HTTP 404）")
                        else -> error("服务返回 HTTP $code")
                    }
                } finally {
                    conn.disconnect()
                }
            }
        }
    }

    fun import(uri: Uri) {
        job?.cancel()
        job = activity.lifecycleScope.launch {
            readAndCache("手动导入") {
                activity.contentResolver.openInputStream(uri)?.use { it.readBounded(MAX_BYTES).decodeToString() }
                    ?: error("文件不可读")
            }
        }
    }

    private suspend fun readAndCache(source: String, read: () -> String) {
        val result = withContext(Dispatchers.IO) {
            runCatching { read().let { text -> text to parseFaults(text) } }
        }
        result.onSuccess { (text, parsed) ->
            val date = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date())
            captured = "$source · $date"
            prefs.edit().putString("body", text).putString("label", captured).apply()
            events = parsed
            loaded = true
            limit = 100
            status = if (parsed.isEmpty()) "读取成功，暂无记录" else "${parsed.size} 条记录"
        }.onFailure {
            val reason = if (it is IllegalArgumentException || it is IllegalStateException) it.message else "暂时无法连接或读取"
            status = "读取失败 · " + reason.orEmpty()
        }
    }

    private companion object {
        const val MAX_BYTES = 8 * 1024 * 1024
    }
}

@Composable
fun FaultPage(controller: FaultController, onBack: () -> Unit, requestLan: () -> Unit) {
    var settings by remember { mutableStateOf(false) }
    var help by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(controller::import) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    Column {
        PageBar("故障记录", onBack) {
            IconButton(onClick = controller::refresh) { Icon(Icons.Default.Refresh, "刷新故障记录") }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text(controller.status, style = MaterialTheme.typography.bodyMedium)
                    if (controller.loaded) Text("记录来源 · ${controller.captured}", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("导入 TSV") }
                        OutlinedButton(onClick = { settings = true }) { Text("连接 F50 日志") }
                    }
                    if (!controller.loaded) TextButton(onClick = { help = true }) { Text("怎么拿到日志？") }
                    if (needsLanPermission(controller.activity)) {
                        TextButton(onClick = requestLan) { Text("允许访问局域网") }
                    }
                }
            }
            items(controller.events.take(controller.limit)) { event ->
                var expanded by remember(event) { mutableStateOf(false) }
                Card(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clickable { expanded = !expanded }) {
                    Column(Modifier.padding(12.dp)) {
                        Text(event.destination + if (event.port.isBlank()) "" else " · ${event.port}",
                            style = MaterialTheme.typography.titleSmall)
                        Text("${event.time} · ${event.failure}", style = MaterialTheme.typography.bodySmall)
                        if (expanded) Text(listOf(event.protocol, event.rule, event.route).filter(String::isNotBlank)
                            .joinToString(" · "), Modifier.padding(top = 6.dp))
                    }
                }
            }
            if (controller.events.size > controller.limit) {
                item { TextButton(onClick = { controller.limit += 100 }) { Text("更多已读取记录") } }
            }
        }
    }
    if (help) AlertDialog(
        onDismissRequest = { help = false },
        title = { Text("怎么拿到日志") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("F50 采集器生成的文件在：\n/mnt/mu300-disk/f50-webfault/events.tsv")
                Text("只看一次：把这个文件复制到手机，然后点「导入 TSV」。")
                Text("自动读取：点「连接 F50 日志」，使用能读取 /f50-fault 的 OpenList 账号。")
                Text("已有其他映射时，使用实际 WebDAV 地址。TF 卡文件里的 /F50 是另一处共享目录。")
            }
        },
        confirmButton = { TextButton(onClick = { help = false }) { Text("知道了") } }
    )
    if (settings) {
        var url by remember { mutableStateOf(controller.config?.optString("url")
            ?: "http://192.168.77.1:5244/dav/f50-fault/events.tsv") }
        var user by remember { mutableStateOf(controller.config?.optString("user").orEmpty()) }
        var password by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { settings = false }, title = { Text("连接 F50 日志") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("预填地址对应 F50 的 /f50-fault。填能读该目录的 OpenList 账号和密码，App 只读取日志。")
                OutlinedTextField(url, { url = it }, label = { Text("events.tsv 完整地址") }, singleLine = true)
                OutlinedTextField(user, { user = it }, label = { Text("用户名") }, singleLine = true)
                OutlinedTextField(password, { password = it }, label = { Text("密码") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation())
                TextButton(onClick = { permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION)) }) { Text("允许读取 Wi-Fi 标识") }
                Text(controller.status, style = MaterialTheme.typography.labelMedium)
            }
        }, confirmButton = {
            TextButton(onClick = { if (controller.setup(url.trim(), user.trim(), password)) settings = false }) {
                Text("绑定并读取")
            }
        }, dismissButton = { TextButton(onClick = { settings = false }) { Text("取消") } })
    }
}
