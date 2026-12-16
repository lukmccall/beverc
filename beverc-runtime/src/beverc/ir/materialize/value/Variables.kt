package beverc.ir.materialize.value

import beverc.ir.materialize.MaterializeContext
import beverc.ir.materialize.expr
import beverc.ir.materialize.type
import beverc.model.TType
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET as OFFSET

/** Declares a local variable, compiler temporary or catch parameter in the current scope. */
internal fun MaterializeContext.materializeVariable(node: TExpr.Variable): IrVariable {
  val initializer = node.initializer?.let(::expr)
  // An immutable Dynamic keeps its initializer's concrete type for later member lookups.
  val variableType = if (node.type is TType.Dynamic && !node.isVar && initializer != null) {
    initializer.type
  } else {
    type(node.type)
  }
  val variable = buildVariable(
    parent, OFFSET, OFFSET, declarationOrigin(node.origin), Name.guessByFirstCharacter(node.name),
    variableType,
    isVar = node.isVar,
  )
  variable.initializer = initializer
  declare(node.symbol, variable)
  return variable
}

/** Captured constants are inlined. Other references read the declaration in scope. */
internal fun MaterializeContext.readValue(node: TExpr.GetValue): IrExpression {
  val splice = splice(node)
  if (splice == null) {
    val declaration = value(node.ref)
    return IrGetValueImpl(OFFSET, OFFSET, declaration.type, declaration.symbol)
  }

  val type = type(splice.parameter.type)
  return when (val value = splice.value) {
    null -> IrConstImpl.constNull(OFFSET, OFFSET, type)
    is String -> IrConstImpl.string(OFFSET, OFFSET, type, value)
    is Int -> IrConstImpl.int(OFFSET, OFFSET, type, value)
    is Long -> IrConstImpl.long(OFFSET, OFFSET, type, value)
    is Short -> IrConstImpl.short(OFFSET, OFFSET, type, value)
    is Byte -> IrConstImpl.byte(OFFSET, OFFSET, type, value)
    is Char -> IrConstImpl.char(OFFSET, OFFSET, type, value)
    is Boolean -> IrConstImpl.boolean(OFFSET, OFFSET, type, value)
    is Float -> IrConstImpl.float(OFFSET, OFFSET, type, value)
    is Double -> IrConstImpl.double(OFFSET, OFFSET, type, value)
    else -> fail("unsupported splice value for '${splice.parameter.name}': $value")
  }
}

private fun declarationOrigin(name: String?): IrDeclarationOrigin = when (name) {
  "IR_TEMPORARY_VARIABLE" -> IrDeclarationOrigin.IR_TEMPORARY_VARIABLE
  "FOR_LOOP_ITERATOR" -> IrDeclarationOrigin.FOR_LOOP_ITERATOR
  "FOR_LOOP_VARIABLE" -> IrDeclarationOrigin.FOR_LOOP_VARIABLE
  "FOR_LOOP_IMPLICIT_VARIABLE" -> IrDeclarationOrigin.FOR_LOOP_IMPLICIT_VARIABLE
  "CATCH_PARAMETER" -> IrDeclarationOrigin.CATCH_PARAMETER
  else -> IrDeclarationOrigin.DEFINED
}
