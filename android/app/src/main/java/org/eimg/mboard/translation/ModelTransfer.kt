package org.eimg.mboard.translation

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Fetch only pinned public artifacts. Never send an editor string or a user-provided URL. */
internal class ModelTransfer(private val open: (String) -> HttpURLConnection = {
    URL(it).openConnection() as HttpsURLConnection
}) {
    class InvalidModel : IOException()
    class Storage : IOException()

    fun fetch(part: ModelPack.Part, file: File, work: ModelPack.Work, base: String = ModelPack.URL) {
        work.check()
        val offset = file.length()
        if (offset == part.bytes) {
            work.advance(offset.toInt())
            return
        }
        val connection = open(base + part.name)
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            connection.useCaches = false
            connection.setRequestProperty("Accept-Encoding", "identity")
            if (offset > 0) connection.setRequestProperty("Range", "bytes=$offset-")
            val start = when (connection.responseCode) {
                200 -> 0L // Range ignored. Truncate before accepting a replacement.
                206 -> {
                    val expected = "bytes $offset-${part.bytes - 1}/${part.bytes}"
                    if (connection.getHeaderField("Content-Range") != expected) throw IOException()
                    offset
                }
                416 -> {
                    file.delete()
                    throw IOException()
                }
                else -> throw IOException()
            }
            val length = connection.contentLengthLong
            if (length >= 0 && length != part.bytes - start) throw IOException()
            work.check()
            connection.inputStream.use { input ->
                FileOutputStream(file, start > 0).use { out ->
                    if (out.channel.size() != start) throw IOException()
                    work.advance(start.toInt())
                    var written = start
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        work.check()
                        val count = input.read(buffer)
                        if (count < 0) break
                        work.check()
                        if (count == 0 || written + count > part.bytes) throw IOException()
                        out.write(buffer, 0, count)
                        written += count
                        work.advance(count)
                    }
                    out.fd.sync()
                    if (written != part.bytes) throw IOException()
                }
            }
        } finally {
            connection.disconnect()
        }
    }
}
