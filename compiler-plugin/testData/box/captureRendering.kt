// Constructs that the Kotlin-like model dump (captureRendering.generated.txt) once misrepresented.
import beverc.*

@Template
fun String.rendering(
  date: java.util.Date,
  values: Map<String, Int>,
  items: List<String>,
  array: IntArray,
  x: Any?,
  n: Int,
  s: String?,
  y: String?,
  z: Boolean,
): String {
  // Type arguments in a signature have commas: `values` is an argument, `all` the receiver.
  val all = HashMap<String, Int>()
  all.putAll(values)
  all.merge("k", 1) { a, b -> a + b }
  // Compound assignments to an indexed element and to a property.
  array[1] += 2
  date.time += 1
  // An omitted argument before a supplied one.
  val joined = items.joinToString(postfix = "!")
  val range = when (n) {
    0, 1 -> "small"
    in 2..4 -> "range"
    !in 0..9 -> "far"
    else -> "near"
  }
  val type = when (x) {
    null -> "null"
    is String -> "string"
    else -> "other"
  }
  val notNot = !(!z)
  val negative = -n
  val thread = Thread.currentThread().name
  val left = (s ?: y) ?: "z"
  val right = s ?: (y ?: "z")
  val thrown = s ?: throw IllegalStateException()
  val quote = '\''
  // The template's receiver inside a lambda with a receiver.
  val built = buildString {
    append(this@rendering)
    append(length)
  }
  val lengths = items.map {
    if (it.isEmpty()) return@map 0
    it.length
  }
  return "$joined $range $type $notNot $negative $thread $left $right $thrown $quote $built $lengths"
}

fun box(): String {
  template(String::rendering)
  return "OK"
}
