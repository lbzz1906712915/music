package com.lbzz.music.data

/** 一首歌。字段与网易云搜索结果对齐，播放地址由 LX 脚本按 platform + songId 解析。 */
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val coverStart: Long,
    val coverEnd: Long,
    val sourceName: String,
    val songId: String = "",
    val platform: String = "wy",
    val lyrics: List<LyricLine> = emptyList(),
)

data class LyricLine(val timeMs: Long, val text: String)

/** 音源脚本。available = 最近一次测试结果，enabled = 用户开关。 */
data class AudioSource(
    val id: String,
    val name: String,
    val version: String,
    val note: String,
    val enabled: Boolean,
    val available: Boolean,
    val platforms: List<String>,
    val qualities: List<String>,
    val failCount: Int = 0,
    val testing: Boolean = false,
    val testResult: Boolean? = null,
)
