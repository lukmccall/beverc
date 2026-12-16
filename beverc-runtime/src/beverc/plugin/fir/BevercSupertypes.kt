package beverc.plugin.fir

import beverc.fir.bind
import beverc.fir.supertypesOf
import beverc.plugin.BevercPlugin
import beverc.plugin.BevercRuntimeErrors
import beverc.plugin.dsl.context.MemberContext
import beverc.plugin.dsl.spec.SupertypeSpec
import beverc.plugin.selection.findClassByName
import org.jetbrains.kotlin.KtRealSourceElementKind
import org.jetbrains.kotlin.descriptors.ClassKind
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
import org.jetbrains.kotlin.fir.extensions.FirDeclarationPredicateRegistrar
import org.jetbrains.kotlin.fir.extensions.FirExtension
import org.jetbrains.kotlin.fir.extensions.FirSupertypeGenerationExtension
import org.jetbrains.kotlin.fir.plugin.createConeType
import org.jetbrains.kotlin.fir.resolve.providers.symbolProvider
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.FirResolvedTypeRef
import org.jetbrains.kotlin.fir.types.classId
import org.jetbrains.kotlin.fir.types.coneType
import org.jetbrains.kotlin.fir.types.renderReadable
import org.jetbrains.kotlin.name.StandardClassIds

/**
 * Adds the supertypes of [plugin]'s `supertypes(...)` rules. Registered by [BevercPlugin.registerExtensions] when
 * there are any; a plugin with its own `FirExtensionRegistrar` registers it there (or a subclass).
 */
public open class BevercSupertypeGenerator(
  session: FirSession,
  private val plugin: BevercPlugin,
) : FirSupertypeGenerationExtension(session) {
  override fun FirDeclarationPredicateRegistrar.registerPredicates() {
    registerSelectors(plugin)
  }

  override fun needTransformSupertypes(declaration: FirClassLikeDeclaration): Boolean {
    val owner = declaration.symbol as? FirClassSymbol<*> ?: return false
    return plugin.supertypeSpecsFor(session, owner).isNotEmpty()
  }

  override fun computeAdditionalSupertypes(
    classLikeDeclaration: FirClassLikeDeclaration,
    resolvedSupertypes: List<FirResolvedTypeRef>,
    typeResolver: TypeResolveService,
  ): List<ConeKotlinType> {
    val owner = classLikeDeclaration.symbol as? FirClassSymbol<*> ?: return emptyList()
    return additionalSupertypes(plugin, owner, resolvedSupertypes.map { it.coneType }).types
  }
}

/**
 * Reports, on the selected class, the `supertypes(...)` rules of [plugin] that [BevercSupertypeGenerator] could not
 * apply. Registered with it by [BevercPlugin.registerExtensions]; a plugin with its own `FirExtensionRegistrar`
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

private fun BevercPlugin.supertypeSpecsFor(session: FirSession, owner: FirClassSymbol<*>): List<SupertypeSpec> =
  if (owner.isPluginGenerated) emptyList()
  else supertypeRules.filter { it.selector.matches(session, owner) }.flatMap { it.supertypes }

/** The generator and checker share the same resolution so they agree on which types can be added. */
private class AdditionalSupertypes(val types: List<ConeKotlinType>, val problems: List<String>)

private fun FirExtension.additionalSupertypes(
  plugin: BevercPlugin,
  owner: FirClassSymbol<*>,
  declared: List<ConeKotlinType>,
): AdditionalSupertypes {
  val specs = plugin.supertypeSpecsFor(session, owner)
  if (specs.isEmpty()) return AdditionalSupertypes(emptyList(), emptyList())

  val context = MemberContext(session, owner)
  val types = mutableListOf<ConeKotlinType>()
  val problems = mutableListOf<String>()

  fun add(type: ConeKotlinType) {
    val id = type.classId
    if (id == StandardClassIds.Any) return
    val existing = declared.firstOrNull { it.classId == id } ?: types.firstOrNull { it.classId == id }
    if (existing != null) {
      if (!existing.typeArguments.contentEquals(type.typeArguments)) {
        problems += "cannot add supertype ${type.renderReadable()}: the class already has ${existing.renderReadable()}"
      }
      return
    }
    // A superclass would require a constructor call that the selected class doesn't make.
    val symbol = id?.let { session.symbolProvider.getClassLikeSymbolByClassId(it) } as? FirRegularClassSymbol
    if (symbol?.classKind != ClassKind.INTERFACE) {
      problems += "cannot add supertype ${type.renderReadable()}: only interfaces can be added"
      return
    }
    types += type
  }

  for (spec in specs) {
    when (spec) {
      is SupertypeSpec.Shaped -> supertypesOf(spec.shape.bind(spec.typeArguments(context))).forEach(::add)
      is SupertypeSpec.Named -> context.resolveSupertype(spec, problems)?.let(::add)
    }
  }
  return AdditionalSupertypes(types, problems)
}

private fun MemberContext.resolveSupertype(
  spec: SupertypeSpec.Named,
  problems: MutableList<String>,
): ConeKotlinType? {
  val name = spec.fqName
  val symbol = session.findClassByName<FirRegularClassSymbol>(name)
  if (symbol == null) {
    problems += "supertypes(\"$name\"): class $name is not available in this compilation"
    return null
  }

  val arguments = spec.typeArguments(this)
  val expected = symbol.typeParameterSymbols.size
  if (arguments.size != expected) {
    problems += "supertypes(\"$name\"): $name has $expected type parameter(s), got ${arguments.size} type argument(s)"
    return null
  }
  return symbol.classId.createConeType(session, arguments.toTypedArray())
}
