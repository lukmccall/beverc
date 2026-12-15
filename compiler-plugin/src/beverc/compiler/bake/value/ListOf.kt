package beverc.compiler.bake.value

import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrVarargImpl
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET

/** A list field: `listOf(elements)`, or `emptyList()` without elements. */
internal class ListOf(
  type: IrType,
  private val elementType: IrType,
  private val elements: MutableList<Value>,
) : Value(type) {
  override val children: MutableList<Value> get() = elements

  /** The call, and the instructions storing each element into the vararg array. */
  override val overhead: Int get() = elements.size + 1

  init {
    updateCost()
  }

  override fun emit(context: EmitContext): IrExpression {
    val o = SYNTHETIC_OFFSET
    val environment = context.environment
    if (elements.isEmpty()) {
      return IrCallImpl(o, o, type, environment.emptyList, typeArgumentsCount = 1).apply {
        typeArguments[0] = elementType
      }
    }
    return IrCallImpl(o, o, type, environment.listOf, typeArgumentsCount = 1).apply {
      typeArguments[0] = elementType
      arguments[0] = IrVarargImpl(
        o, o, environment.builtIns.arrayClass.typeWith(elementType), elementType,
        elements.map { it.emit(context) },
      )
    }
  }
}
