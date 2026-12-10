package beverc.compiler.read.element

import beverc.compiler.read.element.ElementReader.Companion.readElement
import beverc.compiler.read.fail
import beverc.compiler.read.type.TypeContext
import beverc.model.TExpr
import beverc.model.TLoopSymbol
import beverc.model.TReturnTarget
import beverc.model.TType
import beverc.model.TValueRef
import beverc.model.TValueSymbol
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrLoop
import org.jetbrains.kotlin.ir.symbols.IrReturnTargetSymbol
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.util.classId

/**
 * Where an [ElementReader] reads: the declarations in scope (values, loops, return targets), each mapped to the model
 * symbol that stands for it. A nested element with a scope of its own (a block, a loop, a lambda, an unrolled block)
 * is read in a [nested] context: what it declares is not visible outside of it.
 *
 * The context is self-contained: the [root] gets all it knows of the template (the type parameters in scope, its receiver,
 * parameters and return target, and whether it captures outside values), and each nested context gets the same.
 */
internal class ReadContext private constructor(
  private val outer: ReadContext?,
  /** The type parameters in scope. */
  private val types: TypeContext,
  /** Values from outside that this template may capture; `null`: it may not refer to them. */
  private val captures: Captures?,
) {
  private val values = HashMap<IrValueSymbol, TValueRef>()
  private val loops = HashMap<IrLoop, TLoopSymbol>()
  private val returnTargets = HashMap<IrReturnTargetSymbol, TReturnTarget>()

  /** `p` of forEachParameter / mapParameters: usable only through its members. */
  private val templateParameters = HashMap<IrValueSymbol, TValueSymbol>()

  /** Lambdas that are unrolled: a `return@label` in them has no target. */
  private val unrolled = HashSet<IrReturnTargetSymbol>()

  /** A context for a nested scope. */
  fun nested(): ReadContext = ReadContext(this, types, captures)

  // ------------------------------------------------------------------------------------------------ elements

  fun statement(s: IrStatement): TExpr = readElement(s, this)

  fun expr(e: IrExpression): TExpr = readElement(e, this)

  fun type(type: IrType, at: IrElement): TType = types.type(type, at)

  /** The class id of [irClass], as the model refers to classes. */
  fun classId(irClass: IrClass, at: IrElement): String =
    (irClass.classId ?: fail(at, "local class ${irClass.name}")).asString()

  // ------------------------------------------------------------------------------------------------ values

  /** Declares the value [symbol] (a variable, a parameter) in this scope. */
  fun declare(symbol: IrValueSymbol): TValueSymbol =
    TValueSymbol(symbol.owner.name.asString()).also { values[symbol] = it }

  /** Declares [symbol] as the `TemplateParameter` of `forEachParameter` / `mapParameters`. */
  fun declareTemplateParameter(symbol: IrValueSymbol): TValueSymbol =
    TValueSymbol(symbol.owner.name.asString()).also { templateParameters[symbol] = it }

  /** The `TemplateParameter` [symbol] stands for, if it is one in scope. */
  fun templateParameter(symbol: IrValueSymbol): TValueSymbol? =
    templateParameters[symbol] ?: outer?.templateParameter(symbol)

  /** Declares [symbol] in this scope as [ref] (the template's receiver: [TValueRef.Receiver]). */
  fun declare(symbol: IrValueSymbol, ref: TValueRef) {
    values[symbol] = ref
  }

  /** The value [symbol] refers to: declared in scope, or (in a template lambda) a captured value. */
  fun ref(symbol: IrValueSymbol, at: IrElement): TValueRef {
    var context: ReadContext? = this
    while (context != null) {
      if (symbol in context.templateParameters) {
        fail(at, "a TemplateParameter can only be used through its members (name, value, ...)")
      }
      context.values[symbol]?.let { return it }
      context = context.outer
    }
    return captures?.capture(symbol, types, at)
      ?: fail(at, "reference to '${symbol.owner.name}' declared outside of the template")
  }

  // ------------------------------------------------------------------------------------------------ control flow

  fun declareLoop(loop: IrLoop): TLoopSymbol = TLoopSymbol(loop.label).also { loops[loop] = it }

  fun loop(loop: IrLoop): TLoopSymbol? = loops[loop] ?: outer?.loop(loop)

  fun declareReturnTarget(symbol: IrReturnTargetSymbol, target: TReturnTarget) {
    returnTargets[symbol] = target
  }

  fun returnTarget(symbol: IrReturnTargetSymbol): TReturnTarget? = returnTargets[symbol] ?: outer?.returnTarget(symbol)

  /** A context for the body of [lambda], which is unrolled: a `return@label` in it has no target. */
  fun unrolled(lambda: IrSimpleFunction): ReadContext = nested().also { it.unrolled += lambda.symbol }

  fun isUnrolled(symbol: IrReturnTargetSymbol): Boolean = symbol in unrolled || outer?.isUnrolled(symbol) == true

  companion object {
    /**
     * The context of a template body, with the type parameters [types] in scope. With [captures], the body may refer to values
     * declared outside of it (a template lambda). The template reader declares its receiver, parameters and return
     * target in it.
     */
    fun root(types: TypeContext, captures: Captures? = null): ReadContext = ReadContext(null, types, captures)
  }
}
