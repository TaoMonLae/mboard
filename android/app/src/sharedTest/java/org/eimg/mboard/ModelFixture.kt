package org.eimg.mboard

import org.eimg.mboard.translation.ModelPack
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Test-only offline fixture, excluded from both app variants. */
internal fun ModelPack.unpack(input: InputStream, work: ModelPack.Work) {
    check(folder.mkdirs())
    ZipInputStream(input.buffered(128 * 1024)).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            val part = parts.singleOrNull { it.name == entry.name } ?: continue
            check(entry.size == part.bytes)
            folder.resolve(part.name).outputStream().use { zip.copyTo(it, 128 * 1024) }
        }
    }
    verify(work)
}
