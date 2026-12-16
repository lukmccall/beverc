package beverc.ir.materialize.value

import beverc.ir.materialize.MaterializeContext
import beverc.ir.materialize.classSymbol
import beverc.ir.materialize.expr
import beverc.ir.materialize.isStaticUpcast
import beverc.ir.materialize.type
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.impl.IrClassReferenceImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetEnumValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetFieldImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrTypeOperatorCallImpl
import org.jetbrains.kotlin.ir.types.classifierOrFail
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET as OFFSET

internal fun MaterializeContext.readEnumEntry(node: TExpr.GetEnumEntry): IrExpression {
  val entry = classSymbol(node.classId).owner.declarations.filterIsInstance<IrEnumEntry>()
    .firstOrNull { it.name.asString() == node.entryName }
    ?: fail("enum entry ${node.classId}.${node.entryName} not found")
  return IrGetEnumValueImpl(OFFSET, OFFSET, type(node.type), entry.symbol)
}

/** A property name can also identify its backing field. */
internal fun MaterializeContext.readField(node: TExpr.GetField): IrExpression {
  val declarations = classSymbol(node.classId).owner.declarations
  val field = declarations.filterIsInstance<IrField>().firstOrNull { it.name.asString() == node.fieldName }
    ?: declarations.filterIsInstance<IrProperty>().firstOrNull { it.name.asString() == node.fieldName }?.backingField
    ?: fail("field ${node.classId}.${node.fieldName} not found")
  return IrGetFieldImpl(OFFSET, OFFSET, field.symbol, type(node.type), node.receiver?.let(::expr))
}

internal fun MaterializeContext.classReference(node: TExpr.ClassReference): IrExpression {
  val classType = type(node.classType)
  return IrClassReferenceImpl(OFFSET, OFFSET, type(node.type), classType.classifierOrFail, classType)
}

private val UPCASTABLE_OPERATORS = setOf(IrTypeOperator.CAST, IrTypeOperator.IMPLICIT_CAST, IrTypeOperator.SAFE_CAST)

/** Drop casts from Any? or Dynamic that become upcasts once the actual argument type is known. */
internal fun MaterializeContext.materializeTypeOperator(node: TExpr.TypeOperator): IrExpression {
  val operator = IrTypeOperator.valueOf(node.operator)
  val operand = type(node.typeOperand)
  val argument = expr(node.argument)
  if (operator in UPCASTABLE_OPERATORS && isStaticUpcast(argument.type, operand)) return argument
  return IrTypeOperatorCallImpl(OFFSET, OFFSET, type(node.type), operator, operand, argument)
}
