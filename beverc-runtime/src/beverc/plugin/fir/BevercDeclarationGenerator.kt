package beverc.plugin.fir

import beverc.fir.bind
import beverc.fir.createCompanionObjectFromShape
import beverc.fir.createConstructorsFromShape
import beverc.fir.createFunctionFromShape
import beverc.fir.createFunctionsFromShape
import beverc.fir.createMemberFunctionFromTemplate
import beverc.fir.createNestedClassFromShape
import beverc.fir.createPropertiesFromShape
import beverc.fir.createTopLevelClassFromShape
import beverc.fir.createTopLevelFunctionFromTemplate
import beverc.plugin.BevercPlugin
import beverc.plugin.SiblingOrigin
import beverc.plugin.dsl.spec.ClassSpec
import beverc.plugin.siblingOrigin
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.extensions.ExperimentalTopLevelDeclarationsGenerationApi
import org.jetbrains.kotlin.fir.extensions.FirDeclarationGenerationExtension
import org.jetbrains.kotlin.fir.extensions.MemberGenerationContext
import org.jetbrains.kotlin.fir.extensions.NestedClassGenerationContext
import org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirConstructorSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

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

  override fun getNestedClassifiersNames(
    classSymbol: FirClassSymbol<*>,
    context: NestedClassGenerationContext,
  ): Set<Name> {
    return rules[classSymbol].nestedClasses.keys
  }

  override fun generateNestedClassLikeDeclaration(
    owner: FirClassSymbol<*>,
    name: Name,
    context: NestedClassGenerationContext,
  ): FirClassLikeSymbol<*>? {
    val generated = rules[owner].nestedClasses[name] ?: return null
    return when (val spec = generated.spec) {
      is ClassSpec.Nested -> createNestedClassFromShape(owner, name, generated.shape, spec.key).symbol
      is ClassSpec.Companion -> createCompanionObjectFromShape(owner, generated.shape, spec.key).symbol
      is ClassSpec.TopLevel -> null
    }
  }

  override fun getTopLevelClassIds(): Set<ClassId> {
    return rules.topLevelClasses.keys
  }

  override fun generateTopLevelClassLikeDeclaration(classId: ClassId): FirClassLikeSymbol<*>? {
    val generated = rules.topLevelClasses[classId] ?: return null
    return createTopLevelClassFromShape(classId, generated.shape, generated.spec.key).symbol
  }

  override fun getCallableNamesForClass(classSymbol: FirClassSymbol<*>, context: MemberGenerationContext): Set<Name> {
    return rules[classSymbol].callableNames
  }

  override fun generateConstructors(context: MemberGenerationContext): List<FirConstructorSymbol> {
    val owner = context.owner
    return buildList {
      for (generated in rules[owner].shapes) {
        if (!generated.declaresConstructors(owner)) continue

        createConstructorsFromShape(
          owner = owner,
          shape = generated.shape,
          key = generated.spec.key,
          generateDelegatedNoArgConstructorCall = owner.classKind == ClassKind.OBJECT,
        ).mapTo(this) { it.symbol }
      }
    }
  }

  override fun generateProperties(callableId: CallableId, context: MemberGenerationContext?): List<FirPropertySymbol> {
    val owner = context?.owner ?: return emptyList()
    return buildList {
      for (generated in rules[owner].shapes) {
        createPropertiesFromShape(
          owner = owner,
          shape = generated.shape,
          name = callableId.callableName,
          key = generated.spec.key,
        ).mapTo(this) { it.symbol }
      }
    }
  }

  override fun generateFunctions(
    callableId: CallableId,
    context: MemberGenerationContext?,
  ): List<FirNamedFunctionSymbol> {
    val owner = context?.owner ?: return generateTopLevelFunctions(callableId)
    val name = callableId.callableName
    val members = rules[owner]

    return buildList {
      members.functions[name].orEmpty().mapTo(this) { function ->
        createMemberFunctionFromTemplate(
          owner = owner,
          instance = function.instance(members.context),
          isOverride = function.isOverride,
        ).symbol
      }

      for (generated in members.shapes) {
        createFunctionsFromShape(
          owner = owner,
          shape = generated.shape,
          name = name,
          key = generated.spec.key,
        ).mapTo(this) { it.symbol }
      }

      members.siblings[name].orEmpty().mapTo(this) { generateSibling(it) }
    }
  }

  private fun generateTopLevelFunctions(callableId: CallableId): List<FirNamedFunctionSymbol> {
    return plugin.functionsById[callableId].orEmpty().map { function ->
      createTopLevelFunctionFromTemplate(
        packageFqName = function.packageFqName,
        instance = function.instance,
        containingFileName = function.fileName,
      ).symbol
    }
  }

  private fun generateSibling(sibling: Sibling): FirNamedFunctionSymbol {
    val spec = sibling.spec
    val context = sibling.context
    val function = createFunctionFromShape(
      owner = context.owner,
      shape = spec.shape.bind(spec.typeArguments(context)),
      member = spec.member,
      key = spec.key,
      name = sibling.name,
      parameters = spec.parameters(context),
    )
    function.siblingOrigin = SiblingOrigin(context.original, spec)
    return function.symbol
  }

  @ExperimentalTopLevelDeclarationsGenerationApi
  override fun getTopLevelCallableIds(): Set<CallableId> {
    return plugin.functionsById.keys
  }

  override fun hasPackage(packageFqName: FqName): Boolean {
    return packageFqName in plugin.topLevelPackages
  }
}
