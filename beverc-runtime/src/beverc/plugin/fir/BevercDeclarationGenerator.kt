package beverc.plugin.fir

import beverc.fir.BoundShape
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
import beverc.plugin.BevercPlugin
import beverc.plugin.SiblingOrigin
import beverc.plugin.dsl.context.MemberContext
import beverc.plugin.dsl.spec.ClassSpec
import beverc.plugin.siblingOrigin
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.extensions.ExperimentalTopLevelDeclarationsGenerationApi
import org.jetbrains.kotlin.fir.extensions.FirDeclarationGenerationExtension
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

/**
 * Generates template functions, classes and members from shapes, and siblings in FIR.
 * [BevercPlugin.registerExtensions] registers this automatically. Custom FIR registrars should
 * register [BevercSelectorRegistrar] before this generator or its subclass.
 */
public open class BevercDeclarationGenerator(
  session: FirSession,
  private val plugin: BevercPlugin,
) : FirDeclarationGenerationExtension(session) {

  private val rules = FirRuleIndex(session, plugin)

  private fun GeneratedClass.bound(): BoundShape {
    return spec.bind(MemberContext(session, owner))
  }

  @OptIn(SymbolInternals::class)
  override fun getNestedClassifiersNames(
    classSymbol: FirClassSymbol<*>,
    context: NestedClassGenerationContext,
  ): Set<Name> {
    return rules.classSpecsFor(classSymbol).mapNotNullTo(LinkedHashSet()) { spec ->
      when (spec) {
        is ClassSpec.Nested -> spec.name

        is ClassSpec.Companion -> SpecialNames.DEFAULT_NAME_FOR_COMPANION_OBJECT.takeIf {
          (classSymbol as? FirRegularClassSymbol)?.companionObjectSymbol == null
        }

        is ClassSpec.TopLevel -> null
      }
    }
  }

  override fun generateNestedClassLikeDeclaration(
    owner: FirClassSymbol<*>,
    name: Name,
    context: NestedClassGenerationContext,
  ): FirClassLikeSymbol<*>? {
    val specs = rules.classSpecsFor(owner)
    val memberContext = MemberContext(session, owner)
    specs.firstOrNull { it is ClassSpec.Nested && it.name == name }?.let { spec ->
      return createNestedClassFromShape(
        owner = owner,
        name = name,
        shape = spec.bind(memberContext),
        key = spec.key
      ).symbol
    }

    if (name == SpecialNames.DEFAULT_NAME_FOR_COMPANION_OBJECT) {
      val spec = specs.firstOrNull { it is ClassSpec.Companion }
        ?: return null

      return createCompanionObjectFromShape(
        owner,
        spec.bind(memberContext),
        spec.key
      ).symbol
    }

    return null
  }

  override fun getTopLevelClassIds(): Set<ClassId> {
    return rules.topLevelClasses.keys
  }

  override fun generateTopLevelClassLikeDeclaration(classId: ClassId): FirClassLikeSymbol<*>? {
    val generated = rules.topLevelClasses[classId]
      ?: return null

    return createTopLevelClassFromShape(
      classId,
      generated.bound(),
      generated.spec.key
    ).symbol
  }

  override fun getCallableNamesForClass(classSymbol: FirClassSymbol<*>, context: MemberGenerationContext): Set<Name> {
    return buildSet {
      addAll(rules.functionsFor(classSymbol).keys)
      for (generated in rules.generatedClasses(classSymbol)) {
        val shape = generated.spec.shape
        val elements = if (generated.declaresConstructors) {
          shape.callableNames
        } else {
          shape.memberNameSet
        }

        addAll(elements)
      }
      addAll(rules.siblingsOf(classSymbol).keys)
    }
  }

  override fun generateConstructors(context: MemberGenerationContext): List<FirConstructorSymbol> {
    val owner = context.owner
    return rules
      .generatedClasses(owner)
      .filter { it.declaresConstructors }
      .flatMap { generated ->
        // Objects delegate to `Any()`.
        val isObject = owner.classKind == ClassKind.OBJECT
        createConstructorsFromShape(
          owner = owner,
          shape = generated.bound(),
          key = generated.spec.key,
          generateDelegatedNoArgConstructorCall = isObject,
        )
      }
      .map { it.symbol }
  }

  override fun generateProperties(callableId: CallableId, context: MemberGenerationContext?): List<FirPropertySymbol> {
    val owner = context?.owner
      ?: return emptyList()

    return rules
      .generatedClasses(owner)
      .flatMap { generated ->
        createPropertiesFromShape(
          owner = owner,
          shape = generated.bound(),
          name = callableId.callableName,
          key = generated.spec.key
        )
      }
      .map { it.symbol }
  }

  override fun generateFunctions(
    callableId: CallableId,
    context: MemberGenerationContext?,
  ): List<FirNamedFunctionSymbol> {
    val owner = context?.owner
      ?: return plugin
        .functionsById[callableId]
        .orEmpty()
        .map {
          createTopLevelFunctionFromTemplate(
            it.packageFqName,
            it.instance,
            it.fileName
          ).symbol
        }

    val name = callableId.callableName
    val memberContext = MemberContext(session, owner)

    return buildList {
      for (function in rules.functionsFor(owner)[name].orEmpty()) {
        val instance = function.instance(memberContext)
        val memberFunction = createMemberFunctionFromTemplate(
          owner = owner,
          instance = instance,
          isOverride = function.isOverride
        ).symbol
        add(memberFunction)
      }

      for (generated in rules.generatedClasses(owner)) {
        createFunctionsFromShape(
          owner = owner,
          shape = generated.bound(),
          name = name,
          key = generated.spec.key
        ).mapTo(this) { it.symbol }
      }

      for (match in rules.siblingsOf(owner)[name].orEmpty()) {
        val spec = match.spec
        val sibling = match.context
        val shape = spec.shape.bind(spec.typeArguments(sibling))
        val function = createFunctionFromShape(
          owner = owner,
          shape = shape,
          member = spec.member,
          key = spec.key,
          name = name,
          parameters = spec.parameters(sibling)
        )
        function.siblingOrigin = SiblingOrigin(sibling.original, spec)
        add(function.symbol)
      }
    }
  }

  @ExperimentalTopLevelDeclarationsGenerationApi
  override fun getTopLevelCallableIds(): Set<CallableId> {
    return plugin.functionsById.keys
  }

  override fun hasPackage(packageFqName: FqName): Boolean {
    return packageFqName in plugin.topLevelPackages
  }
}
