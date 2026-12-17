package org.eimg.mboard.translation

import java.io.DataInputStream
import java.io.File

/** Expand MBQ1 in bounded chunks. Only the installer sees the packed representation. */
internal object TranslationWeights {
    fun expand(packed: File, target: File, bytes: Long, work: ModelPack.Work) {
        DataInputStream(packed.inputStream().buffered(128 * 1024)).use { input ->
            require(input.readInt() == 0x4d425131) // MBQ1
            val table = ByteArray(2048)
            val block = ByteArray(16384 * 10)
            val decoded = ByteArray(16384 * 16)
            var remaining = bytes
            target.outputStream().use { output ->
                while (remaining > 0) {
                    work.check()
                    // Negative counts are literal bytes. Positive counts are BF16 weights.
                    val count = input.readInt()
                    if (count < 0) {
                        require(count >= -65536 && -count <= remaining)
                        input.readFully(block, 0, -count)
                        output.write(block, 0, -count)
                        remaining += count
                        continue
                    }
                    require(count > 0 && count % 8 == 0 && count <= remaining / 2)
                    input.readFully(table)
                    var groups = count / 8
                    while (groups > 0) {
                        work.check()
                        val batch = minOf(groups, block.size / 10)
                        input.readFully(block, 0, batch * 10)
                        var dest = 0
                        for (group in 0 until batch) {
                            val start = group * 10
                            // Eight low bytes followed by two upper bits per index, LSB first.
                            var high = (block[start + 8].toInt() and 255) or (block[start + 9].toInt() shl 8)
                            for (j in 0 until 8) {
                                val index = (block[start + j].toInt() and 255) or ((high and 3) shl 8)
                                decoded[dest++] = table[2 * index]
                                decoded[dest++] = table[2 * index + 1]
                                high = high ushr 2
                            }
                        }
                        output.write(decoded, 0, dest)
                        groups -= batch
                    }
                    remaining -= count * 2L
                }
                require(input.read() == -1)
                output.fd.sync()
            }
        }
    }
}
