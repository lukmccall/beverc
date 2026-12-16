package beverc.internal.serialization

import beverc.model.ModelSymbol
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.AbstractEncoder
import kotlinx.serialization.encoding.CompositeEncoder
import java.util.IdentityHashMap

@OptIn(ExperimentalSerializationApi::class)
internal class ModelEncoder(private val output: ModelOutput) : AbstractEncoder() {
  override val serializersModule = BevercFormat.serializersModule
  private val symbols = IdentityHashMap<ModelSymbol, Int>()

  // The decoder expects every field in declaration order, including defaults.
  override fun shouldEncodeElementDefault(descriptor: SerialDescriptor, index: Int) = true

  // Polymorphic serializers write a type name followed by the value. The node header already contains the name.
  override fun encodeElement(descriptor: SerialDescriptor, index: Int) =
    !(descriptor.kind is PolymorphicKind && index == 0)

  override fun <T> encodeSerializableValue(serializer: SerializationStrategy<T>, value: T) {
    val descriptor = serializer.descriptor
    if (descriptor.isNode) {
      if (value is ModelSymbol) {
        val existing = symbols[value]
        if (existing != null) {
          output.tag(SYMBOL_REF)
          output.varint(existing)
          return
        }
        symbols[value] = symbols.size
        output.tag(SYMBOL)
      } else {
        output.tag(NODE)
      }
      output.string(descriptor.serialName)
      output.varint(descriptor.elementsCount)
    }
    serializer.serialize(this, value)
  }

  override fun beginCollection(descriptor: SerialDescriptor, collectionSize: Int): CompositeEncoder {
    output.tag(LIST)
    output.varint(collectionSize)
    return this
  }

  override fun encodeNull() = output.tag(NULL)

  override fun encodeBoolean(value: Boolean) = output.tag(if (value) TRUE else FALSE)

  override fun encodeInt(value: Int) {
    output.tag(INT)
    output.varint((value shl 1) xor (value shr 31))
  }

  override fun encodeString(value: String) {
    output.tag(STRING)
    output.string(value)
  }

  override fun encodeEnum(enumDescriptor: SerialDescriptor, index: Int) {
    output.tag(ENUM)
    output.string(enumDescriptor.serialName)
    output.string(enumDescriptor.getElementName(index))
  }
}
