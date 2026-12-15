package beverc.compiler.bake.value

import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrConstructorCallImpl
import org.jetbrains.kotlin.ir.symbols.IrConstructorSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET

/** A node: a call of [constructor], with the node's [fields] as arguments. */
internal class Construct(
  type: IrType,
  private val constructor: IrConstructorSymbol,
  private val fields: MutableList<Value>,
) : Value(type) {
  override val children: MutableList<Value> get() = fields

  init {
    updateCost()
  }

  override fun emit(context: EmitContext): IrExpression {
    val o = SYNTHETIC_OFFSET
    return IrConstructorCallImpl(
      o, o, type, constructor, typeArgumentsCount = 0, constructorTypeArgumentsCount = 0,
    ).apply {
      fields.forEachIndexed { i, field -> arguments[i] = field.emit(context) }
    }
  }
}
