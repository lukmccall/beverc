package beverc.compiler.read.element.call

import beverc.compiler.BevercNames
import beverc.compiler.read.element.ReadContext
import beverc.compiler.read.fail
import beverc.model.TConstKind
import beverc.model.TDynamicOp
import beverc.model.TType
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrClassReference
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrSpreadElement
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.expressions.IrVarargElement
import org.jetbrains.kotlin.ir.util.classId
import org.jetbrains.kotlin.ir.util.fqNameWhenAvailable
import org.jetbrains.kotlin.name.ClassId

/* Parts the special call readers share. */

internal val UNIT = TType.Class("kotlin/Unit", emptyList(), isNullable = false)

internal val STRING = TType.Class("kotlin/String", emptyList(), isNullable = false)

internal fun stringConst(value: String) = TExpr.Const(TConstKind.STRING, value, STRING)

/** The name of [target] (or of its property) when it is a member of the class [classId], else `null`. */
internal fun memberNameIn(target: IrSimpleFunction, classId: ClassId): String? {
  val property = target.correspondingPropertySymbol?.owner
  val owner = (property?.parent ?: target.parent) as? IrClass
  if (owner?.classId != classId) {
    return null
  }

  return (property?.name ?: target.name).asString()
}

/**
 * A class name argument: a string constant, a captured value, or a class literal (`AsNativePointer::class`, read as
 * its fully qualified name; the class itself is never loaded).
 */
internal fun nameArgument(context: ReadContext, at: IrElement, argument: IrExpression?, what: String): TExpr? {
  if (argument == null) {
    return null
  }

  if (argument is IrClassReference) {
    val irClass = (argument.symbol.owner as? IrClass)
      ?: fail(at, "class literal of a type parameter in $what")
    val classId = irClass.classId
      ?: fail(at, "class literal of a local class in $what")

    return stringConst(classId.asSingleFqName().asString())
  }

  return context.expr(argument) // must be constant when the template is applied (checked then)
}

/** The arguments of a by-name call, given as one vararg. */
internal fun varargElements(context: ReadContext, call: IrCall, argument: IrExpression?, name: String): List<TExpr> =
  when (argument) {
    null -> emptyList()
    is IrVararg -> argument.elements.map { element -> varargElement(context, call, element, name) }
    else -> listOf(context.expr(argument))
  }

/** An argument of a by-name call: a value, `arg(name, value)`, `typeArgs(...)`, or `*list.spread()`. */
private fun varargElement(context: ReadContext, call: IrCall, element: IrVarargElement, name: String): TExpr =
  when (element) {
    is IrSpreadElement -> {
      val spread = context.expr(element.expression)
      if ((spread as? TExpr.Dynamic)?.op != TDynamicOp.LIST_SPREAD) {
        fail(call, "spread arguments in $name() other than *list.spread()")
      }
      spread
    }

    is IrExpression -> namedArgumentOrExpr(context, element)
    else -> fail(call, "vararg element ${element::class.simpleName}")
  }

/** `arg("name", value)` / `typeArgs(...)` inside the arguments of a by-name call. */
private fun namedArgumentOrExpr(context: ReadContext, element: IrExpression): TExpr {
  val call = element as? IrCall
  val callee = call?.symbol?.owner
  if (callee != null && callee.fqNameWhenAvailable == BevercNames.TYPE_ARGS_INTRINSIC) {
    val types = (call.arguments[0] as? IrVararg)?.elements.orEmpty().map { element ->
      val read = context.expr(
        element as? IrExpression
          ?: fail(call, "typeArgs(*...)")
      )

      if (read !is TExpr.GetValue) {
        fail(call, "typeArgs() takes TypeRefs captured by the template lambda")
      }
      read
    }

    return TExpr.TypeArguments(types)
  }

  if (callee == null || callee.fqNameWhenAvailable != BevercNames.ARG_INTRINSIC) {
    return context.expr(element)
  }

  return TExpr.NamedArgument(
    name = context.expr(call.arguments[0]!!),
    value = context.expr(call.arguments[1]!!)
  )
}
