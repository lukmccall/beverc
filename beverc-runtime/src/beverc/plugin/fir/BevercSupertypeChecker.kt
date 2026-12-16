package beverc.plugin.fir

import beverc.plugin.BevercPlugin
import beverc.plugin.BevercRuntimeErrors
import org.jetbrains.kotlin.KtRealSourceElementKind
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.DeclarationCheckers
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirClassChecker
import org.jetbrains.kotlin.fir.analysis.extensions.FirAdditionalCheckersExtension
import org.jetbrains.kotlin.fir.declarations.FirClass
import org.jetbrains.kotlin.fir.types.coneType

/**
 * Reports, on the selected class, the `supertypes(...)` rules of [plugin] that [BevercSupertypeGenerator] could not
 * apply. Registered with it by [beverc.plugin.BevercPlugin.registerExtensions]; a plugin with its own `FirExtensionRegistrar`
 * registers both (and `registerDiagnosticContainers(BevercRuntimeErrors)`).
 */
public open class BevercSupertypeChecker(
  session: FirSession,
  private val plugin: BevercPlugin,
) : FirAdditionalCheckersExtension(session) {
  override val declarationCheckers: DeclarationCheckers = object : DeclarationCheckers() {
    override val classCheckers: Set<FirClassChecker> = setOf(Checker())
  }

  private inner class Checker : FirClassChecker(MppCheckerKind.Common) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(declaration: FirClass) {
      // Supertypes added by plugins have no source: these are the ones the user wrote.
      val declared = declaration.superTypeRefs.filter { it.source?.kind is KtRealSourceElementKind }.map { it.coneType }
      for (problem in additionalSupertypes(plugin, declaration.symbol, declared).problems) {
        reporter.reportOn(declaration.source, BevercRuntimeErrors.SUPERTYPE_NOT_APPLICABLE, problem, context)
      }
    }
  }
}
