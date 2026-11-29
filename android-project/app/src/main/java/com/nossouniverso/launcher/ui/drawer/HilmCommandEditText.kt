package com.nossouniverso.launcher.ui.drawer

import android.content.Context
import android.os.Bundle
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatEditText

class HilmCommandEditText @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = androidx.appcompat.R.attr.editTextStyle
) : AppCompatEditText(context, attrs, defStyleAttr) {

    var onPrivateCommandListener: ((action: String?, data: Bundle?) -> Boolean)? = null

    override fun onPrivateIMECommand(action: String?, data: Bundle?): Boolean {
        val handled = onPrivateCommandListener?.invoke(action, data) == true
        return if (handled) true else super.onPrivateIMECommand(action, data)
    }
}
