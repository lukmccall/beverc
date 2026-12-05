// End-to-end: an existing class added as a supertype by its name, with and without type arguments.

// FILE: api.kt
package beverc.example

annotation class Labeled

interface Label

interface Holder<T>

// FILE: main.kt
package test

import beverc.example.Holder
import beverc.example.Label
import beverc.example.Labeled

@Labeled
class Point(val x: Int)

// The user already declared one of the supertypes: it must not be added twice.
@Labeled
class Already : Label

// Compiles only because the supertypes were added in FIR.
fun asLabel(value: Point): Label = value

fun asHolder(value: Point): Holder<Point> = value

fun box(): String {
  val failures = listOfNotNull(
    if (asLabel(Point(1)) is Label) null else "Point is not a Label",
    if (asHolder(Point(1)) is Holder<*>) null else "Point is not a Holder",
    if (Already() is Holder<*>) null else "Already is not a Holder",
    if (Already() is Label) null else "Already is not a Label",
  )
  return if (failures.isEmpty()) "OK" else failures.joinToString("\n")
}
