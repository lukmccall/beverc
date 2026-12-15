package beverc.compiler.bake.write

import beverc.compiler.bake.value.Leaf
import beverc.compiler.bake.value.Value
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.isBoolean

/** A `Boolean` field: a boolean constant. */
internal data object BooleanFieldWriter : FieldWriter<Boolean>(Boolean::class.javaObjectType) {
  override fun write(value: Boolean, expected: IrType, context: FieldContext): Value {
    val builtIns = context.environment.builtIns
    context.check(expected.isBoolean(), value)
    return Leaf(builtIns.booleanType) { s, e -> IrConstImpl.boolean(s, e, builtIns.booleanType, value) }
  }
}
