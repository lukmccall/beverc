package beverc.ir.materialize.controlflow

import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrReturnableBlock
import org.jetbrains.kotlin.ir.expressions.impl.IrReturnImpl
import org.jetbrains.kotlin.ir.types.isUnit

/** Drops pure Unit statements and flattens blocks left by unrolling that need no scope of their own. */
internal fun tidy(statements: List<IrStatement>): List<IrStatement> = buildList {
  fun append(statement: IrStatement) {
    when (statement) {
      is IrGetObjectValue if statement.type.isUnit() -> return
      is IrBlock if statement.canFlatten() -> {
        statement.statements.forEach(::append)
        return
      }
      is IrReturn -> {
        // Pruning may leave `val x = e; return x`. Nothing else can read x, so return e directly.
        val variable = lastOrNull() as? IrVariable
        val initializer = variable?.initializer
        if (initializer != null && !variable.isVar && (statement.value as? IrGetValue)?.symbol == variable.symbol) {
          this[lastIndex] = IrReturnImpl(
            statement.startOffset, statement.endOffset, statement.type, statement.returnTargetSymbol, initializer,
          )
          return
        }
      }
    }
    add(statement)
  }
  statements.forEach(::append)
}

private fun IrBlock.canFlatten(): Boolean =
  this !is IrReturnableBlock && origin == null && type.isUnit() && statements.none { it is IrVariable }
