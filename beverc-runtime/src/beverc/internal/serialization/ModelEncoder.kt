package beverc.internal.serialization

import beverc.model.ModelSymbol
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.AbstractEncoder
import kotlinx.serialization.encoding.CompositeEncoder
import java.util.*

@OptIn(ExperimentalSerializationApi::class)
internal class ModelEncoder(private val output: ModelOutput) : AbstractEncoder() {
  override val serializersModule = BevercFormat.serializersModule
  private val symbols = IdentityHashMap<ModelSymbol, Int>()

  override fun <T> encodeSerializableValue(serializer: SerializationStrategy<T>, value: T) {
    val type = serializer.descriptor
    if (!type.isNode) {
      return serializer.serialize(this, value)
    }

    // A negative field count refers to a previous symbol (-1 for the first, -2 for the second, etc.).
    if (value is ModelSymbol) {
      val index = symbols.putIfAbsent(value, symbols.size)
      if (index != null) {
        return encodeInt(-index - 1)
      }
    }
    encodeInt(type.elementsCount)
    serializer.serialize(this, value)
  }

  override fun beginCollection(descriptor: SerialDescriptor, collectionSize: Int): CompositeEncoder {
    output.length(collectionSize)
    return this
  }

  override fun encodeNull() {
    encodeBoolean(false)
  }

  override fun encodeNotNullMark() {
    encodeBoolean(true)
  }

  override fun encodeBoolean(value: Boolean) {
    output.byte(
      if (value) {
        1
      } else {
        0
      }
    )
  }

  override fun encodeInt(value: Int) {
    output.int(value)
  }

  override fun encodeString(value: String) {
    output.string(value)
  }

  override fun encodeEnum(enumDescriptor: SerialDescriptor, index: Int) {
    encodeString(enumDescriptor.getElementName(index))
  }
}
