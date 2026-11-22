package com.sylauncher.tv.adhan

import kotlinx.coroutines.flow.MutableStateFlow

/** Which prayer's adhan is playing right now (key of Prayer), or null. Shared by service + UI. */
object AdhanState {
    val ringing = MutableStateFlow<String?>(null)
}
