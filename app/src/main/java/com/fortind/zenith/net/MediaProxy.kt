package com.fortind.zenith.net

import com.fortind.zenith.auth.FortInstance
import java.net.URLEncoder

private const val INSTANCE_ORIGIN = "https://${FortInstance.HOST}/"

fun proxiedIconUrl(url: String): String =
    if (url.startsWith(INSTANCE_ORIGIN, ignoreCase = true)) {
        url
    } else {
        "${INSTANCE_ORIGIN}proxy/preview.webp?url=${URLEncoder.encode(url, "UTF-8")}&preview=1"
    }
