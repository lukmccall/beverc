// RUN_PIPELINE_TILL: FIR2IR
// The example plugin redefines `test.X.toReplace` using `x`, `secret`, `counter`... which this `X` lacks, and
// generates `makePoint` (reading `x`) into it. Both are reported on user code instead of crashing the compiler.

// FILE: main.kt
package test

class Point(val x: Int, val y: Int)

// `registryName` is generated into `X` too: with this object it fits, so `makePoint` is the only generated member
// reported on `X`.
object Registry {
  val name = "registry"
}

<!TEMPLATE_NOT_APPLICABLE!>class X {
  <!TEMPLATE_NOT_APPLICABLE!>fun toReplace(): String = "original"<!>
}<!>
