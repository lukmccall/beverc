package beverc.internal.serialization

import beverc.model.ModelSymbol
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.AbstractDecoder
import kotlinx.serialization.encoding.CompositeDecoder

@OptIn(ExperimentalSerializationApi::class)
internal class ModelDecoder(private val input: ModelInput) : AbstractDecoder() {
  override val serializersModule = BevercFormat.serializersModule

  private class Symbol(val name: String, val value: ModelSymbol)
  private val symbols = mutableListOf<Symbol>()

  private fun symbol(index: Int): Symbol = symbols.getOrNull(index) ?: invalidModel("unknown symbol index $index")

  // The type and value of a polymorphic node share one header.
  private val polymorphic = object : CompositeDecoder by this {
    override fun decodeStringElement(descriptor: SerialDescriptor, index: Int): String =
      input.peekName { symbol(it).name }
  }

  override fun beginStructure(descriptor: SerialDescriptor): CompositeDecoder =
    if (descriptor.kind is PolymorphicKind) polymorphic else this

  override fun decodeSequentially() = true

  override fun decodeElementIndex(descriptor: SerialDescriptor): Int =
    invalidModel("expected sequential fields for ${descriptor.serialName}")

  override fun <T> decodeSerializableValue(deserializer: DeserializationStrategy<T>): T {
    val descriptor = deserializer.descriptor
    if (!descriptor.isNode) return deserializer.deserialize(this)

    val tag = input.byte()
    if (tag == SYMBOL_REF) {
      val symbol = symbol(input.varint())
      if (symbol.name != descriptor.serialName) invalidModel("expected ${descriptor.serialName}, got ${symbol.name}")
      @Suppress("UNCHECKED_CAST")
      return symbol.value as T
    }

    if (tag != NODE && tag != SYMBOL) invalidModel("expected ${descriptor.serialName}, got tag $tag")
    val name = input.string()
    if (name != descriptor.serialName) invalidModel("expected ${descriptor.serialName}, got $name")
    val count = input.varint()
    if (count != descriptor.elementsCount) {
      invalidModel("$name has $count fields, expected ${descriptor.elementsCount}")
    }

    val result = deserializer.deserialize(this)
    if (result is ModelSymbol) {
      if (tag != SYMBOL) invalidModel("expected a symbol definition for $name")
      // Symbols have no child nodes. Their creation order is also their order in the stream.
      symbols += Symbol(name, result)
    } else if (tag == SYMBOL) {
      invalidModel("$name is not a model symbol")
    }
    return result
  }

  override fun decodeCollectionSize(descriptor: SerialDescriptor): Int {
    input.expect(LIST)
    return input.length()
  }

  override fun decodeNotNullMark() = input.peek() != NULL

  override fun decodeNull(): Nothing? {
    input.expect(NULL)
    return null
  }

  override fun decodeBoolean(): Boolean = when (val tag = input.byte()) {
    TRUE -> true
    FALSE -> false
    else -> invalidModel("expected a boolean, got tag $tag")
  }

  override fun decodeInt(): Int {
    input.expect(INT)
    val value = input.varint()
    return (value ushr 1) xor -(value and 1)
  }

  override fun decodeString(): String {
    input.expect(STRING)
    return input.string()
  }

  override fun decodeEnum(enumDescriptor: SerialDescriptor): Int {
    input.expect(ENUM)
    val name = input.string()
    if (name != enumDescriptor.serialName) invalidModel("expected ${enumDescriptor.serialName}, got $name")
    val entry = input.string()
    val index = enumDescriptor.getElementIndex(entry)
    if (index < 0) invalidModel("$name has no entry $entry")
    return index
  }
}
