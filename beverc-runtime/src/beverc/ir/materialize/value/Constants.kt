package beverc.ir.materialize.value

import beverc.ir.materialize.MaterializeContext
import beverc.ir.materialize.expr
import beverc.ir.materialize.type
import beverc.model.TConstKind
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrStringConcatenation
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET as OFFSET

internal fun MaterializeContext.materializeConst(node: TExpr.Const): IrExpression {
  val type = type(node.type)
  val value = node.value
  return when (node.kind) {
    TConstKind.NULL -> IrConstImpl.constNull(OFFSET, OFFSET, type)
    TConstKind.BOOLEAN -> IrConstImpl.boolean(OFFSET, OFFSET, type, value!!.toBooleanStrict())
    TConstKind.CHAR -> IrConstImpl.char(OFFSET, OFFSET, type, value!!.toInt().toChar())
    TConstKind.BYTE -> IrConstImpl.byte(OFFSET, OFFSET, type, value!!.toByte())
    TConstKind.SHORT -> IrConstImpl.short(OFFSET, OFFSET, type, value!!.toShort())
    TConstKind.INT -> IrConstImpl.int(OFFSET, OFFSET, type, value!!.toInt())
    TConstKind.LONG -> IrConstImpl.long(OFFSET, OFFSET, type, value!!.toLong())
    TConstKind.FLOAT -> IrConstImpl.float(OFFSET, OFFSET, type, Float.fromBits(value!!.toInt()))
    TConstKind.DOUBLE -> IrConstImpl.double(OFFSET, OFFSET, type, Double.fromBits(value!!.toLong()))
    TConstKind.STRING -> IrConstImpl.string(OFFSET, OFFSET, type, value!!)
  }
}

/** Resolve a name from a literal, a capture, target metadata or a constant string template. */
internal fun MaterializeContext.constantString(node: TExpr): String {
  if (node is TExpr.Const && node.kind == TConstKind.STRING) return node.value!!
  return foldConstant(expr(node)) as? String ?: fail(
    "names in by-name accesses must be constant when the template is applied (literals, captured " +
      "values, targetFunction / parameter facts, or string templates of those)"
  )
}

private fun foldConstant(expression: IrExpression): Any? = when (expression) {
  is IrConst -> expression.value
  is IrStringConcatenation -> expression.arguments.map { foldConstant(it) ?: return null }.joinToString("")
  else -> null
}
