package com.remotemedia.core

import java.io.File

/**
 * Bridge between media module and network server to avoid circular module dependencies.
 */
object MediaThumbnailBridge {
    var getThumbnail: (suspend (File) -> ByteArray)? = null
}
