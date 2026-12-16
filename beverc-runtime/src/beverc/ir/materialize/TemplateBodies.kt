package beverc.ir.materialize

import beverc.ir.materialize.controlflow.tidy
import beverc.model.TReturnTarget
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.createBlockBody
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrDelegatingConstructorCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrInstanceInitializerCallImpl
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET
import org.jetbrains.kotlin.ir.util.constructedClass

internal fun MaterializeContext.materializeBody() {
  when (val target = requireFunction()) {
    is IrSimpleFunction -> materializeFunctionBody(target)
    is IrConstructor -> materializeConstructorBody(target)
  }
}

/** Fills a function body and any default arguments in the same scope. */
private fun MaterializeContext.materializeFunctionBody(function: IrSimpleFunction) {
  val bindings = bindParameters(bodyOf = function)
  declareReturnTarget(TReturnTarget.Template, function.symbol)
  val body = template.body ?: fail("template has no body")
  function.body = factory.createBlockBody(
    startOffset = SYNTHETIC_OFFSET,
    endOffset = SYNTHETIC_OFFSET,
    statements = tidy(body.statements.map(::statement)),
  )
  for ((parameter, target) in bindings) {
    val defaultValue = parameter.defaultValue ?: continue
    target.defaultValue = factory.createExpressionBody(SYNTHETIC_OFFSET, SYNTHETIC_OFFSET, expr(defaultValue))
  }
}

/** The body as an expression. A `Unit` lambda such as `{ -> x.set(y) }` ends in its last statement. */
internal fun MaterializeContext.materializeExpression(): IrExpression {
  val statements = quoteBody()
  val result = statements
    .lastOrNull() as? IrExpression
    ?: fail("an expression template must end with a value")
  if (statements.size == 1) {
    return result
  }

  return IrBlockImpl(
    startOffset = SYNTHETIC_OFFSET,
    endOffset = SYNTHETIC_OFFSET,
    type = result.type,
    origin = null,
    statements = statements
  )
}

/** The body as statements (a trailing `Unit` value is dropped). */
internal fun MaterializeContext.materializeStatements(): List<IrStatement> = tidy(quoteBody())

/** A quote keeps the value of its trailing return, without returning from the surrounding function. */
private fun MaterializeContext.quoteBody(): List<IrStatement> {
  bindParameters()
  val statements = template.body?.statements ?: fail("template has no body")
  val last = statements.lastOrNull()
  if (last !is TExpr.Return || last.target != TReturnTarget.Template) return tidy(statements.map(::statement))

  val prefix = tidy(statements.dropLast(1).map(::statement))
  val value = expr(last.value)
  return if (value is IrGetObjectValue && value.type.isUnit()) prefix else prefix + value
}

/** `super()`, the instance initializers, then the template's statements. */
private fun MaterializeContext.materializeConstructorBody(constructor: IrConstructor) {
  val constructedClass = constructor.constructedClass
  val superClass = constructedClass.superTypes.mapNotNull { it.classOrNull?.owner }
    .firstOrNull { it.kind == ClassKind.CLASS }
    ?: builtIns.anyClass.owner
  val superConstructor = superClass.declarations.filterIsInstance<IrConstructor>()
    .firstOrNull { c -> c.parameters.none { it.kind == IrParameterKind.Regular && it.defaultValue == null } }
    ?: fail("${superClass.name} has no constructor without arguments to delegate to")
  val offset = SYNTHETIC_OFFSET
  val prelude = listOf(
    IrDelegatingConstructorCallImpl(offset, offset, builtIns.unitType, superConstructor.symbol, 0),
    IrInstanceInitializerCallImpl(offset, offset, constructedClass.symbol, builtIns.unitType),
  )
  val statements = if (template.body == null) emptyList() else materializeStatements()
  constructor.body = factory.createBlockBody(offset, offset, prelude + statements)
}
