package com.sylauncher.tv.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.tv.material3.Button

/**
 * Touch / mouse support for the TV components.
 *
 * The launcher was designed for a D-pad remote; on a phone the TV Material
 * Surface / Button / ListItem did not react to finger taps. This modifier adds a
 * plain tap (and optional long-press) detector on the OUTSIDE of the component.
 * Pointer events reach the inner handlers first, so if the component already
 * handles the touch itself it consumes the event and this one stays silent —
 * the action can never fire twice. D-pad behaviour is untouched.
 */
fun Modifier.touchClick(
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = if (!enabled) this else composed {
    val click by rememberUpdatedState(onClick)
    val long by rememberUpdatedState(onLongClick)
    val hasLong = onLongClick != null
    val onLongPress: ((Offset) -> Unit)? =
        if (hasLong) ({ _: Offset -> long?.invoke() }) else null
    pointerInput(hasLong) {
        detectTapGestures(
            onLongPress = onLongPress,
            onTap = { click() },
        )
    }
}

/** tv-material Button + finger taps. Drop-in replacement for Button(onClick) { }. */
@Composable
fun TButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = modifier.touchClick(onClick = onClick),
        content = content,
    )
}
