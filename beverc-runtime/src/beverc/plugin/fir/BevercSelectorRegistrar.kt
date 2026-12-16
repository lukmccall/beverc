package beverc.plugin.fir

import beverc.plugin.BevercPlugin
import beverc.plugin.selection.ClassSelector
import beverc.plugin.selection.FunctionSelector
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.extensions.FirDeclarationPredicateRegistrar
import org.jetbrains.kotlin.fir.extensions.FirExtensionSessionComponent

/**
 * Registers the annotation predicates shared by the FIR generators during session initialization.
 * [BevercPlugin.registerExtensions] includes this automatically. In a custom `FirExtensionRegistrar`,
 * add `+{ session: FirSession -> BevercSelectorRegistrar(session, plugin) }` once before the generators.
 */
public class BevercSelectorRegistrar(
  session: FirSession,
  private val plugin: BevercPlugin,
) : FirExtensionSessionComponent(session) {
  override fun FirDeclarationPredicateRegistrar.registerPredicates() {
    for (rule in plugin.memberRules) {
      val selector = rule.selector
      if (selector is ClassSelector.Annotated) {
        register(selector.predicate)
      }
    }
    for (rule in plugin.siblingRules) {
      val selector = rule.selector
      if (selector is FunctionSelector.Annotated) {
        register(selector.predicate)
      }
    }
  }
}
