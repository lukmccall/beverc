package beverc.ir.materialize

import beverc.ir.materialize.call.*
import beverc.ir.materialize.controlflow.*
import beverc.ir.materialize.value.*
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrBreakImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrContinueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetClassImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetObjectValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrReturnImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrSetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrStringConcatenationImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrThrowImpl
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET as OFFSET

/** A variable declares a local in the current scope. Every other statement is an expression. */
internal fun MaterializeContext.statement(node: TExpr): IrStatement =
  if (node is TExpr.Variable) materializeVariable(node) else expr(node)

/** Turn a template expression into Kotlin IR in the current scope. */
internal fun MaterializeContext.expr(node: TExpr): IrExpression = when (node) {
  is TExpr.Const -> materializeConst(node)
  is TExpr.GetValue -> readValue(node)
  is TExpr.SetValue -> IrSetValueImpl(
    OFFSET, OFFSET, builtIns.unitType, value(node.ref).symbol, expr(node.value), origin(node.origin),
  )
  is TExpr.StringConcat -> IrStringConcatenationImpl(OFFSET, OFFSET, type(node.type), node.arguments.map(::expr))
  is TExpr.Vararg -> materializeVararg(node)

  is TExpr.GetObject -> IrGetObjectValueImpl(OFFSET, OFFSET, type(node.type), classSymbol(node.classId))
  is TExpr.GetEnumEntry -> readEnumEntry(node)
  is TExpr.GetField -> readField(node)
  is TExpr.ClassReference -> classReference(node)
  is TExpr.GetClass -> IrGetClassImpl(OFFSET, OFFSET, type(node.type), expr(node.argument))
  is TExpr.TypeOperator -> materializeTypeOperator(node)

  is TExpr.Call -> materializeCall(node)
  is TExpr.ConstructorCall -> materializeConstructorCall(node)
  is TExpr.Dynamic -> materializeDynamic(node)
  is TExpr.ForEachProperty -> unrollProperties(node)
  is TExpr.ForEachParameter -> unrollParameters(node)
  is TExpr.ParameterInfo -> parameterInfo(node)
  is TExpr.TargetInfo -> targetInfo(node)

  is TExpr.Block -> materializeBlock(node)
  is TExpr.When -> materializeWhen(node)
  is TExpr.Loop -> materializeLoop(node)
  is TExpr.Break -> IrBreakImpl(OFFSET, OFFSET, builtIns.nothingType, loop(node.loop))
  is TExpr.Continue -> IrContinueImpl(OFFSET, OFFSET, builtIns.nothingType, loop(node.loop))
  is TExpr.Try -> materializeTry(node)
  is TExpr.Throw -> IrThrowImpl(OFFSET, OFFSET, builtIns.nothingType, expr(node.value))
  is TExpr.Lambda -> materializeLambda(node)
  is TExpr.Return -> IrReturnImpl(OFFSET, OFFSET, builtIns.nothingType, returnTarget(node.target), expr(node.value))

  is TExpr.Variable -> fail("a variable declaration is used as an expression")
  is TExpr.Spread -> fail("spread operator outside of a vararg")
  is TExpr.NamedArgument -> fail("named argument outside of a by-name call")
  is TExpr.TypeArguments -> fail("typeArgs(...) outside of a by-name call")
  is TExpr.MapParameters -> fail("mapParameters { } can only be used as an argument of a by-name call")
}
