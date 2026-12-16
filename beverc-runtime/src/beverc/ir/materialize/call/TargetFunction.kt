package beverc.ir.materialize.call

import beverc.ir.materialize.MaterializeContext
import beverc.ir.materialize.expr
import beverc.ir.materialize.namedClass
import beverc.ir.materialize.statement
import beverc.ir.materialize.value.constantString
import beverc.model.TParameterInfo
import beverc.model.TTargetInfo
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.isSubtypeOfClass
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET as OFFSET

/** Evaluate target metadata such as `targetFunction.name` when applying the template. */
internal fun MaterializeContext.targetInfo(node: TExpr.TargetInfo): IrExpression {
  val function = requireFunction()
  return when (node.op) {
    TTargetInfo.NAME -> IrConstImpl.string(OFFSET, OFFSET, builtIns.stringType, function.name.asString())
    TTargetInfo.PARAMETER_COUNT -> IrConstImpl.int(OFFSET, OFFSET, builtIns.intType, regularParameters.size)
    TTargetInfo.HAS_ANNOTATION -> IrConstImpl.boolean(
      OFFSET, OFFSET, builtIns.booleanType, function.hasAnnotation(FqName(constantString(node.argument!!))),
    )
  }
}

/** Unrolls `forEachParameter { p -> body }` once per regular parameter of the target function. */
internal fun MaterializeContext.unrollParameters(node: TExpr.ForEachParameter): IrExpression {
  val unit = builtIns.unitType
  val blocks = mapTargetParameters(node.parameter) {
    IrBlockImpl(OFFSET, OFFSET, unit, null, node.body.map(::statement))
  }
  return IrBlockImpl(OFFSET, OFFSET, unit, null, blocks)
}

/** `mapParameters` produces one argument per regular parameter of the target function. */
internal fun MaterializeContext.mapParameters(node: TExpr.MapParameters): List<IrExpression> =
  mapTargetParameters(node.parameter) {
    val statements = node.statements.map(::statement)
    val result = expr(node.result)
    if (statements.isEmpty()) result else IrBlockImpl(OFFSET, OFFSET, result.type, null, statements + result)
  }

/** Reads the target parameter represented by `p` in the current unrolled block. */
internal fun MaterializeContext.parameterInfo(node: TExpr.ParameterInfo): IrExpression {
  val (index, parameter) = targetParameter(node.parameter)
  return when (node.op) {
    TParameterInfo.NAME -> IrConstImpl.string(OFFSET, OFFSET, builtIns.stringType, parameter.name.asString())
    TParameterInfo.INDEX -> IrConstImpl.int(OFFSET, OFFSET, builtIns.intType, index)
    TParameterInfo.VALUE -> IrGetValueImpl(OFFSET, OFFSET, parameter.type, parameter.symbol)
    TParameterInfo.HAS_ANNOTATION -> IrConstImpl.boolean(
      OFFSET, OFFSET, builtIns.booleanType, parameter.hasAnnotation(FqName(constantString(node.argument!!))),
    )
    TParameterInfo.IS_SUBTYPE_OF -> {
      val expected = namedClass(constantString(node.argument!!))
      val matches = parameter.type.classOrNull == expected || parameter.type.isSubtypeOfClass(expected)
      IrConstImpl.boolean(OFFSET, OFFSET, builtIns.booleanType, matches)
    }
  }
}
