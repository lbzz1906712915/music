package com.lbzz.music.ui.common

import android.content.Context
import android.content.Intent
import com.lbzz.music.data.Track

/**
 * 分享一首歌：发出去的是网易云那条歌曲链接，不是 App 自己的页面。
 *
 * App 只有家里局域网/隧道能进，别人点开是打不开的；网易云链接谁都能看。
 * 用系统分享面板（微信、QQ、复制链接都行），不点名任何一家。
 */
fun shareNeteaseSong(context: Context, track: Track) {
    val songId = track.songId.ifBlank { track.id.substringAfterLast(':') }
    val url = "https://music.163.com/song?id=$songId"
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, track.title)
        putExtra(Intent.EXTRA_TEXT, "分享单曲《${track.title}》- ${track.artist}\n$url")
    }
    // 从非 Activity 的 context 拉起要 NEW_TASK，否则直接抛异常
    val chooser = Intent.createChooser(send, "分享").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(chooser) }
}
