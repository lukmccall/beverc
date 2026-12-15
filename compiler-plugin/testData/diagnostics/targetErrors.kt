// RUN_PIPELINE_TILL: FIR2IR
import beverc.*

@Mirror
interface Unnamed {
  val x: Int
}

@Template
fun objectOfUnnamedMirror(): Int = <!UNSUPPORTED_IN_TEMPLATE!>mirror<Unnamed>()<!>.x

@Template
fun targetFunctionAsValue(): String {
  val target = <!UNSUPPORTED_IN_TEMPLATE!>targetFunction<!>
  return target.name
}
