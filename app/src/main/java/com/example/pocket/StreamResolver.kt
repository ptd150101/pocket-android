package com.example.pocket

import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.stream.StreamInfo

/** Run only on a worker thread. URLs expire: resolve again on each audio-mode switch. */
object StreamResolver {
    private val client = OkHttpClient()
    init {
        NewPipe.init(object : Downloader() {
            override fun execute(request: Request): Response {
                val body = request.dataToSend()?.toRequestBody("application/json".toMediaTypeOrNull())
                val builder = okhttp3.Request.Builder().url(request.url())
                    .header("User-Agent", "Mozilla/5.0 (Android; Mobile) AppleWebKit/537.36 Chrome/120.0 Safari/537.36")
                    .method(request.httpMethod(), body)
                request.headers().forEach { (name, values) ->
                    builder.removeHeader(name)
                    values.forEach { builder.addHeader(name, it) }
                }
                client.newCall(builder.build()).execute().use { result ->
                    return Response(result.code, result.message, result.headers.toMultimap(),
                        result.body?.string() ?: "", result.request.url.toString())
                }
            }
        })
    }
    fun resolve(url: String): Pair<String, String> {
        val service = NewPipe.getServiceByUrl(url)
        val info = StreamInfo.getInfo(service, url)
        val stream = info.audioStreams.firstOrNull { it.url != null }
            ?: error("Không có luồng âm thanh cho video này")
        return requireNotNull(stream.url) to info.name
    }
}
