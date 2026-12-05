// End-to-end: existing interfaces added as supertypes by name or mirror, with and without type arguments.

// FILE: api.kt
package beverc.example

annotation class Labeled

interface Label

interface Holder<T>

interface Outer {
  interface Comparer<T>
}

// FILE: main.kt
package test

import beverc.example.Holder
import beverc.example.Label
import beverc.example.Labeled
import beverc.example.Outer

@Labeled
class Point(val x: Int)

// The user already declared one of the supertypes: it must not be added twice.
@Labeled
class Already : Label

// Compiles only because the supertypes were added in FIR.
fun asLabel(value: Point): Label = value

fun asHolder(value: Point): Holder<Point> = value

fun asComparer(value: Point): Outer.Comparer<Point> = value

fun box(): String {
  val failures = listOfNotNull(
    if (asLabel(Point(1)) is Label) null else "Point is not a Label",
    if (asHolder(Point(1)) is Holder<*>) null else "Point is not a Holder",
    if (asComparer(Point(1)) is Outer.Comparer<*>) null else "Point is not a Comparer",
    if (Already() is Holder<*>) null else "Already is not a Holder",
    if (Already() is Label) null else "Already is not a Label",
  )
  return if (failures.isEmpty()) "OK" else failures.joinToString("\n")
}
