package beverc.compiler.bake.value

import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET

/** A value without children: a constant, an object or an enum entry, which [build] gives. */
internal class Leaf(
  type: IrType,
  private val build: (startOffset: Int, endOffset: Int) -> IrExpression,
) : Value(type) {
  override fun emit(context: EmitContext): IrExpression = build(SYNTHETIC_OFFSET, SYNTHETIC_OFFSET)
}
