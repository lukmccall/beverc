package beverc.plugin.fir

import beverc.fir.callableNames
import beverc.fir.memberNameSet
import beverc.plugin.dsl.context.MemberContext
import beverc.plugin.dsl.spec.ClassSpec
import org.jetbrains.kotlin.fir.declarations.FirDeclarationOrigin
import org.jetbrains.kotlin.fir.declarations.utils.isCompanion
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames

/** A shape and the class whose rule supplied its type arguments. */
internal class GeneratedClass(
  val spec: ClassSpec,
  context: MemberContext,
  private val primary: Boolean = true,
) {
  // FIR can request names before it is safe to resolve the type arguments.
  val shape by lazy { spec.bind(context) }

  fun matches(symbol: FirClassSymbol<*>): Boolean {
    return when (spec) {
      is ClassSpec.Nested -> spec.name == symbol.name && hasKey(symbol)
      is ClassSpec.Companion -> symbol.isCompanion
      is ClassSpec.TopLevel -> hasKey(symbol)
    }
  }

  fun declaresConstructors(symbol: FirClassSymbol<*>): Boolean {
    return primary && hasKey(symbol)
  }

  fun callableNames(symbol: FirClassSymbol<*>): Set<Name> {
    return if (declaresConstructors(symbol)) spec.shape.callableNames else spec.shape.memberNameSet
  }

  private fun hasKey(symbol: FirClassSymbol<*>): Boolean {
    return (symbol.origin as? FirDeclarationOrigin.Plugin)?.key == spec.key
  }
}

/** All companion shapes contribute members, but only the first can create the companion. */
internal fun MemberContext.nestedShapes(specs: List<ClassSpec>): List<GeneratedClass> {
  val firstCompanion = specs.firstOrNull { it is ClassSpec.Companion }
  return specs.mapNotNull { spec ->
    when (spec) {
      is ClassSpec.Nested -> GeneratedClass(spec, this)
      is ClassSpec.Companion -> GeneratedClass(spec, this, primary = spec === firstCompanion)
      is ClassSpec.TopLevel -> null
    }
  }
}

@OptIn(SymbolInternals::class)
internal fun MemberContext.nestedDeclarations(shapes: List<GeneratedClass>): Map<Name, GeneratedClass> = buildMap {
  for (shape in shapes) {
    val spec = shape.spec
    if (spec is ClassSpec.Nested) putIfAbsent(spec.name, shape)
  }

  val companion = shapes.firstOrNull { it.spec is ClassSpec.Companion }
    ?: return@buildMap

  if ((owner as? FirRegularClassSymbol)?.companionObjectSymbol == null) {
    putIfAbsent(SpecialNames.DEFAULT_NAME_FOR_COMPANION_OBJECT, companion)
  }
}
