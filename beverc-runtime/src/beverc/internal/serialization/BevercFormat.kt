package beverc.internal.serialization

import beverc.model.ModelNode
import beverc.model.expr.TExpr
import kotlinx.serialization.BinaryFormat
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass

/** A version byte, a table of UTF-8 strings in first-use order, then the model with strings stored as indexes. */
internal const val VERSION = 1

/** Each operation owns its string table and symbol identities. */
internal object BevercFormat : BinaryFormat {

  @OptIn(ExperimentalSerializationApi::class)
  override val serializersModule = SerializersModule {
    polymorphic(ModelNode::class) {
      subclassesOfSealed<TExpr>()
      subclass(TExpr.Branch.serializer())
      subclass(TExpr.Catch.serializer())
      subclass(TExpr.LambdaParameter.serializer())
    }
  }

  override fun <T> encodeToByteArray(serializer: SerializationStrategy<T>, value: T): ByteArray {
    val output = ModelOutput()
    ModelEncoder(output).encodeSerializableValue(serializer, value)
    return output.finish()
  }

  override fun <T> decodeFromByteArray(deserializer: DeserializationStrategy<T>, bytes: ByteArray): T {
    val input = ModelInput(bytes)
    val result = ModelDecoder(input).decodeSerializableValue(deserializer)
    input.checkEnd()
    return result
  }
}

/** Only concrete classes and objects have node headers. Nullable wrappers delegate to the underlying serializer. */
internal val SerialDescriptor.isNode: Boolean
  get() = !isNullable && (kind == StructureKind.CLASS || kind == StructureKind.OBJECT)
