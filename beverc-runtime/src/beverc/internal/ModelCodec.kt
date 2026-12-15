package beverc.internal

import beverc.BevercInternalApi
import beverc.model.ModelNode
import beverc.model.ModelSymbol
import beverc.model.ModelWriter
import java.io.ByteArrayOutputStream
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Modifier
import java.util.IdentityHashMap

/*
 * The binary format of a baked model. The beverc compiler plugin encodes each captured model ([encodeModel]) and
 * generates a call of [decodeModel] with the encoded model as string constants, so a model of any size costs one small
 * method.
 *
 * The format describes itself: a node is its class name and its fields, which are the arguments of the class's primary
 * constructor, in order ([ModelNode.write]). The decoder calls that constructor. A model encoded with another
 * `beverc-runtime` version fails to decode with a message that names the class that does not fit. All model classes and
 * enums are in the `beverc.model` package, so a class name is its binary name without that package: `TExpr$Call`.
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

/** The package of all model classes and enums, which the encoded class names leave out. */
private val MODEL_PACKAGE = ModelNode::class.java.packageName + "."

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
  model.write(encoder)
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

private class Encoder : ModelWriter<Unit> {
  private val body = ByteArrayOutputStream()
  private val strings = LinkedHashMap<String, Int>()
  private val symbols = IdentityHashMap<ModelSymbol, Int>()

  override fun node(node: ModelNode, tag: String, vararg fields: Any?) {
    if (node is ModelSymbol) {
      val index = symbols[node]
      if (index != null) {
        body.write(SYMBOL_REF)
        body.varint(index)
        return
      }
      symbols[node] = symbols.size
      body.write(SYMBOL)
    } else {
      body.write(NODE)
    }
    body.varint(string(className(node.javaClass)))
    body.varint(fields.size)
    fields.forEach(::field)
  }

  private fun field(value: Any?) {
    when (value) {
      null -> body.write(NULL)
      is Boolean -> body.write(if (value) TRUE else FALSE)
      is Int -> {
        body.write(INT)
        body.varint((value shl 1) xor (value shr 31))
      }
      is String -> {
        body.write(STRING)
        body.varint(string(value))
      }
      is Enum<*> -> {
        body.write(ENUM)
        body.varint(string(className(value.declaringJavaClass)))
        body.varint(string(value.name))
      }
      is List<*> -> {
        body.write(LIST)
        body.varint(value.size)
        value.forEach(::field)
      }
      is ModelNode -> value.write(this)
      else -> error("Not a model field: ${value.javaClass.name}")
    }
  }

  private fun string(value: String): Int = strings.getOrPut(value) { strings.size }

  /** The name of [type], a model class or enum, without [MODEL_PACKAGE]. */
  private fun className(type: Class<*>): String {
    val name = type.name
    check(name.startsWith(MODEL_PACKAGE)) { "Not a model class: $name" }
    return name.substring(MODEL_PACKAGE.length)
  }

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
  private val symbols = ArrayList<Any?>()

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
        node().also { symbols[index] = it }
      }
      SYMBOL_REF -> symbols[varint()]
      else -> mismatch("unknown value kind $kind")
    }
  }

  private fun node(): Any {
    val type = modelClass(string())
    val fields = arrayOfNulls<Any?>(varint())
    for (i in fields.indices) {
      fields[i] = value()
    }
    return NODE_FACTORIES.get(type)(fields)
  }

  private fun modelClass(name: String): Class<*> {
    val type = loadClass(name)
    if (!ModelNode::class.java.isAssignableFrom(type)) mismatch("${type.name} is not a model node")
    return type
  }

  private fun enumEntry(className: String, name: String): Enum<*> {
    val type = loadClass(className)
    if (!type.isEnum) mismatch("${type.name} is not a model enum")
    return type.enumConstants.firstOrNull { (it as Enum<*>).name == name } as Enum<*>?
      ?: mismatch("${type.name} has no entry $name")
  }

  /** The model class or enum [name], a name without [MODEL_PACKAGE]. */
  private fun loadClass(name: String): Class<*> {
    return try {
      Class.forName(MODEL_PACKAGE + name, false, ModelNode::class.java.classLoader)
    } catch (_: ClassNotFoundException) {
      mismatch("there is no class $MODEL_PACKAGE$name")
    }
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

/** How each model class is created from its fields: its object, or its primary constructor. */
private val NODE_FACTORIES = object : ClassValue<(Array<Any?>) -> Any>() {
  override fun computeValue(type: Class<*>): (Array<Any?>) -> Any {
    val instance = type.fields.firstOrNull { it.name == "INSTANCE" && Modifier.isStatic(it.modifiers) }
    if (instance != null) {
      val value = instance.get(null)
      return { fields ->
        if (fields.isNotEmpty()) mismatch("${type.name} is an object, but the model gives it ${fields.size} fields")
        value
      }
    }

    // Kotlin's constructor for default arguments is synthetic.
    val constructors = type.constructors.filter { !it.isSynthetic }
    return { fields ->
      val constructor = constructors.singleOrNull { it.parameterCount == fields.size }
        ?: mismatch("${type.name} has no constructor of ${fields.size} parameters")
      try {
        constructor.newInstance(*fields)
      } catch (e: IllegalArgumentException) {
        mismatch("the fields of ${type.name} do not fit its constructor: ${e.message}")
      } catch (e: InvocationTargetException) {
        mismatch("the fields of ${type.name} do not fit its constructor: ${e.targetException}")
      }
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
