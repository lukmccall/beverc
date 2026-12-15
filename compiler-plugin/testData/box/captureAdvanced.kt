// Extension members, named arguments, explicit mirror type arguments and property loops are captured;
// captureAdvanced.generated.txt shows them.
import beverc.*
import beverc.model.TType
import beverc.model.TTypeArgument
import beverc.model.TVariance

@Mirror("com.example.Box")
interface BoxMirror<T> {
  fun describe(prefix: String = "Box", suffix: String = "!"): String
  fun <R> map(transform: (T) -> R): BoxMirror<R>
}

@Mirror
interface Tagger {
  fun String.tag(): String
}

@Template
fun Tagger.advanced(box: BoxMirror<Int>): String {
  val parts = mutableListOf(box.describe(suffix = "?"), box.describe("a", "b"), "x".tag())
  parts += box.map { it.toString() }.describe()
  parts += box.callMember<String>("describe", arg("prefix", "p"))
  parts += "s".callExtension<String>("com.example.shout", 2)
  parts += callMemberExtension<String>("tag", "y")
  forEachProperty { name, value -> parts += "$name=$value" }
  return parts.joinToString()
}

fun box(): String {
  val t = template(Tagger::advanced)
  if (t.regularParameters.single().type != TType.Named("com.example.Box", listOf(INT), false)) return "Fail: param type"
  return "OK"
}

private val INT = TTypeArgument.Projection(TVariance.INVARIANT, TType.Class("kotlin/Int", emptyList(), false))
