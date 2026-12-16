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
      // Every subclass of the sealed `TExpr`, one by one (BevercFormatTest checks that none is missing).
      // `subclassesOfSealed<TExpr>()` would say the same, but it only exists from kotlinx.serialization 1.10,
      // and Kotlin 2.5.0 puts an unshaded 1.9 on the compiler's classpath (bundled in
      // typescript-export-standalone-embeddable, a dependency of kotlin-build-tools-impl), which this plugin then
      // runs against in a Gradle build.
      subclass(TExpr.Const.serializer())
      subclass(TExpr.GetValue.serializer())
      subclass(TExpr.SetValue.serializer())
      subclass(TExpr.Variable.serializer())
      subclass(TExpr.StringConcat.serializer())

      subclass(TExpr.GetObject.serializer())
      subclass(TExpr.GetEnumEntry.serializer())
      subclass(TExpr.GetField.serializer())
      subclass(TExpr.ClassReference.serializer())
      subclass(TExpr.GetClass.serializer())
      subclass(TExpr.TypeOperator.serializer())

      subclass(TExpr.Call.serializer())
      subclass(TExpr.ConstructorCall.serializer())
      subclass(TExpr.Vararg.serializer())
      subclass(TExpr.Spread.serializer())

      subclass(TExpr.Return.serializer())
      subclass(TExpr.Block.serializer())
      subclass(TExpr.When.serializer())
      subclass(TExpr.Loop.serializer())
      subclass(TExpr.Break.serializer())
      subclass(TExpr.Continue.serializer())
      subclass(TExpr.Throw.serializer())
      subclass(TExpr.Try.serializer())

      subclass(TExpr.Lambda.serializer())

      subclass(TExpr.Dynamic.serializer())
      subclass(TExpr.TypeArguments.serializer())
      subclass(TExpr.NamedArgument.serializer())

      subclass(TExpr.ForEachProperty.serializer())
      subclass(TExpr.ForEachParameter.serializer())
      subclass(TExpr.MapParameters.serializer())
      subclass(TExpr.TargetInfo.serializer())
      subclass(TExpr.ParameterInfo.serializer())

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
