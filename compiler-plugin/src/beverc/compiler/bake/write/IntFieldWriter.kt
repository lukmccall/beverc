package beverc.compiler.bake.write

import beverc.compiler.bake.value.Leaf
import beverc.compiler.bake.value.Value
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.isInt

/** An `Int` field: an int constant. */
internal data object IntFieldWriter : FieldWriter<Int>(Int::class.javaObjectType) {
  override fun write(value: Int, expected: IrType, context: FieldContext): Value {
    val builtIns = context.environment.builtIns
    context.check(expected.isInt(), value)
    return Leaf(builtIns.intType) { s, e -> IrConstImpl.int(s, e, builtIns.intType, value) }
  }
}
