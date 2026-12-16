package beverc.internal

import beverc.BevercInternalApi
import beverc.internal.serialization.BevercFormat
import beverc.model.ModelNode

/** Maximum size of a JVM string constant in modified UTF-8 bytes. */
private const val MAX_CHUNK_BYTES = 65535

/** Encodes [model] as string constants for the compiler plugin to embed in a call to [decodeModel]. */
@BevercInternalApi
public fun encodeModel(model: ModelNode): List<String> {
  return chunks(BevercFormat.encodeToByteArray(ModelNode.serializer(), model))
}

/** Reconstructs a template or shape from the constants the compiler plugin embedded. */
@BevercInternalApi
public fun decodeModel(vararg chunks: String): ModelNode {
  try {
    return BevercFormat.decodeFromByteArray(ModelNode.serializer(), bytes(chunks))
  } catch (e: IllegalArgumentException) {
    throw IllegalStateException(
      "beverc: cannot decode a model; beverc-runtime does not match the beverc plugin that baked it: ${e.message}",
      e,
    )
  }
}

/** Shift bytes by one so the common values 0..126 take a single byte in modified UTF-8. */
private fun chunks(bytes: ByteArray): List<String> {
  val chunks = ArrayList<String>()
  val chunk = StringBuilder()
  var size = 0
  for (byte in bytes) {
    val char = ((byte.toInt() + 1) and 0xFF).toChar()
    // Modified UTF-8 stores the chars 1..127 in one byte, 0 and 128..255 in two.
    val charSize = if (char in '\u0001'..'\u007f') {
      1
    } else {
      2
    }

    if (size + charSize > MAX_CHUNK_BYTES) {
      chunks += chunk.toString()
      chunk.setLength(0)
      size = 0
    }
    chunk.append(char)
    size += charSize
  }
  chunks += chunk.toString()
  return chunks
}

/** The bytes that [chunks] hold; see [chunks]. */
private fun bytes(chunks: Array<out String>): ByteArray {
  val bytes = ByteArray(chunks.sumOf { it.length })
  var i = 0
  for (chunk in chunks) {
    for (char in chunk) {
      bytes[i++] = ((char.code - 1) and 0xFF).toByte()
    }
  }
  return bytes
}
