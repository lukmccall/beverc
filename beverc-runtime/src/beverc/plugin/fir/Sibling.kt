package beverc.plugin.fir

import beverc.plugin.BevercPlugin
import beverc.plugin.dsl.context.MemberContext
import beverc.plugin.dsl.context.SiblingContext
import beverc.plugin.dsl.spec.SiblingSpec
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.name.Name

internal class Sibling(val spec: SiblingSpec, val context: SiblingContext) {
  val name = spec.name(context)
}

@OptIn(DirectDeclarationsAccess::class)
internal fun BevercPlugin.siblingsFor(context: MemberContext): Map<Name, List<Sibling>> {
  val owner = context.owner
  if (siblingRules.isEmpty() || owner.isPluginGenerated) return emptyMap()

  val functions = owner.declarationSymbols.filterIsInstance<FirNamedFunctionSymbol>()
  val siblings = mutableListOf<Sibling>()
  for (rule in siblingRules) {
    for (original in functions) {
      if (!rule.selector.matches(context.session, original)) continue

      val sibling = SiblingContext(context.session, owner, original)
      rule.siblings.mapTo(siblings) { Sibling(it, sibling) }
    }
  }
  return siblings.groupBy { it.name }
}
