package beverc.internal.serialization

import kotlinx.serialization.SerializationException
import java.io.ByteArrayOutputStream

/*
 * A model stores a string table followed by one value. Nodes and enums use fully qualified class names.
 * A symbol is a node that can be referenced later by its index in order of first appearance.
 *
 *   model   := VERSION count (length utf8-bytes)* value
 *   value   := NULL | FALSE | TRUE | INT zigzag | STRING index | ENUM class-index name-index | LIST count value*
 *            | NODE class-index count value* | SYMBOL class-index count value* | SYMBOL_REF index
 *
 * Counts, indexes and lengths use unsigned LEB128. Signed integers use zigzag encoding before LEB128.
 */
private const val VERSION = 2

internal const val NULL = 0
internal const val FALSE = 1
internal const val TRUE = 2
internal const val INT = 3
internal const val STRING = 4
internal const val ENUM = 5
internal const val LIST = 6
internal const val NODE = 7
internal const val SYMBOL = 8
internal const val SYMBOL_REF = 9

internal class ModelOutput {
  private val body = ByteArrayOutputStream()
  private val strings = LinkedHashMap<String, Int>()

  fun tag(value: Int) = body.write(value)
  fun string(value: String) = varint(strings.getOrPut(value) { strings.size })
  fun varint(value: Int) = body.writeVarint(value)

  fun finish(): ByteArray {
    val out = ByteArrayOutputStream()
    out.write(VERSION)
    out.writeVarint(strings.size)
    for (string in strings.keys) {
      val utf8 = string.toByteArray(Charsets.UTF_8)
      out.writeVarint(utf8.size)
      out.write(utf8)
    }
    body.writeTo(out)
    return out.toByteArray()
  }

  private fun ByteArrayOutputStream.writeVarint(value: Int) {
    var rest = value
    while (rest and 0x7F.inv() != 0) {
      write((rest and 0x7F) or 0x80)
      rest = rest ushr 7
    }
    write(rest)
  }
}

internal class ModelInput(private val bytes: ByteArray) {
  private var position = 0
  private val strings: Array<String>

  init {
    val version = byte()
    if (version != VERSION) invalidModel("the model has format version $version, this runtime reads version $VERSION")
    strings = Array(length()) {
      val size = length()
      String(bytes, position, size, Charsets.UTF_8).also { position += size }
    }
  }

  fun peek(): Int {
    if (position == bytes.size) invalidModel("the model ends early")
    return bytes[position].toInt() and 0xFF
  }

  fun byte(): Int = peek().also { position++ }

  fun expect(tag: Int) {
    val actual = byte()
    if (actual != tag) invalidModel("expected tag $tag at byte ${position - 1}, got $actual")
  }

  fun string(): String {
    val index = varint()
    return strings.getOrNull(index) ?: invalidModel("unknown string index $index")
  }

  // Every entry of a string table or list occupies at least one byte.
  fun length(): Int {
    val size = varint()
    if (size !in 0..(bytes.size - position)) invalidModel("invalid length $size at byte $position")
    return size
  }

  fun varint(): Int {
    var result = 0
    for (shift in 0..28 step 7) {
      val byte = byte()
      if (shift == 28 && byte > 0x0F) invalidModel("varint exceeds 32 bits")
      result = result or ((byte and 0x7F) shl shift)
      if (byte < 0x80) return result
    }
    invalidModel("invalid varint")
  }

  /** Select the concrete serializer without consuming the header that it will validate. */
  fun peekName(symbolName: (Int) -> String): String {
    val start = position
    return try {
      when (val tag = byte()) {
        NODE, SYMBOL -> string()
        SYMBOL_REF -> symbolName(varint())
        else -> invalidModel("expected a node at byte $start, got tag $tag")
      }
    } finally {
      position = start
    }
  }

  fun checkEnd() {
    if (position != bytes.size) invalidModel("${bytes.size - position} bytes after the model")
  }
}

internal fun invalidModel(message: String): Nothing = throw SerializationException(message)
