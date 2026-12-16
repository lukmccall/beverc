package beverc.plugin.fir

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
import beverc.model.TClassKind
import beverc.plugin.BevercPlugin
import beverc.plugin.BevercRuntimeErrors
import beverc.plugin.SiblingOrigin
import beverc.plugin.dsl.ClassTarget
import beverc.plugin.dsl.MemberContext
import beverc.plugin.selection.ClassSelector
import beverc.plugin.selection.FunctionSelector
import beverc.plugin.siblingOrigin
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.extensions.ExperimentalTopLevelDeclarationsGenerationApi
import org.jetbrains.kotlin.fir.extensions.FirDeclarationGenerationExtension
import org.jetbrains.kotlin.fir.extensions.FirDeclarationPredicateRegistrar
import org.jetbrains.kotlin.fir.extensions.FirExtensionRegistrar
import org.jetbrains.kotlin.fir.extensions.MemberGenerationContext
import org.jetbrains.kotlin.fir.extensions.NestedClassGenerationContext
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirConstructorSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames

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

internal fun FirDeclarationPredicateRegistrar.registerSelectors(plugin: BevercPlugin) {
  for (rule in plugin.memberRules) {
    val selector = rule.selector
    if (selector is ClassSelector.Annotated) register(selector.predicate)
  }
  for (rule in plugin.siblingRules) {
    val selector = rule.selector
    if (selector is FunctionSelector.Annotated) register(selector.predicate)
  }
}

/**
 * The FIR declarations of [plugin]: template functions, classes and members from shapes, siblings. Registered by
 * [BevercPlugin.registerExtensions]; a plugin with its own `FirExtensionRegistrar` registers it there (or a subclass,
 * to keep an existing name): `+{ session: FirSession -> BevercDeclarationGenerator(session, plugin) }`.
 */
public open class BevercDeclarationGenerator(
  session: FirSession,
  private val plugin: BevercPlugin,
) : FirDeclarationGenerationExtension(session) {

  private val rules = FirRuleIndex(session, plugin)

  override fun FirDeclarationPredicateRegistrar.registerPredicates() {
    registerSelectors(plugin)
  }

  private fun GeneratedClass.bound() = spec.bind(MemberContext(session, owner))

  @OptIn(SymbolInternals::class)
  override fun getNestedClassifiersNames(
    classSymbol: FirClassSymbol<*>,
    context: NestedClassGenerationContext,
  ): Set<Name> =
    rules.classSpecsFor(classSymbol).mapNotNullTo(LinkedHashSet()) { spec ->
      when (val target = spec.target) {
        is ClassTarget.Nested -> target.name
        ClassTarget.Companion -> SpecialNames.DEFAULT_NAME_FOR_COMPANION_OBJECT.takeIf {
          (classSymbol as? FirRegularClassSymbol)?.companionObjectSymbol == null
        }
        is ClassTarget.TopLevel -> null
      }
    }

  override fun generateNestedClassLikeDeclaration(
    owner: FirClassSymbol<*>,
    name: Name,
    context: NestedClassGenerationContext,
  ): FirClassLikeSymbol<*>? {
    val specs = rules.classSpecsFor(owner)
    val memberContext = MemberContext(session, owner)
    val nested = ClassTarget.Nested(name)
    specs.firstOrNull { it.target == nested }?.let { spec ->
      return createNestedClassFromShape(owner, name, spec.bind(memberContext), spec.key).symbol
    }
    if (name == SpecialNames.DEFAULT_NAME_FOR_COMPANION_OBJECT) {
      val spec = specs.firstOrNull { it.target == ClassTarget.Companion } ?: return null
      return createCompanionObjectFromShape(owner, spec.bind(memberContext), spec.key).symbol
    }
    return null
  }

  override fun getTopLevelClassIds(): Set<ClassId> = rules.topLevelClasses.keys

  override fun generateTopLevelClassLikeDeclaration(classId: ClassId): FirClassLikeSymbol<*>? {
    val generated = rules.topLevelClasses[classId] ?: return null
    return createTopLevelClassFromShape(classId, generated.bound(), generated.spec.key).symbol
  }

  override fun getCallableNamesForClass(classSymbol: FirClassSymbol<*>, context: MemberGenerationContext): Set<Name> = buildSet {
    addAll(rules.functionsFor(classSymbol).keys)
    for (generated in rules.generatedClasses(classSymbol)) {
      val shape = generated.spec.shape
      addAll(if (generated.declaresConstructors) shape.callableNames else shape.memberNameSet)
    }
    addAll(rules.siblingsOf(classSymbol).keys)
  }

  override fun generateConstructors(context: MemberGenerationContext): List<FirConstructorSymbol> {
    val owner = context.owner
    return rules.generatedClasses(owner).filter { it.declaresConstructors }.flatMap { generated ->
      // Objects delegate to `Any()`.
      val isObject = generated.spec.target == ClassTarget.Companion || generated.spec.shape.kind == TClassKind.OBJECT
      createConstructorsFromShape(
        owner, generated.bound(), generated.spec.key, generateDelegatedNoArgConstructorCall = isObject,
      )
    }.map { it.symbol }
  }

  override fun generateProperties(callableId: CallableId, context: MemberGenerationContext?): List<FirPropertySymbol> {
    val owner = context?.owner ?: return emptyList()
    return rules.generatedClasses(owner).flatMap { generated ->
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
      for (function in rules.functionsFor(owner)[name].orEmpty()) {
        val instance = function.instance(memberContext)
        add(createMemberFunctionFromTemplate(owner, instance, function.isOverride).symbol)
      }
      for (generated in rules.generatedClasses(owner)) {
        createFunctionsFromShape(owner, generated.bound(), name, generated.spec.key).mapTo(this) { it.symbol }
      }
      for (match in rules.siblingsOf(owner)[name].orEmpty()) {
        val spec = match.spec
        val sibling = match.context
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
