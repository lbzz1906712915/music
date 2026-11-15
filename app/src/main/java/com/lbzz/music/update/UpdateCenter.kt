package com.lbzz.music.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/** 一条可用的新版本：地址、版本号、大小与 sha256 都来自守护的 /dl/versions.json。 */
data class UpdateItem(
    val versionCode: Long,
    val versionName: String,
    val url: String,
    val size: Long,
    val sha256: String,
)

/** 检查更新的一趟状态机；设置页直接读 [UpdateCenter.state] 渲染。 */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class Latest(val versionName: String) : UpdateState
    data class Downloading(val received: Long, val total: Long) : UpdateState
    data class Failed(val message: String) : UpdateState
    data class Ready(val versionName: String) : UpdateState
}

/**
 * 检查更新与下载安装的入口（用户 2026-11-14 定：不做二次确认，点一下就直接下）。
 *
 * 与方寸的区别：聆本身不连守护，没有可复用的已解析地址，只能把下载地址写死成常量。
 * 代价是电脑换 IP / 隧道换地址后，这个 App 自己就没法更新了，只能手动装一次新版
 * （用户已知并接受）。局域网在前：在家直连快，出门才走隧道。
 */
object UpdateCenter {

    /** 候选基址：局域网优先，隧道兜底。地址变了就得重装一次新版。 */
    private val bases = listOf("http://192.168.1.65:8888", "http://8.137.213.214:16178")

    var state by mutableStateOf<UpdateState>(UpdateState.Idle)
        private set

    /** App 是否在前台。前台时下载完直接拉起安装器；后台拉起会被系统丢弃，只能点通知。 */
    @Volatile
    var foreground: Boolean = false

    /** 当前安装版本的 (versionCode, versionName)。 */
    fun installed(context: Context): Pair<Long, String> {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= 28) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        return code to (info.versionName ?: "")
    }

    /** 是否允许本 App 安装其他应用；没开就直接把用户送到系统开关页。 */
    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openUnknownSources(context: Context) {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    /** 交给系统安装器的 Intent：FileProvider 给可读 URI，安装器自己弹确认框。 */
    fun installIntent(context: Context, apk: File): Intent {
        val uri = FileProvider.getUriForFile(
            context, "${context.packageName}.fileprovider", apk)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /** 点「检查更新」：查清单，有新版就直接开始下载（不弹二次确认）。 */
    fun check(context: Context) {
        if (state is UpdateState.Checking || state is UpdateState.Downloading) return
        val app = context.applicationContext
        state = UpdateState.Checking
        thread(name = "update-check") {
            try {
                val (code, name) = installed(app)
                var item: UpdateItem? = null
                var lastError: Exception? = null
                for (base in bases) {
                    try {
                        item = fetchItem(base, app.packageName)
                        if (item != null) break
                    } catch (e: Exception) {
                        lastError = e
                    }
                }
                if (item == null) {
                    throw lastError ?: IllegalStateException("版本清单里没有聆这一项")
                }
                if (item.versionCode <= code) {
                    state = UpdateState.Latest(name)
                    return@thread
                }
                if (!canInstall(app)) {
                    state = UpdateState.Failed("先在系统设置里允许聆安装应用，再点一次检查更新")
                    openUnknownSources(app)
                    return@thread
                }
                state = UpdateState.Downloading(0, item.size)
                UpdateService.start(app, item)
            } catch (e: Exception) {
                state = UpdateState.Failed(
                    e.message ?: "连不上电脑上的守护，确认同一网络或隧道在线后再试")
            }
        }
    }

    private fun fetchItem(base: String, packageName: String): UpdateItem? {
        val conn = (URL("$base/dl/versions.json").openConnection() as HttpURLConnection).apply {
            connectTimeout = 4000
            readTimeout = 6000
        }
        try {
            if (conn.responseCode !in 200..299) error("版本清单读不到（HTTP ${conn.responseCode}）")
            val items = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                .optJSONArray("items") ?: return null
            for (i in 0 until items.length()) {
                val o = items.optJSONObject(i) ?: continue
                if (o.optString("packageName") != packageName) continue
                val rawUrl = o.optString("url")
                return UpdateItem(
                    versionCode = o.optLong("versionCode"),
                    versionName = o.optString("versionName"),
                    url = if (rawUrl.startsWith("http")) rawUrl else base + rawUrl,
                    size = o.optLong("size"),
                    sha256 = o.optString("sha256"),
                )
            }
            return null
        } finally {
            conn.disconnect()
        }
    }

    /** 服务内部回写状态用（进度、完成、失败都从这里进）。 */
    internal fun publish(next: UpdateState) {
        state = next
    }

    /** 下完的包留个引用：后台完成时用户可能先点回 App，再点「安装」得能直接拉起。 */
    @Volatile private var readyApk: File? = null

    internal fun markReady(apk: File) {
        readyApk = apk
    }

    fun installReady(context: Context): Boolean {
        val apk = readyApk ?: return false
        if (!apk.isFile) return false
        return runCatching { context.startActivity(installIntent(context, apk)) }.isSuccess
    }
}
