// RUN_PIPELINE_TILL: FRONTEND
// DIAGNOSTICS: -UNUSED_VARIABLE
// Generated declarations are visible to (and type-checked by) the frontend.

// FILE: Greeter.kt
package beverc.example

annotation class Greeter

// FILE: main.kt
package test

import beverc.example.Greeter

@Greeter
class Person

class NotAGreeter

fun strings(values: List<String>) {}

fun test(p: Person, n: NotAGreeter) {
  val s: String = p.greet("Bob")
  val list: List<Int> = p.replicate(1, 2)
  val self: Person = p.tap { }
  p.greet(<!ARGUMENT_TYPE_MISMATCH!>42<!>)
  // An argument rather than an initializer: Kotlin 2.5.0 moved INITIALIZER_TYPE_MISMATCH from `=` to the value.
  val replicated = p.replicate(1, 2)
  strings(<!ARGUMENT_TYPE_MISMATCH!>replicated<!>)
  n.<!UNRESOLVED_REFERENCE!>greet<!>("Bob")
}
