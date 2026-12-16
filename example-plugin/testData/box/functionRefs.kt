// End-to-end: the plugin hands exact functions to a template (FunctionRef), so nothing is resolved by name.

// FILE: annotations.kt
package beverc.example

annotation class Forward

// FILE: main.kt
package test

import beverc.example.Forward

val recorded = mutableListOf<String>()

fun record(what: String) { recorded += what }

class Calculator(val factor: Int) {
  @Forward fun scale(value: Int): Int = error("replaced")
  private fun scaleImpl(value: Int): Int = value * factor

  @Forward fun describe(label: String, value: Int): String = error("replaced")
  private fun describeImpl(label: String, value: Int): String = "$label=${value * factor}"

  // The last two arguments infer T and fill the vararg. The suffix keeps its default.
  @Forward fun collect(label: String, first: Int, second: Int): String = error("replaced")
  private fun <T> collectImpl(label: String, vararg values: T, suffix: String = "!"): String =
    values.joinToString(prefix = label, postfix = suffix)
}

private fun check(actual: Any?, expected: Any?): String? =
  if (actual == expected) null else "expected <$expected> but was <$actual>"

fun box(): String {
  val calculator = Calculator(3)
  val failures = listOfNotNull(
    check(calculator.scale(2), 6),
    check(calculator.describe("x", 5), "x=15"),
    check(calculator.collect("n=", 3, 5), "n=3, 5!"),
    check(recorded, listOf("scale", "describe", "collect")),
  )
  return if (failures.isEmpty()) "OK" else failures.joinToString("\n")
}
