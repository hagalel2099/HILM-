package com.nossouniverso.launcher.ime

import androidx.annotation.StringRes
import com.nossouniverso.launcher.R

data class HilmEmojiCategory(
    val id: String,
    val icon: String,
    @StringRes val labelRes: Int,
    val emojis: List<String>
)

object HilmEmojiCatalog {

    const val CATEGORY_RECENT = "recent"

    val defaultRecents = listOf(
        "😀", "😂", "❤️", "👍", "🔥", "✨", "🙏", "😍",
        "🥳", "😎", "🤔", "👏", "🚀", "😭", "✅", "🌐"
    )

    val categories: List<HilmEmojiCategory> = listOf(
        HilmEmojiCategory(
            id = CATEGORY_RECENT,
            icon = "🕒",
            labelRes = R.string.ime_emoji_cat_recents,
            emojis = defaultRecents
        ),
        HilmEmojiCategory(
            id = "faces",
            icon = "😀",
            labelRes = R.string.ime_emoji_cat_faces,
            emojis = listOf(
                "😀", "😃", "😄", "😁", "😆", "😅", "😂", "🤣",
                "😊", "😇", "🙂", "🙃", "😉", "😌", "😍", "🥰",
                "😘", "😗", "😙", "😚", "😋", "😛", "😝", "😜",
                "🤪", "🤨", "🧐", "🤓", "😎", "🤩", "🥳", "😏",
                "😒", "😞", "😔", "😟", "😕", "🙁", "😣", "😖",
                "😫", "😩", "🥺", "😢", "😭", "😤", "😠", "😡",
                "🤬", "🤯", "😳", "🥵", "🥶", "😱", "😨", "😰",
                "🤗", "🤔", "🤭", "🤫", "🤥", "😶", "😐", "😑",
                "😬", "🙄", "😯", "😦", "😧", "😮", "😲", "🥱",
                "😴", "🤤", "😪", "😵", "🤐", "🥴", "🤢", "😷"
            )
        ),
        HilmEmojiCategory(
            id = "gestures",
            icon = "👍",
            labelRes = R.string.ime_emoji_cat_gestures,
            emojis = listOf(
                "👍", "👎", "👌", "🤌", "🤏", "✌️", "🤞", "🤟",
                "🤘", "🤙", "👈", "👉", "👆", "👇", "☝️", "👋",
                "🤚", "🖐️", "✋", "🖖", "👏", "🙌", "🤲", "🤝",
                "🙏", "✍️", "💪", "👀", "🧠", "🫀", "❤️", "🧡",
                "💛", "💚", "💙", "💜", "🖤", "🤍", "🤎", "💔",
                "❤️‍🔥", "💕", "💞", "💓", "💗", "💖", "💘", "💝"
            )
        ),
        HilmEmojiCategory(
            id = "objects",
            icon = "🔥",
            labelRes = R.string.ime_emoji_cat_tech,
            emojis = listOf(
                "🔥", "✨", "⭐", "🌟", "💫", "⚡", "💥", "💯",
                "🎉", "🎊", "🎈", "🎁", "🏆", "🥇", "🎯", "🎮",
                "🎧", "🎵", "🎶", "🎬", "📸", "📱", "💻", "⌨️",
                "🖥️", "⌚", "💡", "🔑", "🔒", "🔓", "📌", "✏️",
                "📅", "🚀", "🛸", "🌌", "🌙", "☀️", "🌈", "⚙️"
            )
        ),
        HilmEmojiCategory(
            id = "food",
            icon = "☕",
            labelRes = R.string.ime_emoji_cat_food,
            emojis = listOf(
                "☕", "🍵", "🥤", "🧃", "🍺", "🍻", "🥂", "🍷",
                "🍕", "🍔", "🍟", "🌭", "🥪", "🌮", "🌯", "🍝",
                "🍜", "🍣", "🍤", "🍗", "🥩", "🥗", "🍰", "🎂",
                "🧁", "🍫", "🍪", "🍩", "🍎", "🍓", "🍉", "🍌"
            )
        ),
        HilmEmojiCategory(
            id = "symbols",
            icon = "✅",
            labelRes = R.string.ime_emoji_cat_symbols,
            emojis = listOf(
                "✅", "❌", "⚠️", "❗", "❓", "ℹ️", "➕", "➖",
                "➗", "✖️", "➡️", "⬅️", "⬆️", "⬇️", "↗️", "🔄",
                "🔁", "🔔", "🔕", "💬", "💭", "🏁", "🌐", "📍"
            )
        )
    )
}
