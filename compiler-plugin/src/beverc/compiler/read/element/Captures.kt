package beverc.compiler.read.element

import beverc.compiler.BevercNames
import beverc.compiler.read.fail
import beverc.compiler.read.type.TypeContext
import beverc.model.TParameter
import beverc.model.TType
import beverc.model.TValueSymbol
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.util.render

/**
 * The values a template lambda captures from outside of it. Each becomes a splice [parameter][parameters], which the
 * lambda's call site binds to the captured [value][values]. [names] are the names already taken (the lambda's
 * parameters); a capture with a taken name gets a `_` suffix.
 */
internal class Captures(names: Collection<String>) {
  private val names = names.toHashSet()
  private val captured = LinkedHashMap<IrValueSymbol, TParameter>()

  /** The captured values, in the order of [parameters]. */
  val values: List<IrValueSymbol>
    get() = captured.keys.toList()

  /** The splice parameters the captured values became, in the order they were captured. */
  val parameters: List<TParameter>
    get() = captured.values.toList()

  /** The symbol of the splice parameter that [symbol] (captured at [at]) became. */
  fun capture(symbol: IrValueSymbol, types: TypeContext, at: IrElement): TValueSymbol {
    return captured.getOrPut(symbol) {
      val owner = symbol.owner
      val type = types.type(owner.type, at)
      if ((type as? TType.Class)?.classId !in BevercNames.SPLICEABLE_TYPES) {
        fail(
          at,
          "captured value '${owner.name}' of type ${owner.type.render()}; a template lambda can only capture " +
            "values of primitive or String types, or beverc handles (FunctionRef, ExprRef, ...; assign the value to " +
            "a local `val` first)",
        )
      }
      var name = owner.name.asString()
      while (!names.add(name)) {
        name += "_"
      }

      TParameter(
        symbol = TValueSymbol(name),
        type = type,
        isSplice = true,
        varargElementType = null,
        isCrossinline = false,
        isNoinline = false,
        defaultValue = null
      )
    }.symbol
  }
}
