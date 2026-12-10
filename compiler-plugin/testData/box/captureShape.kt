// Captures @Shape classes and checks the rendered shape models.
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

private val EXPECTED_CODEC = """
(shape "CodecShape" CLASS PRIVATE false
  ((typeParam "T" INVARIANT false ()))
  ((named "com.example.Codec" ((projection INVARIANT (typeParam 0 false))) false))
  ((ctor PUBLIC true ()))
  (
    (property "name" PUBLIC ABSTRACT true (class "kotlin/String" () false) false)
    (function "encode" PUBLIC ABSTRACT true false false false _
      (
        (param (value#1 "value") (typeParam 0 false) false _ false false _)
        (param (value#2 "out") (class "java/lang/StringBuilder" () false) false _ false false _))
      (class "kotlin/Unit" () false))
    (property "hits" PUBLIC ABSTRACT false (class "kotlin/Int" () false) true)
    (function "helper" PUBLIC OPEN false false false false _
      (
        (param
          (value#3 "values")
          (class "kotlin/Array" ((projection OUT (typeParam 0 false))) false)
          false
          (typeParam 0 false)
          false
          false
          _))
      (class "kotlin/collections/List" ((projection INVARIANT (typeParam 0 false))) true))
    (function "native" PRIVATE FINAL false false false true _
      (
        (param (value#4 "pointer") (class "kotlin/Long" () false) false _ false false _)
        (param (value#5 "rest") (class "beverc/ParameterSplice" () false) true _ false false _))
      (typeParam 0 false))))
""".trim()

private val EXPECTED_HINT = """
(shape "HintShape" INTERFACE PUBLIC false
  ((typeParam "M" INVARIANT false ()))
  ()
  ()
  (
    (function "module" PUBLIC ABSTRACT false false false false _ () (typeParam 0 false))
    (property "self" PUBLIC ABSTRACT false (this false) false)))
""".trim()

private val EXPECTED_COMPANION = """
(shape "CompanionShape" CLASS PRIVATE false
  ((typeParam "T" INVARIANT false ()))
  ()
  (
    (ctor PRIVATE true
      ((param (value#1 "seed") (class "kotlin/Int" () false) false _ false false _))))
  (
    (property "codec" PUBLIC ABSTRACT false
      (named "com.example.Codec" ((projection INVARIANT (typeParam 0 false))) false)
      false)))
""".trim()

fun box(): String {
  val codec = shape(CodecShape::class)
  val hint = shape(HintShape::class)
  val companion = shape(CompanionShape::class)
  if (codec.memberNames != listOf("name", "encode", "hits", "helper", "native")) return "Fail: members ${codec.memberNames}"
  return when {
    codec.render() != EXPECTED_CODEC -> "Fail, codec rendered:\n${codec.render()}"
    hint.render() != EXPECTED_HINT -> "Fail, hint rendered:\n${hint.render()}"
    companion.render() != EXPECTED_COMPANION -> "Fail, companion rendered:\n${companion.render()}"
    else -> "OK"
  }
}
