package com.ganyansosyal.mp3

import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException

/** NewPipeExtractor için OkHttp ile indirici (sunucu gerekmez, YouTube'a telefon doğrudan bağlanır). */
internal class OkIndirici(private val istemci: OkHttpClient) : Downloader() {
    override fun execute(request: Request): Response {
        val yontem = request.httpMethod()
        val veri = request.dataToSend()
        val govde = when {
            veri != null -> veri.toRequestBody()
            yontem == "POST" || yontem == "PUT" -> ByteArray(0).toRequestBody()
            else -> null
        }
        val b = okhttp3.Request.Builder().method(yontem, govde).url(request.url())
        b.header("User-Agent", Sabitler.UA)
        for ((ad, degerler) in request.headers()) {
            b.removeHeader(ad)
            for (d in degerler) b.addHeader(ad, d)
        }
        istemci.newCall(b.build()).execute().use { r ->
            if (r.code == 429) throw ReCaptchaException("reCaptcha", request.url())
            return Response(r.code, r.message, r.headers.toMultimap(), r.body?.string(), r.request.url.toString())
        }
    }
}
