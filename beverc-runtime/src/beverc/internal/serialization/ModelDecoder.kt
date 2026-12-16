package beverc.internal.serialization

import beverc.model.ModelSymbol
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.AbstractDecoder

@OptIn(ExperimentalSerializationApi::class)
internal class ModelDecoder(private val input: ModelInput) : AbstractDecoder() {
  override val serializersModule = BevercFormat.serializersModule

  private class Symbol(val typeName: String, val value: ModelSymbol)

  private val symbols = mutableListOf<Symbol>()

  override fun <T> decodeSerializableValue(deserializer: DeserializationStrategy<T>): T {
    val type = deserializer.descriptor
    if (!type.isNode) {
      return deserializer.deserialize(this)
    }

    val fieldCount = decodeInt()
    if (fieldCount < 0) {
      return readSymbol(-fieldCount - 1, type.serialName)
    }

    if (fieldCount != type.elementsCount) {
      invalidModel("${type.serialName} has $fieldCount fields, expected ${type.elementsCount}")
    }

    val value = deserializer.deserialize(this)
    if (value is ModelSymbol) {
      symbols += Symbol(type.serialName, value)
    }

    return value
  }

  private fun <T> readSymbol(index: Int, expectedType: String): T {
    val symbol = symbols.getOrNull(index)
      ?: invalidModel("unknown symbol index $index")

    if (symbol.typeName != expectedType) {
      invalidModel("expected $expectedType, got ${symbol.typeName}")
    }

    @Suppress("UNCHECKED_CAST")
    return symbol.value as T
  }

  override fun decodeSequentially(): Boolean {
    return true
  }

  override fun decodeElementIndex(descriptor: SerialDescriptor): Int =
    invalidModel("expected sequential fields for ${descriptor.serialName}")

  override fun decodeCollectionSize(descriptor: SerialDescriptor): Int {
    return input.length()
  }

  override fun decodeNotNullMark(): Boolean {
    return decodeBoolean()
  }

  override fun decodeBoolean(): Boolean {
    return when (val byte = input.byte()) {
      0 -> false
      1 -> true
      else -> invalidModel("expected a boolean, got $byte")
    }
  }

  override fun decodeInt(): Int {
    return input.int()
  }

  override fun decodeString(): String {
    return input.string()
  }

  override fun decodeEnum(enumDescriptor: SerialDescriptor): Int {
    val entry = decodeString()
    val index = enumDescriptor.getElementIndex(entry)
    if (index < 0) {
      invalidModel("${enumDescriptor.serialName} has no entry $entry")
    }

    return index
  }
}
