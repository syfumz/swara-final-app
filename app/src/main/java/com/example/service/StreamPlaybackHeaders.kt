package com.example.service

object StreamPlaybackHeaders {
    const val DEFAULT_USER_AGENT =
        "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"

    @Volatile
    var activeUserAgent: String = DEFAULT_USER_AGENT
}
