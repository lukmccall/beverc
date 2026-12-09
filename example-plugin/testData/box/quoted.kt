// End-to-end: templates applied from the plugin's own IR code. IrDeclarations adds a field, a static field, a function
// and an annotation and realizes an inherited fake override; IrQuotes builds a body from parts with splices (exprRef,
// exprListRef, typeRef, fieldRef, functionRef); by-name calls write a @JvmField, pass `null` and explicit type
// arguments.

// FILE: api.kt
package beverc.example

annotation class Quoted

@Retention(AnnotationRetention.RUNTIME)
annotation class Tag(val value: String)

// FILE: main.kt
package test

import beverc.example.Quoted
import beverc.example.Tag

class Holder<T>(val value: T)

open class Base {
  open fun kind(): String = "base"
}

@Quoted
class Sample : Base() {
  @JvmField var hits: Int = 0

  fun echo(value: String): String = value

  // `null` is a String?, not an Int: before, both overloads fitted and the call was ambiguous.
  fun orDefault(value: String?): String = value ?: "default"
  fun orDefault(value: Int): String = "int $value"

  // One explicit type argument fits only the generic overload: before, both fitted and the call was ambiguous.
  fun typeName(): String = "not generic"
  @JvmName("typeNameReified")
  inline fun <reified T> typeName(): String = T::class.java.simpleName

  fun build(): String = "original"
  fun fields(): String = "original"
  fun callAdded(): String = "original"
  fun resolve(): String = "original"
}

private fun check(actual: Any?, expected: Any?): String? =
  if (actual == expected) null else "expected <$expected> but was <$actual>"

fun box(): String {
  val sample = Sample()
  val failures = listOfNotNull(
    check(sample.build(), "start step1 step2 sum=3 hi class=String coerced"),
    check(sample.fields(), "initial->changed counter=8"),
    check(sample.callAdded(), "times=40"),
    check(sample.kind(), "realized"),
    check((sample as Base).kind(), "realized"),
    check(Sample::class.java.getAnnotation(Tag::class.java)?.value, "quoted"),
    check(sample.resolve(), "default String v"),
    check(sample.hits, 5),
  )
  return if (failures.isEmpty()) "OK" else failures.joinToString("\n")
}
