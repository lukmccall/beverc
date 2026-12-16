package beverc.plugin.fir

import beverc.plugin.BevercPlugin
import beverc.plugin.BevercRuntimeErrors
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.DeclarationCheckers
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirClassChecker
import org.jetbrains.kotlin.fir.analysis.extensions.FirAdditionalCheckersExtension
import org.jetbrains.kotlin.fir.declarations.FirClass
import org.jetbrains.kotlin.fir.declarations.FirClassLikeDeclaration
import org.jetbrains.kotlin.fir.declarations.FirDeclarationDataKey
import org.jetbrains.kotlin.fir.declarations.FirDeclarationDataRegistry

/**
 * Reports problems recorded by [BevercSupertypeGenerator] on the selected class.
 * [BevercPlugin.registerExtensions] registers both extensions and [BevercRuntimeErrors] automatically.
 * Custom FIR registrars should add `+::BevercSupertypeChecker` and call `registerDiagnosticContainers(BevercRuntimeErrors)`.
 */
public open class BevercSupertypeChecker(session: FirSession) : FirAdditionalCheckersExtension(session) {
  override val declarationCheckers: DeclarationCheckers = object : DeclarationCheckers() {
    override val classCheckers: Set<FirClassChecker> = setOf(SupertypeProblemChecker)
  }
}

// FIR merges class checkers into a set, so this object runs once even if several plugins register it.
private object SupertypeProblemChecker : FirClassChecker(MppCheckerKind.Common) {
  context(context: CheckerContext, reporter: DiagnosticReporter)
  override fun check(declaration: FirClass) {
    for (problem in declaration.supertypeProblems.orEmpty()) {
      reporter.reportOn(declaration.source, BevercRuntimeErrors.SUPERTYPE_NOT_APPLICABLE, problem, context)
    }
  }
}

private object SupertypeProblemsKey : FirDeclarationDataKey()

private var FirClassLikeDeclaration.supertypeProblems: List<String>?
  by FirDeclarationDataRegistry.data(SupertypeProblemsKey)

internal fun FirClassLikeDeclaration.recordSupertypeProblems(problems: List<String>) {
  if (problems.isNotEmpty()) {
    supertypeProblems = supertypeProblems.orEmpty() + problems
  }
}
