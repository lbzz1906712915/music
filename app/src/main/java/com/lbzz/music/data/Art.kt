package com.lbzz.music.data

/** 没有封面加载库，用歌曲 ID 稳定映射到一组网易云风格的渐变封面。 */
object Art {

    private val gradients = listOf(
        0xFFF6D365L to 0xFFFDA085L,
        0xFF84FAB0L to 0xFF8FD3F4L,
        0xFFA18CD1L to 0xFFFBC2EBL,
        0xFFFF9A9EL to 0xFFFF6A88L,
        0xFF8EC5FCL to 0xFFC471EDL,
        0xFFFEC163L to 0xFFDE4313L,
        0xFF43E97BL to 0xFF38F9D7L,
        0xFF4FACFEL to 0xFF7C4DFFL,
        0xFFFA709AL to 0xFFFEE140L,
        0xFF30CFD0L to 0xFF330867L,
        0xFFFF9966L to 0xFFFF5E62L,
        0xFF56AB2FL to 0xFFA8E063L,
    )

    fun gradient(seed: String): Pair<Long, Long> {
        var h = 7L
        seed.forEach { h = (h * 31 + it.code) and 0x7FFFFFFFL }
        return gradients[(h % gradients.size).toInt()]
    }
}
