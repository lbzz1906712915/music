package com.lbzz.music.ui.common

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString

/**
 * 网易云评论表情：服务端下发的是 "[微笑]" 这类方括号标签，官方图片资源已下线，
 * 这里用 Unicode 表情做等价渲染。未收录的标签保持原样，避免误替换正文里的方括号。
 */
private val NETEASE_EMOJI: Map<String, String> = mapOf(
    // 经典表情
    "微笑" to "😊",
    "大笑" to "😄",
    "爆笑" to "🤣",
    "偷笑" to "😏",
    "憨笑" to "😁",
    "笑哭" to "😭",
    "大哭" to "😭",
    "流泪" to "😢",
    "示爱" to "🥰",
    "亲亲" to "😘",
    "装可爱" to "🥺",
    "可爱" to "🥰",
    "色" to "😍",
    "酷" to "😎",
    "耍酷" to "😎",
    "疑问" to "🤔",
    "疑问脸" to "🤔",
    "惊讶" to "😮",
    "撇嘴" to "😒",
    "生气" to "😠",
    "愤怒" to "😡",
    "委屈" to "🥺",
    "尴尬" to "😬",
    "害羞" to "😳",
    "困" to "😪",
    "晕" to "😵",
    "流汗" to "😓",
    "吐" to "🤮",
    "呕吐" to "🤮",
    "心虚" to "😰",
    "强" to "💪",
    "捂脸" to "🤦",
    "衰" to "😞",
    "哀伤" to "😔",
    "无语" to "😑",
    "开心" to "😄",
    "愉快" to "😄",
    "比心" to "🫶",
    "点赞" to "👍",
    "认可" to "👍",
    "鼓掌" to "👏",
    "举手" to "🙋",
    "抱抱你" to "🤗",
    "许愿" to "🙏",
    "偷窥" to "👀",
    "口罩" to "😷",
    "心碎" to "💔",
    "爱心" to "❤️",
    "红心" to "❤️",
    "紫心" to "💜",
    "蓝心" to "💙",
    "绿心" to "💚",
    "黄心" to "💛",
    "彩虹" to "🌈",
    "烟花" to "🎆",
    "气球" to "🎈",
    "蛋糕" to "🎂",
    "太阳" to "☀️",
    "月亮" to "🌙",
    "星星" to "⭐",
    "钱币" to "💰",
    "啤酒" to "🍺",
    "咖啡" to "☕",
    "音符" to "🎵",
    "耳机" to "🎧",
    "欣赏音乐" to "🎧",
    "EMO听歌" to "🎧",
    "男孩" to "👦",
    "女孩" to "👧",
    "打call" to "📣",
    "VIP" to "💎",
    // 多多系列
    "多多大笑" to "😄",
    "多多笑哭" to "😭",
    "多多耍酷" to "😎",
    "多多无语" to "😑",
    "多多卖萌" to "🥺",
)

private val TAG_REGEX = Regex("[\\[［][^\\[\\]［］]{1,10}[\\]］]")

/** 把评论正文里的网易云表情标签替换成 Unicode 表情；未收录的标签原样保留。 */
fun renderCommentEmoji(text: String): AnnotatedString = buildAnnotatedString {
    var last = 0
    for (m in TAG_REGEX.findAll(text)) {
        val tag = m.value.trim('[', ']', '［', '］')
        val emoji = NETEASE_EMOJI[tag] ?: continue
        append(text.substring(last, m.range.first))
        append(emoji)
        last = m.range.last + 1
    }
    if (last < text.length) append(text.substring(last))
}
