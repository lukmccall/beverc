package beverc.ir.materialize.call

import beverc.ir.materialize.MaterializeContext
import beverc.ir.materialize.expr
import beverc.ir.materialize.statement
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET as OFFSET

/** Evaluate the receiver once, then bind `name` and `value` in a fresh scope for each readable property. */
internal fun MaterializeContext.unrollProperties(node: TExpr.ForEachProperty): IrExpression {
  val receiver = expr(node.receiver)
  val receiverVariable = buildVariable(
    parent, OFFSET, OFFSET, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, Name.identifier("tmp_forEachProperty"),
    receiver.type,
  ).apply { initializer = receiver }
  val owner = receiverClass(receiver, "forEachProperty")
  val statements = mutableListOf<IrStatement>(receiverVariable)
  for (property in owner.declarations.filterIsInstance<IrProperty>()) {
    val getter = property.getter ?: continue
    if (getter.parameters.any { it.kind == IrParameterKind.ExtensionReceiver }) continue
    if (!isAccessible(property, owner)) continue

    val read = resolveCall(
      "${owner.name}.${property.name}", listOf(getter),
      CallArguments(dispatch = IrGetValueImpl(OFFSET, OFFSET, receiverVariable.symbol)),
    )
    val nameVariable = buildVariable(
      parent, OFFSET, OFFSET, IrDeclarationOrigin.DEFINED, Name.identifier(node.name.name), builtIns.stringType,
    ).apply { initializer = IrConstImpl.string(OFFSET, OFFSET, builtIns.stringType, property.name.asString()) }
    val valueVariable = buildVariable(
      parent, OFFSET, OFFSET, IrDeclarationOrigin.DEFINED, Name.identifier(node.value.name), read.type,
    ).apply { initializer = read }
    statements += inScope {
      declare(node.name, nameVariable)
      declare(node.value, valueVariable)
      val body = listOf(nameVariable, valueVariable) + node.body.map(::statement)
      IrBlockImpl(OFFSET, OFFSET, builtIns.unitType, null, body)
    }
  }
  return IrBlockImpl(OFFSET, OFFSET, builtIns.unitType, null, statements)
}
