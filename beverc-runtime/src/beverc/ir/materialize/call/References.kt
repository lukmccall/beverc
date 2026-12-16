package beverc.ir.materialize.call

import beverc.ir.IrExprListRef
import beverc.ir.IrExprRef
import beverc.ir.IrFieldRef
import beverc.ir.materialize.MaterializeContext
import beverc.ir.materialize.expr
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetFieldImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrSetFieldImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrSetValueImpl
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET as OFFSET

/** A captured expression is copied at each use. A captured declaration is read directly. */
internal fun MaterializeContext.readRef(node: TExpr.Dynamic): IrExpression {
  val ref = spliceOf<IrExprRef>(node.name, "ExprRef")
  val value = ref.value ?: return copyExpression(ref.expression!!, ref.remap)
  return IrGetValueImpl(OFFSET, OFFSET, value.type, value.symbol)
}

internal fun MaterializeContext.writeRef(node: TExpr.Dynamic): IrExpression {
  val ref = spliceOf<IrExprRef>(node.name, "ExprRef")
  val value = ref.value ?: fail("only an ExprRef to a variable or a parameter can be assigned")
  return IrSetValueImpl(OFFSET, OFFSET, builtIns.unitType, value.symbol, expr(node.arguments.single()), null)
}

internal fun MaterializeContext.spreadExpressions(node: TExpr.Dynamic): List<IrExpression> =
  spliceOf<IrExprListRef>(node.name, "ExprListRef").expressions.map { copyExpression(it, emptyMap()) }

internal fun MaterializeContext.runExpressions(node: TExpr.Dynamic): IrExpression =
  IrBlockImpl(OFFSET, OFFSET, builtIns.unitType, null, spreadExpressions(node))

internal fun MaterializeContext.readFieldRef(node: TExpr.Dynamic): IrExpression {
  val field = spliceOf<IrFieldRef>(node.name, "FieldRef").field
  return IrGetFieldImpl(OFFSET, OFFSET, field.symbol, field.type, node.receiver?.let(::expr))
}

internal fun MaterializeContext.writeFieldRef(node: TExpr.Dynamic): IrExpression {
  val field = spliceOf<IrFieldRef>(node.name, "FieldRef").field
  return IrSetFieldImpl(
    startOffset = OFFSET,
    endOffset = OFFSET,
    symbol = field.symbol,
    receiver = node.receiver?.let(::expr),
    value = expr(node.arguments.single()),
    type = builtIns.unitType,
  )
}

/** A copy of a spliced expression for this position, with its values remapped. */
private fun MaterializeContext.copyExpression(
  expression: IrExpression,
  remap: Map<IrValueDeclaration, IrValueDeclaration>,
): IrExpression {
  val copy = expression.deepCopyWithSymbols(parent)
  if (remap.isEmpty()) return copy
  val symbols = remap.entries.associate { (from, to) -> from.symbol to to }
  return copy.transform(object : IrElementTransformerVoid() {
    override fun visitGetValue(expression: IrGetValue): IrExpression {
      val replacement = symbols[expression.symbol] ?: return expression
      return IrGetValueImpl(expression.startOffset, expression.endOffset, replacement.type, replacement.symbol)
    }
  }, null)
}
