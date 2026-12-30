package com.lbzz.music.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.util.Log
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * 喜欢歌曲的离线文件仓库。
 *
 * 只认“整首下完”的文件：先写 .part，长度核对通过再改名成正式文件。
 * 播放永远只读正式文件，半截内容不会伪装成可播，退出 App 也不会留下不完整文件。
 */
class OfflineStore(context: Context) {

    private val dir = File(context.filesDir, "offline")
    private val ua = "Mozilla/5.0 (Linux; Android 13) Mobile Safari/537.36"

    fun ensureDir(): File {
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun fileFor(id: String): File =
        File(ensureDir(), id.replace(':', '_').replace('/', '_') + ".audio")

    fun exists(id: String): Boolean {
        val file = fileFor(id)
        return file.isFile && file.length() > 200_000L
    }

    fun count(): Int = ensureDir().listFiles()
        ?.count { it.isFile && it.name.endsWith(".audio") } ?: 0

    fun size(): Long = ensureDir().listFiles()
        ?.filter { it.isFile && it.name.endsWith(".audio") }
        ?.sumOf { it.length() } ?: 0L

    fun touch(id: String) {
        runCatching { fileFor(id).setLastModified(System.currentTimeMillis()) }
    }

    fun delete(id: String): Boolean {
        val file = fileFor(id)
        File(dir, file.name + ".part").delete()
        return file.delete()
    }

    fun clear() {
        ensureDir().listFiles()?.forEach { it.delete() }
    }

    /** 返回 (收藏固定缓存, 其余可清理缓存) 的首数与字节数。 */
    fun statsSplit(keepIds: Set<String>): Pair<Pair<Int, Long>, Pair<Int, Long>> {
        val keepNames = keepIds.map { fileFor(it).name }.toSet()
        var fixedSongs = 0
        var fixedBytes = 0L
        var otherSongs = 0
        var otherBytes = 0L
        ensureDir().listFiles()?.forEach { file ->
            if (file.isFile && file.name.endsWith(".audio")) {
                if (file.name in keepNames) {
                    fixedSongs++
                    fixedBytes += file.length()
                } else {
                    otherSongs++
                    otherBytes += file.length()
                }
            }
        }
        return (fixedSongs to fixedBytes) to (otherSongs to otherBytes)
    }

    /** 只清不在收藏里的音频文件，收藏的整首缓存保留。 */
    fun clearExcept(keepIds: Set<String>): Int {
        val keepNames = keepIds.map { fileFor(it).name }.toSet()
        var removed = 0
        ensureDir().listFiles()?.forEach { file ->
            if (file.isFile && file.name.endsWith(".audio") && file.name !in keepNames) {
                if (file.delete()) removed++
            }
        }
        return removed
    }

    /**
     * 下整首。成功才把 .part 改成正式文件（覆盖旧的半截内容）。
     * 服务器给了 Content-Length 就必须收满，防止断网被当成完整。
     */
    fun download(id: String, url: String, expectedDurationMs: Long = 0L): Boolean {
        ensureDir()
        val target = fileFor(id)
        val part = File(dir, target.name + ".part")
        part.delete()
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", ua)
            }
            if (conn.responseCode !in 200..299) {
                Log.w("OfflineStore", "download $id http=${conn.responseCode} url=${url.take(60)}")
                return false
            }
            val total = conn.contentLengthLong
            var written = 0L
            part.outputStream().use { out ->
                conn.inputStream.use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        written += n
                    }
                }
            }
            if (total > 0 && written < total) {
                part.delete()
                return false
            }
            if (written < 200_000L) {
                part.delete()
                return false
            }
            // 下到的文件也核对一下时长，别把几十秒的试听/错歌片段存成整首缓存
            if (expectedDurationMs > 0L) {
                val actualMs = probeDurationMs(part)
                if (actualMs > 0L && isDurationMismatch(actualMs, expectedDurationMs)) {
                    Log.w(
                        "OfflineStore",
                        "download $id duration mismatch got=${actualMs}ms expect=${expectedDurationMs}ms"
                    )
                    part.delete()
                    return false
                }
            }
            target.delete()
            if (!part.renameTo(target)) {
                part.delete()
                return false
            }
            trim(keep = id)
            true
        } catch (e: Exception) {
            Log.w("OfflineStore", "download $id failed: ${e.message}")
            part.delete()
            false
        } finally {
            conn?.disconnect()
        }
    }

    private fun probeDurationMs(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: Exception) {
            Log.w("OfflineStore", "probe duration ${file.name} failed: ${e.message}")
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** 超过上限就删最久没播的，正在下的那首跳过。 */
    fun trim(limit: Long = 3L * 1024 * 1024 * 1024, keep: String? = null) {
        val files = ensureDir().listFiles()
            ?.filter { it.isFile && it.name.endsWith(".audio") }
            ?.sortedBy { it.lastModified() }
            ?: return
        var total = files.sumOf { it.length() }
        val keepName = keep?.let { fileFor(it).name }
        for (file in files) {
            if (total <= limit) break
            if (file.name == keepName) continue
            total -= file.length()
            file.delete()
        }
    }
}
