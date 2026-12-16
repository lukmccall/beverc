package beverc.ir.materialize

import beverc.ir.BevercTemplateException
import beverc.ir.SymbolCache
import beverc.model.TLoopSymbol
import beverc.model.TParameter
import beverc.model.TReturnTarget
import beverc.model.TValueRef
import beverc.model.TValueSymbol
import beverc.model.TemplateInstance
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.expressions.IrLoop
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrStatementOriginImpl
import org.jetbrains.kotlin.ir.symbols.IrReturnTargetSymbol
import org.jetbrains.kotlin.ir.types.IrTypeSystemContextImpl
import org.jetbrains.kotlin.ir.util.parentClassOrNull

/**
 * One application of a template. The target and compiler services stay fixed, even inside a lambda.
 * Only declarations and their IR parent change when entering a nested scope.
 */
internal class MaterializeContext(
  context: IrPluginContext,
  target: IrDeclarationParent,
  instance: TemplateInstance,
) {
  val template = instance.template

  val targetFunction = target as? IrFunction

  val ownerClass = target as? IrClass ?: (target as? IrDeclaration)?.parentClassOrNull

  val regularParameters = targetFunction?.parameters.orEmpty().filter { it.kind == IrParameterKind.Regular }

  val builtIns = context.irBuiltIns
  val factory = context.irFactory
  val finder = context.finderForBuiltins()

  val symbols = SymbolCache.of(target)

  val typeSystem by lazy { IrTypeSystemContextImpl(builtIns) }

  private val description =
    "${if (template.isLambda) "template lambda" else "template '${template.name}'"} to '${instance.name}'"

  fun fail(message: String): Nothing {
    throw BevercTemplateException("beverc: cannot apply $description: $message")
  }

  fun requireFunction(): IrFunction {
    return targetFunction
      ?: fail("this template uses the parameters or the name of a function, but is applied outside of one")
  }

  fun origin(name: String?): IrStatementOrigin? {
    return name?.let(::IrStatementOriginImpl)
  }

  class Splice(val parameter: TParameter, val value: Any?)

  private val splices = template.spliceParameters.associate { parameter ->
    parameter.symbol to Splice(parameter, instance.splices[parameter.name])
  }

  fun splice(expression: TExpr): Splice? {
    val symbol = (expression as? TExpr.GetValue)?.ref as? TValueSymbol
      ?: return null

    return splices[symbol]
  }

  /** Resolve a handle captured by the template lambda. */
  inline fun <reified H : Any> spliceOf(expression: TExpr, handle: String): H =
    splice(expression)
      ?.value as? H
      ?: fail("a $handle must be created in the plugin (beverc.ir) and captured by the template lambda")

  private class Scope(val parent: IrDeclarationParent, val outer: Scope? = null) {
    val values = HashMap<TValueRef, IrValueDeclaration>()
    val loops = HashMap<TLoopSymbol, IrLoop>()
    val returnTargets = HashMap<TReturnTarget, IrReturnTargetSymbol>()
    val targetParameters = HashMap<TValueSymbol, Pair<Int, IrValueParameter>>()
  }

  private var scope = Scope(target)

  val parent
    get() = scope.parent

  /** Only a lambda changes the parent of newly created local declarations. */
  fun <T> inScope(parent: IrDeclarationParent = this.parent, block: () -> T): T {
    val outer = scope
    scope = Scope(parent, outer)
    return try {
      block()
    } finally {
      scope = outer
    }
  }

  /** Search from the innermost scope out. */
  private inline fun <T : Any> find(lookup: (Scope) -> T?): T? {
    var current: Scope? = scope
    while (current != null) {
      lookup(current)?.let { return it }
      current = current.outer
    }
    return null
  }

  fun declare(ref: TValueRef, declaration: IrValueDeclaration) {
    scope.values[ref] = declaration
  }

  fun value(ref: TValueRef): IrValueDeclaration {
    return find { it.values[ref] }
      ?: when (ref) {
        TValueRef.Receiver -> fail("receiver is not available")
        is TValueSymbol -> fail("value '${ref.name}' is not available here")
      }
  }

  fun declareLoop(symbol: TLoopSymbol, loop: IrLoop) {
    scope.loops[symbol] = loop
  }

  fun loop(symbol: TLoopSymbol): IrLoop {
    return find { it.loops[symbol] }
      ?: fail("loop '${symbol.label}' is not available")
  }

  fun declareReturnTarget(target: TReturnTarget, symbol: IrReturnTargetSymbol) {
    scope.returnTargets[target] = symbol
  }

  fun returnTarget(target: TReturnTarget): IrReturnTargetSymbol {
    return find { it.returnTargets[target] } ?: fail("return target $target is not available")
  }

  /** Give each unrolled iteration its own binding for the template parameter. */
  fun <T> mapTargetParameters(parameter: TValueSymbol, block: () -> T): List<T> {
    return regularParameters
      .mapIndexed { index, target ->
        inScope {
          scope.targetParameters[parameter] = index to target
          block()
        }
      }
  }

  fun targetParameter(parameter: TValueSymbol): Pair<Int, IrValueParameter> {
    return find { it.targetParameters[parameter] }
      ?: fail("a TemplateParameter is used outside of its forEachParameter / mapParameters block")
  }
}
