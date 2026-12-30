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
    val coverUrl: String = "",
    val lyrics: List<LyricLine> = emptyList(),
    /** 网易云热度 0～100（搜索接口自带，不是收藏数）；拿不到就是 0。 */
    val popularity: Int = 0,
    /** 发行时间（毫秒时间戳，搜索接口自带）；拿不到就是 0。 */
    val publishTime: Long = 0L,
)

/**
 * 音源实际时长和歌曲时长是否明显对不上：短于一分钟而原曲更长直接判坏源；
 * 其余按 10 秒或 10% 的容差比，避免不同码率版本几秒的误差误杀。
 */
fun isDurationMismatch(actualMs: Long, expectedMs: Long): Boolean {
    if (actualMs <= 0L || expectedMs <= 0L) return false
    if (actualMs < 60_000L && expectedMs >= 60_000L) return true
    val diff = kotlin.math.abs(actualMs - expectedMs)
    return diff > maxOf(10_000L, expectedMs / 10)
}

/** 歌单曲目和它加入歌单的时间（毫秒时间戳，拿不到为 0）。 */
data class PlaylistEntry(
    val track: Track,
    val addedAt: Long = 0L,
)

/** 批量补的歌名以外的信息：封面和发行时间，两次搜索都省一次请求。 */
data class SongExtra(
    val coverUrl: String = "",
    val publishTime: Long = 0L,
)

/** 网易云排行榜：id 直接对应官方榜单歌单。group 用于分组展示（网易榜 / 国际榜）。 */
data class RankItem(
    val id: String,
    val name: String,
    val coverUrl: String,
    val note: String,
    val group: String = "网易榜",
    val flag: String = "",
)

data class LyricLine(
    val timeMs: Long,
    val text: String,
    val translation: String = "",
)

/** 搜索结果里的专辑。 */
data class AlbumItem(
    val id: String,
    val name: String,
    val artist: String,
    val coverUrl: String,
    val publishTime: Long = 0L,
)

/** 关注的歌手。 */
data class ArtistItem(
    val id: String,
    val name: String,
    val avatarUrl: String = "",
    val albumSize: Int = 0,
    val musicSize: Int = 0,
)

/** 专辑详情（含曲目）。 */
data class AlbumDetail(
    val name: String,
    val artist: String,
    val coverUrl: String,
    val tracks: List<Track>,
)

/** 一条网易云评论（只读，含点赞数）。 */
data class CommentItem(
    val id: Long,
    val nickname: String,
    val avatarUrl: String,
    val content: String,
    val likedCount: Int,
    val timeMs: Long,
)

data class CommentPage(
    val total: Int,
    val hot: List<CommentItem>,
    val items: List<CommentItem>,
    val hasMore: Boolean,
)

/** 播放模式：列表循环 / 随机播放 / 单曲循环，跟网易云一致。 */
enum class PlayMode(val key: String, val label: String) {
    LIST("list", "列表循环"),
    SHUFFLE("shuffle", "随机播放"),
    SINGLE("single", "单曲循环");

    fun next(): PlayMode = when (this) {
        LIST -> SHUFFLE
        SHUFFLE -> SINGLE
        SINGLE -> LIST
    }

    companion object {
        fun fromKey(key: String?): PlayMode = entries.firstOrNull { it.key == key } ?: LIST
    }
}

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
