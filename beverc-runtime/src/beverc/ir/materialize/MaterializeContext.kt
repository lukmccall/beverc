package beverc.ir.materialize

import beverc.ir.materialize.ExprMaterializer.Companion.materializerOf
import beverc.model.TConstKind
import beverc.model.TExpr
import beverc.model.TLoopSymbol
import beverc.model.TReturnTarget
import beverc.model.TType
import beverc.model.TValueRef
import beverc.model.TValueSymbol
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrLoop
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrStringConcatenation
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.symbols.IrReturnTargetSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid

/**
 * Where an [ExprMaterializer] materializes: the IR declarations the model's symbols in scope stand for (values, loops,
 * return targets), and the [parent] of the declarations created here. A node with a scope of its own (a block, a
 * loop, a lambda, an unrolled block) is materialized in a [nested] context: what it declares is not visible outside
 * of it.
 *
 * The context is self-contained: the [root] gets the [environment] (the helpers that depend on neither the template
 * nor a scope), and the template materializer declares in it all it binds: the receiver, the parameters, the splices
 * and the return target.
 */
internal class MaterializeContext private constructor(
  private val outer: MaterializeContext?,
  val environment: MaterializeEnvironment,
  /** The parent of the locals and lambdas created here. */
  val parent: IrDeclarationParent,
) {
  private val values = HashMap<TValueRef, IrValueDeclaration>()
  private val splices = HashMap<TValueSymbol, Splice>()
  private val loops = HashMap<TLoopSymbol, IrLoop>()
  private val returnTargets = HashMap<TReturnTarget, IrReturnTargetSymbol>()

  /** `p` of forEachParameter / mapParameters -> (index, parameter) it stands for in the current unrolled block. */
  private val targetParameters = HashMap<TValueSymbol, Pair<Int, IrValueParameter>>()

  /** A context for a nested scope; [parent] changes inside a lambda. */
  fun nested(parent: IrDeclarationParent = this.parent): MaterializeContext =
    MaterializeContext(this, environment, parent)

  // ------------------------------------------------------------------------------------------------ nodes

  /** A statement: a [TExpr.Variable] becomes a local of this scope, any other node an expression. */
  fun statement(t: TExpr): IrStatement = if (t is TExpr.Variable) VariableMaterializer.materialize(t, this) else expr(t)

  fun expr(t: TExpr): IrExpression = materializerOf(t).materializeAny(t, this)

  val builtIns get() = environment.builtIns

  fun type(t: TType): IrType = environment.type(t)

  fun origin(name: String?): IrStatementOrigin? = environment.origin(name)

  fun tidy(statements: List<IrStatement>): List<IrStatement> = environment.tidy(statements)

  fun fail(message: String): Nothing = environment.fail(message)

  // ------------------------------------------------------------------------------------------------ values

  /** Binds [ref] to [declaration] in this scope: a variable, a parameter, the receiver ([TValueRef.Receiver]). */
  fun declare(ref: TValueRef, declaration: IrValueDeclaration) {
    values[ref] = declaration
  }

  /** The declaration [ref] stands for. */
  fun value(ref: TValueRef): IrValueDeclaration = find { it.values[ref] } ?: when (ref) {
    TValueRef.Receiver -> fail("receiver is not available")
    is TValueSymbol -> fail("value '${ref.name}' is not available here")
  }

  /** Reads [ref]; a splice parameter is its bound value, as a constant. */
  fun getValue(ref: TValueRef): IrExpression {
    if (ref is TValueSymbol) spliceConstant(ref)?.let { return it }
    val declaration = value(ref)
    return IrGetValueImpl(SYNTHETIC_OFFSET, SYNTHETIC_OFFSET, declaration.type, declaration.symbol)
  }

  // ------------------------------------------------------------------------------------------------ splices

  /** A splice parameter of type [type], bound to [value] (a constant, or a handle such as an `IrFunctionRef`). */
  private class Splice(val name: String, val type: TType, val value: Any?)

  /** Declares [symbol] in this scope as a splice parameter named [name] of type [type], bound to [value]. */
  fun declareSplice(symbol: TValueSymbol, type: TType, value: Any?) {
    splices[symbol] = Splice(symbol.name, type, value)
  }

  /** The bound value of the splice parameter [symbol] stands for, if it is one. */
  fun spliceValue(symbol: TValueSymbol): Any? = find { it.splices[symbol] }?.value

  /** The handle (FunctionRef, ExprRef, ...) spliced as [e]: a value captured by the template lambda. */
  inline fun <reified H : Any> spliceOf(e: TExpr, what: String): H =
    ((e as? TExpr.GetValue)?.ref as? TValueSymbol)?.let(::spliceValue) as? H
      ?: fail("a $what must be created in the plugin (beverc.ir) and captured by the template lambda")

  /** The bound value of [symbol], when it is a splice parameter: a constant. */
  private fun spliceConstant(symbol: TValueSymbol): IrExpression? {
    val splice = find { it.splices[symbol] } ?: return null
    val type = type(splice.type)
    val o = SYNTHETIC_OFFSET
    return when (val v = splice.value) {
      null -> IrConstImpl.constNull(o, o, type)
      is String -> IrConstImpl.string(o, o, type, v)
      is Int -> IrConstImpl.int(o, o, type, v)
      is Long -> IrConstImpl.long(o, o, type, v)
      is Short -> IrConstImpl.short(o, o, type, v)
      is Byte -> IrConstImpl.byte(o, o, type, v)
      is Char -> IrConstImpl.char(o, o, type, v)
      is Boolean -> IrConstImpl.boolean(o, o, type, v)
      is Float -> IrConstImpl.float(o, o, type, v)
      is Double -> IrConstImpl.double(o, o, type, v)
      else -> fail("unsupported splice value for '${splice.name}': $v")
    }
  }

  // ------------------------------------------------------------------------------------------------ control flow

  fun declareLoop(symbol: TLoopSymbol, loop: IrLoop) {
    loops[symbol] = loop
  }

  fun loop(symbol: TLoopSymbol): IrLoop = find { it.loops[symbol] } ?: fail("loop '${symbol.label}' is not available")

  fun declareReturnTarget(target: TReturnTarget, symbol: IrReturnTargetSymbol) {
    returnTargets[target] = symbol
  }

  fun returnTarget(target: TReturnTarget): IrReturnTargetSymbol =
    find { it.returnTargets[target] } ?: fail("return target $target is not available")

  // ------------------------------------------------------------------------------------------------ target parameters

  /** [transform] once per regular parameter of the target function, in a scope where [parameter] stands for it. */
  fun <T> forEachTargetParameter(parameter: TValueSymbol, transform: (MaterializeContext) -> T): List<T> =
    environment.regularParameters.mapIndexed { index, target ->
      transform(nested().also { it.targetParameters[parameter] = index to target })
    }

  /** (index, parameter) the `TemplateParameter` [parameter] stands for in the current unrolled block. */
  fun targetParameter(parameter: TValueSymbol): Pair<Int, IrValueParameter> = find { it.targetParameters[parameter] }
    ?: fail("a TemplateParameter is used outside of its forEachParameter / mapParameters block")

  // ------------------------------------------------------------------------------------------------ constants

  /** The name of a dynamic access: a string constant, or a splice (a value captured by a template lambda). */
  fun constantString(e: TExpr): String {
    if (e is TExpr.Const && e.kind == TConstKind.STRING) return e.value!!
    // Anything that is constant now: captured values, `targetFunction.name`, `p.name`, string templates...
    return when (val value = foldConstant(expr(e))) {
      is String -> value
      else -> fail(
        "names in by-name accesses must be constant when the template is applied (literals, captured " +
            "values, targetFunction / parameter facts, or string templates of those)"
      )
    }
  }

  private fun foldConstant(e: IrExpression): Any? = when (e) {
    is IrConst -> e.value
    is IrStringConcatenation -> e.arguments.map { foldConstant(it) ?: return null }.joinToString("")
    else -> null
  }

  /** A copy of a spliced expression for this position, with its values remapped. */
  fun inserted(expression: IrExpression, remap: Map<IrValueDeclaration, IrValueDeclaration>): IrExpression {
    val copy = expression.deepCopyWithSymbols(parent)
    if (remap.isEmpty()) return copy
    val symbols = remap.entries.associate { (from, to) -> from.symbol to to }
    return copy.transform(object : IrElementTransformerVoid() {
      override fun visitGetValue(expression: IrGetValue): IrExpression {
        val replacement = symbols[expression.symbol] ?: return expression
        return IrGetValueImpl(expression.startOffset, expression.endOffset, replacement.type, replacement.symbol)
      }
    }, null)
  }

  /** The first non-null [lookup] of this scope and its outer ones. */
  private inline fun <T : Any> find(lookup: (MaterializeContext) -> T?): T? {
    var context: MaterializeContext? = this
    while (context != null) {
      lookup(context)?.let { return it }
      context = context.outer
    }
    return null
  }

  companion object {
    /**
     * The context of a template body materialized at [environment]; locals and lambdas created in it get [parent]. The
     * template materializer declares in it the receiver, the parameters, the splices and the return target.
     */
    fun root(environment: MaterializeEnvironment, parent: IrDeclarationParent): MaterializeContext =
      MaterializeContext(null, environment, parent)
  }
}
