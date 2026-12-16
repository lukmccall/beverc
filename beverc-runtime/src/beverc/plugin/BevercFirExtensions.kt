package beverc.plugin

import beverc.fir.bind
import beverc.fir.callableNames
import beverc.fir.createCompanionObjectFromShape
import beverc.fir.createConstructorsFromShape
import beverc.fir.createFunctionFromShape
import beverc.fir.createFunctionsFromShape
import beverc.fir.createMemberFunctionFromTemplate
import beverc.fir.createNestedClassFromShape
import beverc.fir.createPropertiesFromShape
import beverc.fir.createTopLevelClassFromShape
import beverc.fir.createTopLevelFunctionFromTemplate
import beverc.fir.memberNameSet
import beverc.fir.supertypesOf
import beverc.model.TClassKind
import org.jetbrains.kotlin.GeneratedDeclarationKey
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
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirClass
import org.jetbrains.kotlin.fir.declarations.FirClassLikeDeclaration
import org.jetbrains.kotlin.fir.declarations.FirDeclarationOrigin
import org.jetbrains.kotlin.fir.declarations.utils.isCompanion
import org.jetbrains.kotlin.fir.extensions.*
import org.jetbrains.kotlin.fir.plugin.createConeType
import org.jetbrains.kotlin.fir.resolve.providers.symbolProvider
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirConstructorSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.FirResolvedTypeRef
import org.jetbrains.kotlin.fir.types.classId
import org.jetbrains.kotlin.fir.types.coneType
import org.jetbrains.kotlin.fir.types.renderReadable
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames
import org.jetbrains.kotlin.name.StandardClassIds
import java.util.concurrent.ConcurrentHashMap

internal class BevercFirExtensionRegistrar(private val plugin: BevercPlugin) : FirExtensionRegistrar() {
  override fun ExtensionRegistrarContext.configurePlugin() {
    +{ session: FirSession -> BevercDeclarationGenerator(session, plugin) }
    if (plugin.supertypeRules.isNotEmpty()) {
      +{ session: FirSession -> BevercSupertypeGenerator(session, plugin) }
      +{ session: FirSession -> BevercSupertypeChecker(session, plugin) }
    }
    registerDiagnosticContainers(BevercRuntimeErrors)
  }
}

private fun FirDeclarationPredicateRegistrar.registerSelectors(plugin: BevercPlugin) {
  plugin.memberRules.forEach { rule -> (rule.selector as? ClassSelector.Annotated)?.let { register(it.predicate) } }
  plugin.siblingRules.forEach { rule -> (rule.selector as? FunctionSelector.Annotated)?.let { register(it.predicate) } }
}

private val FirClassSymbol<*>.isPluginGenerated: Boolean get() = origin is FirDeclarationOrigin.Plugin

private fun FirClassSymbol<*>.isGeneratedWith(key: GeneratedDeclarationKey): Boolean =
  (origin as? FirDeclarationOrigin.Plugin)?.key == key

/** A class generated from [spec] for the selected class [owner] (or the user's companion [spec] adds members to). */
private class GeneratedClass(val spec: ClassSpec, val owner: FirClassSymbol<*>, val declaresConstructors: Boolean)

/**
 * The FIR declarations of [plugin]: template functions, classes and members from shapes, siblings. Registered by
 * [BevercPlugin.registerExtensions]; a plugin with its own `FirExtensionRegistrar` registers it there (or a subclass,
 * to keep an existing name): `+{ session: FirSession -> BevercDeclarationGenerator(session, plugin) }`.
 */
@OptIn(SymbolInternals::class, DirectDeclarationsAccess::class)
public open class BevercDeclarationGenerator(
  session: FirSession,
  private val plugin: BevercPlugin,
) : FirDeclarationGenerationExtension(session) {

  override fun FirDeclarationPredicateRegistrar.registerPredicates() {
    registerSelectors(plugin)
  }

  /** FIR asks once per generated name: match each class against the rules only once. */
  private val rulesByClass = ConcurrentHashMap<FirClassSymbol<*>, List<MemberRule>>()

  private fun rulesFor(owner: FirClassSymbol<*>): List<MemberRule> = rulesByClass.getOrPut(owner) {
    plugin.memberRules.filter { it.selector.matches(session, owner) }
  }

  private fun functionsFor(owner: FirClassSymbol<*>): List<MemberFunction> =
    if (owner.classKind != ClassKind.CLASS && owner.classKind != ClassKind.OBJECT) emptyList()
    else rulesFor(owner).flatMap { it.functions }

  /** Class specs apply to the user's classes only, never to what a plugin generated. */
  private fun classSpecsFor(owner: FirClassSymbol<*>): List<ClassSpec> =
    if (owner.isPluginGenerated) emptyList() else rulesFor(owner).flatMap { it.classes }

  // ------------------------------------------------------------------------------------------ classes

  private val generatedByClass = ConcurrentHashMap<FirClassSymbol<*>, List<GeneratedClass>>()

  /** What [classSymbol] was generated from (or, for a user-written companion, what adds members to it). */
  private fun generatedClasses(classSymbol: FirClassSymbol<*>): List<GeneratedClass> =
    generatedByClass.getOrPut(classSymbol) { findGeneratedClasses(classSymbol) }

  private fun findGeneratedClasses(symbol: FirClassSymbol<*>): List<GeneratedClass> {
    topLevelClasses[symbol.classId]?.let { (owner, spec) ->
      if (!symbol.isGeneratedWith(spec.key)) return emptyList()
      return listOf(GeneratedClass(spec, owner, declaresConstructors = true))
    }
    val outerId = symbol.classId.outerClassId ?: return emptyList()
    val outer = session.symbolProvider.getClassLikeSymbolByClassId(outerId) as? FirClassSymbol<*> ?: return emptyList()
    val specs = classSpecsFor(outer)
    val firstCompanion = specs.firstOrNull { it is ClassSpec.Companion }
    return specs.mapNotNull { spec ->
      when (spec) {
        is ClassSpec.Nested -> {
          if (symbol.name != spec.name || !symbol.isGeneratedWith(spec.key)) return@mapNotNull null
          GeneratedClass(spec, outer, declaresConstructors = true)
        }
        is ClassSpec.Companion -> {
          if ((symbol as? FirRegularClassSymbol)?.isCompanion != true) return@mapNotNull null
          // Only the first spec creates a companion. Later specs add members to it.
          val created = spec === firstCompanion && symbol.isGeneratedWith(spec.key)
          GeneratedClass(spec, outer, declaresConstructors = created)
        }
        is ClassSpec.TopLevel -> null
      }
    }
  }

  private fun GeneratedClass.bound() = spec.bind(MemberContext(session, owner))

  override fun getNestedClassifiersNames(
    classSymbol: FirClassSymbol<*>,
    context: NestedClassGenerationContext,
  ): Set<Name> =
    classSpecsFor(classSymbol).mapNotNullTo(LinkedHashSet()) { spec ->
      when (spec) {
        is ClassSpec.Nested -> spec.name
        is ClassSpec.Companion -> SpecialNames.DEFAULT_NAME_FOR_COMPANION_OBJECT.takeIf {
          (classSymbol as? FirRegularClassSymbol)?.companionObjectSymbol == null
        }
        is ClassSpec.TopLevel -> null
      }
    }

  override fun generateNestedClassLikeDeclaration(
    owner: FirClassSymbol<*>,
    name: Name,
    context: NestedClassGenerationContext,
  ): FirClassLikeSymbol<*>? {
    val specs = classSpecsFor(owner)
    val memberContext = MemberContext(session, owner)
    specs.filterIsInstance<ClassSpec.Nested>().firstOrNull { it.name == name }?.let { spec ->
      return createNestedClassFromShape(owner, name, spec.bind(memberContext), spec.key).symbol
    }
    if (name == SpecialNames.DEFAULT_NAME_FOR_COMPANION_OBJECT) {
      val spec = specs.filterIsInstance<ClassSpec.Companion>().firstOrNull() ?: return null
      return createCompanionObjectFromShape(owner, spec.bind(memberContext), spec.key).symbol
    }
    return null
  }

  /** Top-level classes by id, with the selected class and spec each is generated for. */
  private val topLevelClasses: Map<ClassId, Pair<FirClassSymbol<*>, ClassSpec.TopLevel>> by lazy {
    if (!plugin.hasTopLevelClasses) return@lazy emptyMap()
    buildMap {
      for (rule in plugin.memberRules) {
        val specs = rule.classes.filterIsInstance<ClassSpec.TopLevel>()
        if (specs.isEmpty()) continue
        for (owner in candidatesOf(rule.selector)) {
          if (owner.isPluginGenerated || !rule.selector.matches(session, owner)) continue
          val info = owner.toClassInfo()
          for (spec in specs) {
            val classId = spec.classId(info)
            check(classId !in this) { "beverc: top-level class $classId is generated for two classes" }
            put(classId, owner to spec)
          }
        }
      }
    }
  }

  private fun candidatesOf(selector: ClassSelector): List<FirClassSymbol<*>> = when (selector) {
    is ClassSelector.Annotated ->
      session.predicateBasedProvider.getSymbolsByPredicate(selector.predicate).filterIsInstance<FirClassSymbol<*>>()
    is ClassSelector.Named -> listOfNotNull(session.findClassByName<FirClassSymbol<*>>(selector.fqName))
    is ClassSelector.Matching -> emptyList() // rejected when the plugin is built
  }

  override fun getTopLevelClassIds(): Set<ClassId> = topLevelClasses.keys

  override fun generateTopLevelClassLikeDeclaration(classId: ClassId): FirClassLikeSymbol<*>? {
    val (owner, spec) = topLevelClasses[classId] ?: return null
    return createTopLevelClassFromShape(classId, spec.bind(MemberContext(session, owner)), spec.key).symbol
  }

  // ------------------------------------------------------------------------------------------ siblings

  /** The functions of [owner] a `sibling` rule selects, with the spec of each sibling. */
  private val siblingsByClass = ConcurrentHashMap<FirClassSymbol<*>, List<Pair<SiblingSpec, SiblingContext>>>()

  private fun siblingsOf(owner: FirClassSymbol<*>) = siblingsByClass.getOrPut(owner) {
    if (plugin.siblingRules.isEmpty() || owner.isPluginGenerated) return@getOrPut emptyList()
    val functions = owner.declarationSymbols.filterIsInstance<FirNamedFunctionSymbol>()
    plugin.siblingRules.flatMap { rule ->
      functions.filter { rule.selector.matches(session, it) }.flatMap { original ->
        val context = SiblingContext(session, owner, original)
        rule.siblings.map { it to context }
      }
    }
  }

  // ------------------------------------------------------------------------------------------ members

  override fun getCallableNamesForClass(classSymbol: FirClassSymbol<*>, context: MemberGenerationContext): Set<Name> {
    val names = functionsFor(classSymbol).mapTo(LinkedHashSet()) { Name.identifier(it.name) }
    for (generated in generatedClasses(classSymbol)) {
      val shape = generated.spec.shape
      names += if (generated.declaresConstructors) shape.callableNames else shape.memberNameSet
    }
    siblingsOf(classSymbol).mapTo(names) { (spec, siblingContext) -> spec.name(siblingContext) }
    return names
  }

  override fun generateConstructors(context: MemberGenerationContext): List<FirConstructorSymbol> {
    val owner = context.owner
    return generatedClasses(owner).filter { it.declaresConstructors }.flatMap { generated ->
      // Objects delegate to `Any()`.
      val isObject = generated.spec is ClassSpec.Companion || generated.spec.shape.kind == TClassKind.OBJECT
      createConstructorsFromShape(
        owner, generated.bound(), generated.spec.key, generateDelegatedNoArgConstructorCall = isObject,
      )
    }.map { it.symbol }
  }

  override fun generateProperties(callableId: CallableId, context: MemberGenerationContext?): List<FirPropertySymbol> {
    val owner = context?.owner ?: return emptyList()
    return generatedClasses(owner).flatMap { generated ->
      createPropertiesFromShape(owner, generated.bound(), callableId.callableName, generated.spec.key)
    }.map { it.symbol }
  }

  override fun generateFunctions(
    callableId: CallableId,
    context: MemberGenerationContext?,
  ): List<FirNamedFunctionSymbol> {
    val owner = context?.owner
    if (owner == null) {
      return plugin.functionsById[callableId].orEmpty().map {
        createTopLevelFunctionFromTemplate(it.packageFqName, it.instance, it.fileName).symbol
      }
    }
    val name = callableId.callableName
    val memberContext = MemberContext(session, owner)
    return buildList {
      for (function in functionsFor(owner)) {
        if (function.name != name.asString()) continue
        val instance = function.instance(memberContext)
        add(createMemberFunctionFromTemplate(owner, instance, function.isOverride).symbol)
      }
      for (generated in generatedClasses(owner)) {
        createFunctionsFromShape(owner, generated.bound(), name, generated.spec.key).mapTo(this) { it.symbol }
      }
      for ((spec, sibling) in siblingsOf(owner)) {
        if (spec.name(sibling) != name) continue
        val shape = spec.shape.bind(spec.typeArguments(sibling))
        val function = createFunctionFromShape(owner, shape, spec.member, spec.key, name, spec.parameters(sibling))
        function.siblingOrigin = SiblingOrigin(sibling.original, spec)
        add(function.symbol)
      }
    }
  }

  @ExperimentalTopLevelDeclarationsGenerationApi
  override fun getTopLevelCallableIds(): Set<CallableId> = plugin.functionsById.keys

  override fun hasPackage(packageFqName: FqName): Boolean = packageFqName in plugin.topLevelPackages
}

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

  override fun needTransformSupertypes(declaration: FirClassLikeDeclaration): Boolean =
    (declaration.symbol as? FirClassSymbol<*>)?.let { plugin.supertypeSpecsFor(session, it).isNotEmpty() } == true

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
      is SupertypeSpec.Named -> {
        val name = spec.fqName
        val symbol = session.findClassByName<FirRegularClassSymbol>(name)
        if (symbol == null) {
          problems += "supertypes(\"$name\"): class $name is not available in this compilation"
          continue
        }
        val arguments = spec.typeArguments(context)
        val expected = symbol.typeParameterSymbols.size
        if (arguments.size != expected) {
          problems += "supertypes(\"$name\"): $name has $expected type parameter(s), " +
            "got ${arguments.size} type argument(s)"
          continue
        }
        add(symbol.classId.createConeType(session, arguments.toTypedArray()))
      }
    }
  }
  return AdditionalSupertypes(types, problems)
}
