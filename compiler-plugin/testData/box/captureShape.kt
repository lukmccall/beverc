// Captures @Shape classes; captureShape.generated.txt shows the shape models.
import beverc.*

@Mirror("com.example.Codec")
interface CodecMirror<T> {
  val name: String
  fun encode(value: T, out: StringBuilder)
}

@Shape
private abstract class CodecShape<T> : CodecMirror<T> {
  abstract override val name: String
  abstract override fun encode(value: T, out: StringBuilder)
  abstract var hits: Int
  open fun helper(vararg values: T): List<T>? = null
  private external fun native(pointer: Long, vararg rest: ParameterSplice): T
}

@Shape
interface HintShape<M> {
  fun module(): M
  val self: This
}

@Shape
private abstract class CompanionShape<T> private constructor(seed: Int) {
  abstract val codec: CodecMirror<T>
}

fun box(): String {
  val codec = shape(CodecShape::class)
  val hint = shape(HintShape::class)
  val companion = shape(CompanionShape::class)
  if (codec.memberNames != listOf("name", "encode", "hits", "helper", "native")) return "Fail: members ${codec.memberNames}"
  if (hint.memberNames != listOf("module", "self")) return "Fail: members ${hint.memberNames}"
  if (!companion.constructors.single().isPrimary) return "Fail: constructor"
  return "OK"
}
