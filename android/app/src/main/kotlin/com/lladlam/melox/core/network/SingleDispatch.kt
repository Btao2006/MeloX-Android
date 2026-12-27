package com.lladlam.melox.core.network

import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okio.BufferedSink

/** retryOnConnectionFailure alone does not suppress all HTTP follow-ups (e.g. 503 Retry-After: 0). */
internal fun OkHttpClient.singleDispatch(): OkHttpClient = newBuilder()
    .retryOnConnectionFailure(false).followRedirects(false).followSslRedirects(false).build()

internal fun RequestBody.singleUse(): RequestBody = object : RequestBody() {
    override fun isOneShot() = true
    override fun contentType() = this@singleUse.contentType()
    override fun contentLength() = this@singleUse.contentLength()
    override fun writeTo(sink: BufferedSink) = this@singleUse.writeTo(sink)
}
