package beverc.internal

import beverc.BevercInternalApi
import beverc.model.ModelNode
import beverc.model.ModelReader
import beverc.model.ModelSymbol
import beverc.model.ModelWriter
import java.io.ByteArrayOutputStream
import java.util.IdentityHashMap

/*
 * The binary format of a baked model. The beverc compiler plugin encodes each captured model ([encodeModel]) and
 * generates a call of [decodeModel] with the encoded model as string constants, so a model of any size costs one small
 * method.
 *
 * A node stores its [modelName] and the ordered fields from [ModelNode.write]. The decoder looks up the
 * corresponding creator in [modelCreators] and checks that it consumes exactly those fields.
 *
 *   model   := VERSION strings value
 *   strings := count (length utf8-bytes)*          each distinct string once: class names, enum entries, values
 *   value   := NULL | FALSE | TRUE | INT zigzag | STRING index | ENUM class-index name-index | LIST count value*
 *            | NODE class-index count value*       a node and its fields
 *            | SYMBOL class-index count value*     the first use of a [ModelSymbol]: it gets the next symbol index
 *            | SYMBOL_REF index                    a later use of a symbol
 *
 * Counts, indexes and lengths are unsigned LEB128 varints; ints are zigzag varints.
 *
 * In a class file, a string constant holds at most 65535 bytes of modified UTF-8, so the bytes are split into chunks
 * that fit. Each byte `b` is the char `(b + 1) and 0xFF`: the common small bytes (kinds, small counts and indexes, and
 * 0) become the chars 1..127, which modified UTF-8 stores in one byte.
 */

private const val VERSION = 1

private const val NULL = 0
private const val FALSE = 1
private const val TRUE = 2
private const val INT = 3
private const val STRING = 4
private const val ENUM = 5
private const val LIST = 6
private const val NODE = 7
private const val SYMBOL = 8
private const val SYMBOL_REF = 9

/** The most bytes of modified UTF-8 one string constant of a class file can hold. */
private const val MAX_CHUNK_BYTES = 65535

/** Encodes [model] as the string constants of the code the beverc compiler plugin generates; see [decodeModel]. */
@BevercInternalApi
public fun encodeModel(model: ModelNode): List<String> {
  val encoder = Encoder()
  encoder.write(model)
  return chunks(encoder.bytes())
}

/**
 * The model that [encodeModel] encoded into [chunks]. The beverc compiler plugin replaces `template(...)` and
 * `shape(...)` with a call of this function.
 */
@BevercInternalApi
public fun decodeModel(vararg chunks: String): ModelNode {
  val value = Decoder(bytes(chunks)).decode()
  return value as? ModelNode ?: mismatch("the model is a ${value?.javaClass?.name}, not a model node")
}

/** Counts only the immediate fields of a node. Its children have their own headers. */
private class FieldCounter : ModelWriter {
  var count = 0
    private set

  override fun write(value: Boolean) { count++ }
  override fun write(value: Int) { count++ }
  override fun write(value: String?) { count++ }
  override fun write(value: Enum<*>) { count++ }
  override fun write(value: ModelNode?) { count++ }
  override fun writeList(values: List<ModelNode?>) { count++ }
}

private class Encoder : ModelWriter {
  private val body = ByteArrayOutputStream()
  private val strings = LinkedHashMap<String, Int>()
  private val symbols = IdentityHashMap<ModelSymbol, Int>()
  private val headers = HashMap<Class<*>, NodeHeader>()

  private class NodeHeader(val nameIndex: Int, val fieldCount: Int)

  // Version 1 needs the count before the fields. Each type writes a fixed set of fields, including nulls.
  private fun header(node: ModelNode): NodeHeader = headers.getOrPut(node.javaClass) {
    val name = modelName(node.javaClass)
    check(name in modelCreators) { "No registered model creator for $name" }
    val counter = FieldCounter()
    node.write(counter)
    NodeHeader(string(name), counter.count)
  }

  override fun write(value: ModelNode?) {
    if (value == null) {
      body.write(NULL)
      return
    }
    if (value is ModelSymbol) {
      val index = symbols[value]
      if (index != null) {
        body.write(SYMBOL_REF)
        body.varint(index)
        return
      }
      symbols[value] = symbols.size
      body.write(SYMBOL)
    } else {
      body.write(NODE)
    }
    val header = header(value)
    body.varint(header.nameIndex)
    body.varint(header.fieldCount)
    value.write(this)
  }

  override fun writeList(values: List<ModelNode?>) {
    body.write(LIST)
    body.varint(values.size)
    for (value in values) write(value)
  }

  override fun write(value: Boolean) {
    body.write(if (value) TRUE else FALSE)
  }

  override fun write(value: Int) {
    body.write(INT)
    body.varint((value shl 1) xor (value shr 31))
  }

  override fun write(value: String?) {
    if (value == null) {
      body.write(NULL)
      return
    }
    body.write(STRING)
    body.varint(string(value))
  }

  override fun write(value: Enum<*>) {
    val name = modelName(value.declaringJavaClass)
    check(name in modelEnums) { "Unregistered model enum $name" }
    body.write(ENUM)
    body.varint(string(name))
    body.varint(string(value.name))
  }

  private fun string(value: String): Int = strings.getOrPut(value) { strings.size }

  fun bytes(): ByteArray {
    val out = ByteArrayOutputStream()
    out.write(VERSION)
    out.varint(strings.size)
    for (string in strings.keys) {
      val utf8 = string.toByteArray(Charsets.UTF_8)
      out.varint(utf8.size)
      out.write(utf8)
    }
    body.writeTo(out)
    return out.toByteArray()
  }

  /** An unsigned LEB128 varint: 7 bits a byte, the high bit set on all but the last. */
  private fun ByteArrayOutputStream.varint(value: Int) {
    var rest = value
    while (rest and 0x7F.inv() != 0) {
      write((rest and 0x7F) or 0x80)
      rest = rest ushr 7
    }
    write(rest)
  }
}

private class Decoder(private val bytes: ByteArray) {
  private var position = 0
  private val strings: Array<String>
  private val symbols = ArrayList<ModelSymbol?>()

  init {
    val version = byte()
    if (version != VERSION) mismatch("the model has format version $version, this runtime reads version $VERSION")
    strings = Array(varint()) {
      val length = varint()
      String(bytes, position, length, Charsets.UTF_8).also { position += length }
    }
  }

  fun decode(): Any? {
    val value = value()
    if (position != bytes.size) mismatch("${bytes.size - position} bytes after the model")
    return value
  }

  private fun value(): Any? {
    return when (val kind = byte()) {
      NULL -> null
      FALSE -> false
      TRUE -> true
      INT -> varint().let { (it ushr 1) xor -(it and 1) }
      STRING -> string()
      ENUM -> enumEntry(string(), string())
      LIST -> List(varint()) { value() }
      NODE -> node()
      SYMBOL -> {
        // Reserved before the fields are read, so the symbol indexes follow the encoder's.
        val index = symbols.size
        symbols += null
        val symbol = node() as? ModelSymbol ?: mismatch("expected a model symbol at index $index")
        symbols[index] = symbol
        symbol
      }
      SYMBOL_REF -> {
        val index = varint()
        symbols.getOrNull(index) ?: mismatch("unknown symbol index $index")
      }
      else -> mismatch("unknown value kind $kind")
    }
  }

  private fun node(): ModelNode {
    val name = string()
    val creator = modelCreators[name] ?: mismatch("no creator for $name")
    val count = varint()
    val reader = NodeFields(name, count)
    val node = try {
      creator.read(reader)
    } catch (e: IllegalArgumentException) {
      mismatch("invalid field ${reader.position} of $name: ${e.message}")
    }
    if (reader.position != count) mismatch("$name read ${reader.position} of $count fields")
    return node
  }

  /** Each nested node has its own field count, even though all nodes share the byte stream. */
  private inner class NodeFields(val name: String, val count: Int) : ModelReader() {
    var position = 0
      private set

    override fun readValue(): Any? {
      if (position >= count) mismatch("$name tried to read past its $count fields")
      position++
      return value()
    }
  }

  private fun enumEntry(className: String, name: String): Enum<*> {
    val entries = modelEnums[className] ?: mismatch("unknown model enum $className")
    return entries.firstOrNull { it.name == name } ?: mismatch("$className has no entry $name")
  }

  private fun string(): String = strings[varint()]

  private fun byte(): Int {
    if (position >= bytes.size) mismatch("the model ends early")
    return bytes[position++].toInt() and 0xFF
  }

  private fun varint(): Int {
    var result = 0
    var shift = 0
    while (true) {
      val byte = byte()
      result = result or ((byte and 0x7F) shl shift)
      if (byte and 0x80 == 0) return result
      shift += 7
    }
  }
}

/** [bytes] as strings that each fit one string constant of a class file. */
private fun chunks(bytes: ByteArray): List<String> {
  val chunks = ArrayList<String>()
  val chunk = StringBuilder()
  var size = 0
  for (byte in bytes) {
    val char = ((byte.toInt() + 1) and 0xFF).toChar()
    // Modified UTF-8 stores the chars 1..127 in one byte, 0 and 128..255 in two.
    val charSize = if (char in '\u0001'..'\u007f') 1 else 2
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

private fun mismatch(message: String): Nothing =
  error("beverc: cannot decode a model; beverc-runtime does not match the beverc plugin that baked it: $message")
