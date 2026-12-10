// RUN_PIPELINE_TILL: FIR2IR
// The by-name calls in `resolve()` (see quoted.kt) that cannot be made are errors on user code. Before, each of these
// compiled: a write to a final or differently typed @JvmField, `null` for a non-null parameter, and an explicit type
// argument that the only candidate does not take (it was dropped).

// FILE: api.kt
package beverc.example

annotation class Quoted

annotation class Tag(val value: String)

// FILE: main.kt
package test

import beverc.example.Quoted

class Holder<T>(val value: T)

@Quoted
class JvmFieldVal {
  @JvmField val hits: Int = 0
  fun orDefault(value: String?): String = ""
  inline fun <reified T> typeName(): String = ""
  <!TEMPLATE_NOT_APPLICABLE!>fun resolve(): String = ""<!>
}

@Quoted
class JvmFieldOfOtherType {
  @JvmField var hits: String = ""
  fun orDefault(value: String?): String = ""
  inline fun <reified T> typeName(): String = ""
  <!TEMPLATE_NOT_APPLICABLE!>fun resolve(): String = ""<!>
}

@Quoted
class NullForNonNull {
  @JvmField var hits: Int = 0
  fun orDefault(value: String): String = ""
  inline fun <reified T> typeName(): String = ""
  <!TEMPLATE_NOT_APPLICABLE!>fun resolve(): String = ""<!>
}

@Quoted
class TypeArgumentCount {
  @JvmField var hits: Int = 0
  fun orDefault(value: String?): String = ""
  fun typeName(): String = ""
  <!TEMPLATE_NOT_APPLICABLE!>fun resolve(): String = ""<!>
}
