package beverc.plugin.fir

import beverc.plugin.BevercPlugin
import beverc.plugin.BevercRuntimeErrors
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.extensions.FirExtensionRegistrar

internal class BevercFirExtensionRegistrar(private val plugin: BevercPlugin) : FirExtensionRegistrar() {
  override fun ExtensionRegistrarContext.configurePlugin() {
    +{ session: FirSession -> BevercSelectorRegistrar(session, plugin) }
    +{ session: FirSession -> BevercDeclarationGenerator(session, plugin) }
    if (plugin.supertypeRules.isNotEmpty()) {
      +{ session: FirSession -> BevercSupertypeGenerator(session, plugin) }
      +{ session: FirSession -> BevercSupertypeChecker(session, plugin) }
    }
    registerDiagnosticContainers(BevercRuntimeErrors)
  }
}
