package beverc.compiler.bake.value

import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrTypeOperatorCallImpl
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET

/** A use of a model symbol: `symbols[index] as type`. */
internal class SymbolRef(type: IrType, private val index: Int) : Value(type) {
  override fun emit(context: EmitContext): IrExpression {
    val o = SYNTHETIC_OFFSET
    val builtIns = context.environment.builtIns
    val element = IrCallImpl(o, o, builtIns.anyNType, context.environment.arrayGet, typeArgumentsCount = 0).apply {
      arguments[0] = context.symbols()
      arguments[1] = IrConstImpl.int(o, o, builtIns.intType, index)
    }
    return IrTypeOperatorCallImpl(o, o, type, IrTypeOperator.CAST, type, element)
  }
}
