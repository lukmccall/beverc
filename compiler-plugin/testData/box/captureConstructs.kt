// Captures a template that uses many language constructs; captureConstructs.generated.txt shows the model.
import beverc.*
import beverc.model.FunctionTemplate
import beverc.model.ModelNode
import beverc.model.ModelWriter
import beverc.model.TAccessor
import beverc.model.TCallee
import beverc.model.TType

@Template
fun <T : Comparable<T>> This.kitchenSink(
  @Splice prefix: String,
  @Splice limit: Int,
  items: List<T>,
  vararg extra: String,
  separator: String = ", ",
): String {
  val sorted = items.sorted()
  var count = 0
  val result = buildString {
    append(prefix)
    for (item in sorted) {
      if (count >= limit) break
      if (count > 0) append(separator)
      append(item.toString())
      count++
    }
  }
  val kind = when {
    count == 0 -> "empty"
    count < limit -> "partial"
    else -> "full"
  }
  val safe = try {
    extra.joinToString().ifEmpty { null } ?: "none"
  } catch (e: IllegalStateException) {
    throw IllegalArgumentException("unexpected", e)
  } finally {
    count += 0
  }
  var i = 0
  do {
    i++
  } while (i < 3)
  val self = this as Any
  val isString = self is String
  return "$result|$kind|$safe|$i|${self.hashCode() != 0 || !isString}|${listOf(*extra).size}|${Char(65)}|${1.5f}|${2L}"
}

fun box(): String {
  // Generic templates are referenced by name: Kotlin cannot infer `T` for `This::kitchenSink`.
  val t: FunctionTemplate = template("kitchenSink")
  if (t.receiverType !is TType.This) return "Fail: receiver ${t.receiverType}"
  if (t.spliceParameters.map { it.name } != listOf("prefix", "limit")) return "Fail: splices ${t.spliceParameters.map { it.name }}"
  if (t.regularParameters.map { it.name } != listOf("items", "extra", "separator")) return "Fail: params"
  if (t.regularParameters[1].varargElementType == null) return "Fail: vararg"
  if (t.regularParameters[2].defaultValue == null) return "Fail: default value"
  if (t.typeParameters.single().bounds.size != 1) return "Fail: bounds"

  // The dump leaves out callable signatures: check the references to the standard library here.
  val callables = callables(t)
  val buildString = callables.any {
    it.packageFqName == "kotlin.text" && it.className == null && it.name == "buildString" && it.accessor == TAccessor.FUNCTION
  }
  if (!buildString) return "Fail: no buildString in $callables"
  val sorted = callables.any {
    it.packageFqName == "kotlin.collections" && it.name == "sorted" && it.signature == "1|ekotlin/collections/Iterable<#T>"
  }
  if (!sorted) return "Fail: no sorted in $callables"
  return "OK"
}

/** Every callable that [model] calls. */
private fun callables(model: ModelNode): List<TCallee.Callable> {
  val found = mutableListOf<TCallee.Callable>()
  val visitor = object : ModelWriter {
    override fun write(value: ModelNode?) {
      if (value is TCallee.Callable) found += value
      value?.write(this)
    }

    override fun writeList(values: List<ModelNode?>) {
      for (value in values) write(value)
    }

    override fun write(value: Boolean) {}
    override fun write(value: Int) {}
    override fun write(value: String?) {}
    override fun write(value: Enum<*>) {}
  }
  visitor.write(model)
  return found
}
