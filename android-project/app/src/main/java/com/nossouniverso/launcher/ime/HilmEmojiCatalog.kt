package com.nossouniverso.launcher.ime

data class HilmEmojiCategory(
    val id: String,
    val icon: String,
    val label: String,
    val emojis: List<String>
)

object HilmEmojiCatalog {

    const val CATEGORY_RECENT = "recent"

    val defaultRecents = listOf(
        "😀", "😂", "❤️", "👍", "🔥", "✨", "🙏", "😍",
        "🥳", "😎", "🤔", "👏", "🚀", "😭", "✅", "🇧🇷"
    )

    val categories: List<HilmEmojiCategory> = listOf(
        HilmEmojiCategory(
            id = CATEGORY_RECENT,
            icon = "🕒",
            label = "Recentes",
            emojis = defaultRecents
        ),
        HilmEmojiCategory(
            id = "faces",
            icon = "😀",
            label = "Rostos",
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
            label = "Gestos & Amor",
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
            label = "Tech & HUD",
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
            label = "Comidas",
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
            label = "Símbolos",
            emojis = listOf(
                "✅", "❌", "⚠️", "❗", "❓", "ℹ️", "➕", "➖",
                "➗", "✖️", "➡️", "⬅️", "⬆️", "⬇️", "↗️", "🔄",
                "🔁", "🔔", "🔕", "💬", "💭", "🏁", "🇧🇷", "📍"
            )
        )
    )
}
