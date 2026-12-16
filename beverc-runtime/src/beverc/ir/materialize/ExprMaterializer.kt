package beverc.ir.materialize

import beverc.ir.materialize.call.materializeCall
import beverc.ir.materialize.call.materializeConstructorCall
import beverc.ir.materialize.call.materializeDynamic
import beverc.ir.materialize.call.materializeVararg
import beverc.ir.materialize.call.parameterInfo
import beverc.ir.materialize.call.targetInfo
import beverc.ir.materialize.call.unrollParameters
import beverc.ir.materialize.call.unrollProperties
import beverc.ir.materialize.controlflow.materializeBlock
import beverc.ir.materialize.controlflow.materializeLambda
import beverc.ir.materialize.controlflow.materializeLoop
import beverc.ir.materialize.controlflow.materializeTry
import beverc.ir.materialize.controlflow.materializeWhen
import beverc.ir.materialize.value.classReference
import beverc.ir.materialize.value.materializeConst
import beverc.ir.materialize.value.materializeTypeOperator
import beverc.ir.materialize.value.materializeVariable
import beverc.ir.materialize.value.readEnumEntry
import beverc.ir.materialize.value.readField
import beverc.ir.materialize.value.readValue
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
internal fun MaterializeContext.statement(node: TExpr): IrStatement {
  return if (node is TExpr.Variable) {
    materializeVariable(node)
  } else {
    expr(node)
  }
}

/** Turn a template expression into Kotlin IR in the current scope. */
internal fun MaterializeContext.expr(node: TExpr): IrExpression {
  return when (node) {
    is TExpr.Const -> {
      materializeConst(node)
    }

    is TExpr.GetValue -> {
      readValue(node)
    }

    is TExpr.SetValue -> {
      IrSetValueImpl(
        startOffset = OFFSET,
        endOffset = OFFSET,
        type = builtIns.unitType,
        symbol = value(node.ref).symbol,
        value = expr(node.value),
        origin = origin(node.origin),
      )
    }

    is TExpr.StringConcat -> {
      IrStringConcatenationImpl(
        startOffset = OFFSET,
        endOffset = OFFSET,
        type = type(node.type),
        arguments = node.arguments.map(::expr)
      )
    }

    is TExpr.Vararg -> {
      materializeVararg(node)
    }

    is TExpr.GetObject -> {
      IrGetObjectValueImpl(
        startOffset = OFFSET,
        endOffset = OFFSET,
        type = type(node.type),
        symbol = classSymbol(node.classId)
      )
    }

    is TExpr.GetEnumEntry -> {
      readEnumEntry(node)
    }

    is TExpr.GetField -> {
      readField(node)
    }

    is TExpr.ClassReference -> {
      classReference(node)
    }

    is TExpr.GetClass -> {
      IrGetClassImpl(
        startOffset = OFFSET,
        endOffset = OFFSET,
        type = type(node.type),
        argument = expr(node.argument)
      )
    }

    is TExpr.TypeOperator -> {
      materializeTypeOperator(node)
    }

    is TExpr.Call -> {
      materializeCall(node)
    }

    is TExpr.ConstructorCall -> {
      materializeConstructorCall(node)
    }

    is TExpr.Dynamic -> {
      materializeDynamic(node)
    }

    is TExpr.ForEachProperty -> {
      unrollProperties(node)
    }

    is TExpr.ForEachParameter -> {
      unrollParameters(node)
    }

    is TExpr.ParameterInfo -> {
      parameterInfo(node)
    }

    is TExpr.TargetInfo -> {
      targetInfo(node)
    }

    is TExpr.Block -> {
      materializeBlock(node)
    }

    is TExpr.When -> {
      materializeWhen(node)
    }

    is TExpr.Loop -> {
      materializeLoop(node)
    }

    is TExpr.Break -> {
      IrBreakImpl(
        startOffset = OFFSET,
        endOffset = OFFSET,
        type = builtIns.nothingType,
        loop = loop(node.loop)
      )
    }

    is TExpr.Continue -> {
      IrContinueImpl(
        startOffset = OFFSET,
        endOffset = OFFSET,
        type = builtIns.nothingType,
        loop = loop(node.loop)
      )
    }

    is TExpr.Try -> {
      materializeTry(node)
    }

    is TExpr.Throw -> {
      IrThrowImpl(
        startOffset = OFFSET,
        endOffset = OFFSET,
        type = builtIns.nothingType,
        value = expr(node.value)
      )
    }

    is TExpr.Lambda -> {
      materializeLambda(node)
    }

    is TExpr.Return -> {
      IrReturnImpl(
        startOffset = OFFSET,
        endOffset = OFFSET,
        type = builtIns.nothingType,
        returnTargetSymbol = returnTarget(node.target),
        value = expr(node.value)
      )
    }

    is TExpr.Variable -> {
      fail("a variable declaration is used as an expression")
    }

    is TExpr.Spread -> {
      fail("spread operator outside of a vararg")
    }

    is TExpr.NamedArgument -> {
      fail("named argument outside of a by-name call")
    }

    is TExpr.TypeArguments -> {
      fail("typeArgs(...) outside of a by-name call")
    }

    is TExpr.MapParameters -> {
      fail("mapParameters { } can only be used as an argument of a by-name call")
    }
  }
}
