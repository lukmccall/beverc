package beverc.compiler.read.element.value

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.model.TConstKind
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstKind

/** A literal. Floating point values are kept as their raw bits, chars as their code. */
internal data object ConstReader : ElementReader<IrConst>(IrConst::class.java) {
  override fun read(element: IrConst, context: ReadContext): TExpr.Const {
    val type = context.type(element.type, element)
    val value = element.value
    return when (element.kind) {
      IrConstKind.Null -> TExpr.Const(TConstKind.NULL, null, type)
      IrConstKind.Boolean -> TExpr.Const(TConstKind.BOOLEAN, value.toString(), type)
      IrConstKind.Char -> TExpr.Const(TConstKind.CHAR, (value as Char).code.toString(), type)
      IrConstKind.Byte -> TExpr.Const(TConstKind.BYTE, value.toString(), type)
      IrConstKind.Short -> TExpr.Const(TConstKind.SHORT, value.toString(), type)
      IrConstKind.Int -> TExpr.Const(TConstKind.INT, value.toString(), type)
      IrConstKind.Long -> TExpr.Const(TConstKind.LONG, value.toString(), type)
      IrConstKind.Float -> TExpr.Const(TConstKind.FLOAT, (value as Float).toRawBits().toString(), type)
      IrConstKind.Double -> TExpr.Const(TConstKind.DOUBLE, (value as Double).toRawBits().toString(), type)
      IrConstKind.String -> TExpr.Const(TConstKind.STRING, value as String, type)
    }
  }
}
