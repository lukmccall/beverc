// RUN_PIPELINE_TILL: FIR2IR
import beverc.*

class NotAShape

val notShape = <!NOT_A_SHAPE_REFERENCE!>shape(NotAShape::class)<!>

class PluginModuleType

@Shape
abstract class UsesPluginType {
  <!UNSUPPORTED_IN_TEMPLATE!>abstract val value: PluginModuleType<!>
}

@Shape
abstract class GenericMember {
  <!UNSUPPORTED_IN_TEMPLATE!>abstract fun <T> generic(value: T): T<!>
}

@Shape
abstract class WithDefault {
  abstract fun withDefault(<!UNSUPPORTED_IN_TEMPLATE!>x: Int = 1<!>): Int
}

@Shape
abstract class Nested {
  <!UNSUPPORTED_IN_TEMPLATE!>class Inner<!>
}

// Only calls of the intrinsic are rewritten: a reference to it would throw when invoked.
val shapeReference: (kotlin.reflect.KClass<*>) -> beverc.model.ClassShape = <!INTRINSIC_REFERENCE!>::shape<!>
