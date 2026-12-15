package beverc.compiler.bake.write

import beverc.compiler.bake.value.Leaf
import beverc.compiler.bake.value.Value
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.isNullable

/**
 * Writes one kind of field [T] of a model node into its [Value]. The [FieldContext] holds the constructor parameter
 * that takes the field; the writer checks that the value fits it.
 */
internal abstract class FieldWriter<T : Any>(val valueClass: Class<T>) {
  abstract fun write(value: T, expected: IrType, context: FieldContext): Value

  /** Writes [value], which must be a [T]. */
  fun writeAny(value: Any, expected: IrType, context: FieldContext): Value =
    write(valueClass.cast(value), expected, context)

  companion object {
    /**
     * Every kind of field a node can write, and the expression it becomes. The first writer whose [valueClass] matches
     * writes the field.
     */
    val ALL: List<FieldWriter<*>> = listOf(
      StringFieldWriter,   // String    → "..."
      IntFieldWriter,      // Int       → 1
      BooleanFieldWriter,  // Boolean   → true
      EnumFieldWriter,     // Enum      → its enum entry
      NodeFieldWriter,     // ModelNode → its constructor call, object or symbol
      ListFieldWriter,     // List      → listOf(...), emptyList()
    )

    /** The value of [field], for a parameter of type [expected]. */
    fun writeField(field: Any?, expected: IrType, context: FieldContext): Value {
      // `null` has no class, so no writer: it is the null constant of the parameter's type.
      if (field == null) {
        context.check(expected.isNullable(), field)
        return Leaf(expected) { s, e -> IrConstImpl.constNull(s, e, expected) }
      }

      val writer = ALL.firstOrNull { it.valueClass.isInstance(field) }
        ?: context.mismatch("${field.javaClass.name} is not a model field")

      return writer.writeAny(field, expected, context)
    }
  }
}
