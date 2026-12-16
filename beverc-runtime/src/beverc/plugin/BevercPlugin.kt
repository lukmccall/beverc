package beverc.plugin

import beverc.fir.ShapeParameter
import beverc.model.ClassShape
import beverc.model.FunctionTemplate
import beverc.model.MemberShape
import beverc.model.TClassKind
import beverc.model.TemplateInstance
import org.jetbrains.kotlin.GeneratedDeclarationKey
import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.extensions.FirExtensionRegistrarAdapter
import org.jetbrains.kotlin.fir.extensions.predicate.LookupPredicate
import org.jetbrains.kotlin.fir.extensions.predicateBasedProvider
import org.jetbrains.kotlin.fir.scopes.impl.toConeType
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.ConeStarProjection
import org.jetbrains.kotlin.fir.types.constructType
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.util.classId
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import kotlin.reflect.KClass

/**
 * Declarative description of a compiler plugin whose generated code comes from templates.
 *
 * ```
 * val plugin = bevercPlugin {
 *     classesAnnotatedWith("my.Greeter") {
 *         function(template(This::greet)) { mapOf("className" to className) }  // new member
 *         implement("toString") {                                              // override an inherited member
 *             val name = className
 *             template { self: This -> "$name@${self.hashCode()}" }
 *         }
 *         replaceBody("compute", template { x: Int -> x * 2 })                 // redefine an existing member
 *         nestedClass("Helper", helperShape) { function("help", template { -> "..." }) }  // declarations from shapes
 *     }
 *     functionsAnnotatedWith("my.Stub") {                                      // redefine annotated functions
 *         replaceBody(template { a: Int, b: Int -> a + b })
 *     }
 *     topLevelFunction("my.generated", template(::fizzBuzz))                  // new top-level function
 * }
 * ```
 * Register it from your `CompilerPluginRegistrar` with [BevercPlugin.registerExtensions].
 */
public fun bevercPlugin(block: BevercPluginBuilder.() -> Unit): BevercPlugin =
  BevercPluginBuilder().apply(block).build()

@DslMarker
public annotation class BevercDsl

@BevercDsl
public class BevercPluginBuilder internal constructor() {
  private val memberRules = mutableListOf<MemberRule>()
  private val functionRules = mutableListOf<FunctionRule>()
  private val topLevel = mutableListOf<TopLevelFunction>()

  /**
   * Generates / implements / redefines members of every class annotated with [annotationFqName] for which [where]
   * holds (e.g. `where = { it.isClass && !it.isGeneric }`; it is checked in FIR and in IR alike).
   */
  public fun classesAnnotatedWith(
    annotationFqName: String,
    where: (ClassInfo) -> Boolean = { true },
    block: MembersBuilder.() -> Unit,
  ) {
    members(ClassSelector.Annotated(FqName(annotationFqName), where), block)
  }

  /** Generates / implements / redefines members of the class [fqName] (e.g. `"com.example.X"`). */
  public fun classNamed(fqName: String, block: MembersBuilder.() -> Unit) {
    members(ClassSelector.Named(fqName), block)
  }

  /**
   * Generates / implements / redefines members of every source class for which [predicate] holds, e.g.
   * `classesMatching({ it.hasProperty("id") }) { ... }`. See [ClassInfo] for what can be queried.
   */
  public fun classesMatching(predicate: (ClassInfo) -> Boolean, block: MembersBuilder.() -> Unit) {
    members(ClassSelector.Matching(predicate), block)
  }

  private fun members(selector: ClassSelector, block: MembersBuilder.() -> Unit) {
    val builder = MembersBuilder().apply(block)
    require(selector !is ClassSelector.Matching || builder.classes.none { it is ClassSpec.TopLevel }) {
      "topLevelClass needs classesAnnotatedWith or classNamed: FIR lists top-level classes before it can match classes by structure"
    }
    memberRules += MemberRule(
      selector = selector,
      functions = builder.functions.toList(),
      replacements = builder.replacements.toList(),
      supertypes = builder.supertypes.toList(),
      classes = builder.classes.toList(),
      irBlocks = builder.irBlocks.toList(),
    )
  }

  /** Redefines (replaces the body of) every function annotated with [annotationFqName]. */
  public fun functionsAnnotatedWith(annotationFqName: String, block: FunctionsBuilder.() -> Unit) {
    functions(FunctionSelector.Annotated(FqName(annotationFqName)), block)
  }

  /** Redefines the function(s) with the fully qualified name [fqName]: `"com.example.compute"` or `"com.example.X.compute"`. */
  public fun functionsNamed(fqName: String, block: FunctionsBuilder.() -> Unit) {
    functions(FunctionSelector.Named(fqName), block)
  }

  private fun functions(selector: FunctionSelector, block: FunctionsBuilder.() -> Unit) {
    val builder = FunctionsBuilder().apply(block)
    functionRules += FunctionRule(selector, builder.replacements.toList(), builder.siblings.toList())
  }

  /** Generates a top-level function into [packageFqName]. */
  public fun topLevelFunction(
    packageFqName: String,
    template: FunctionTemplate,
    name: String = template.name,
    splices: Map<String, Any?> = emptyMap(),
    containingFileName: String = "BevercGenerated",
  ) {
    requireName(template, name)
    topLevel += TopLevelFunction(FqName(packageFqName), template.instantiate(name, splices), containingFileName)
  }

  internal fun build() = BevercPlugin(memberRules.toList(), functionRules.toList(), topLevel.toList())
}

@BevercDsl
public class MembersBuilder internal constructor() {
  internal val functions = mutableListOf<MemberFunction>()
  internal val replacements = mutableListOf<Replacement>()
  internal val supertypes = mutableListOf<SupertypeSpec>()
  internal val classes = mutableListOf<ClassSpec>()
  internal val irBlocks = mutableListOf<IrClassContext.() -> Unit>()

  /**
   * Generates [template] as a new member function named [name]. Splice values may depend on the owner class:
   * [splices] is evaluated once per class during FIR generation.
   */
  public fun function(
    template: FunctionTemplate,
    name: String = template.name,
    splices: MemberContext.() -> Map<String, Any?> = { emptyMap() },
  ) {
    requireName(template, name)
    functions += MemberFunction(name, isOverride = false) { template.instantiate(name, splices()) }
  }

  /** Generates [template] (typically a lambda) as a new member function named [name]. */
  public fun function(name: String, template: FunctionTemplate) {
    function(name) { template }
  }

  /** Generates a new member function named [name] from a template created per class (e.g. a lambda capturing values). */
  public fun function(name: String, template: MemberContext.() -> FunctionTemplate) {
    functions += MemberFunction(name, isOverride = false) { template().instantiate(name) }
  }

  /**
   * Implements (overrides) the member [name] inherited by the class: an abstract interface function, or an open
   * one such as `toString`. The template signature must match the overridden function; with a lambda, a
   * leading `self: This` parameter is the receiver: `implement("toString", template { self: This -> "..." })`.
   */
  public fun implement(name: String, template: FunctionTemplate) {
    implement(name) { template }
  }

  /** [implement] with a template created per class. */
  public fun implement(name: String, template: MemberContext.() -> FunctionTemplate) {
    functions += MemberFunction(name, isOverride = true) { template().instantiate(name) }
  }

  /**
   * Redefines the existing, user-written member function(s) named [name]: their body is replaced by [template].
   * `external` functions get a body (and stop being `external`).
   */
  public fun replaceBody(name: String, template: FunctionTemplate) {
    replaceBody(name) { template }
  }

  /** [replaceBody] with a template chosen per function; return `null` to keep a function unchanged. */
  public fun replaceBody(name: String, template: BodyContext.() -> FunctionTemplate?) {
    replacements += Replacement(name, template)
  }

  /**
   * Adds the supertypes of [shape] to the class (those it doesn't have already). [typeArguments] bind the shape's
   * type parameters; [MemberContext.ownerType] is the class itself. Only interfaces can be added: a class among them
   * is a compilation error reported on the selected class, as for the [String] overload.
   */
  public fun supertypes(shape: ClassShape, typeArguments: MemberContext.() -> List<ConeKotlinType> = { emptyList() }) {
    supertypes += SupertypeSpec.Shaped(shape, typeArguments)
  }

  /**
   * Adds the existing interface [fqName] as a supertype, without a wrapper shape. The class is resolved in the target
   * compilation, so it can be one the plugin module cannot see; a [Mirror][beverc.Mirror]'s fully qualified name
   * works too. [typeArguments] are its type arguments, one per type parameter, e.g.
   * `supertypes("com.example.Describer") { listOf(ownerType) }`.
   *
   * Nothing is added when the class already has the same supertype. These are compilation errors reported on the
   * selected class: [fqName] cannot be resolved or is not an interface, the number of type arguments is wrong, or the
   * class already has [fqName] (declared or added by another rule) with other type arguments. Use the [ClassShape]
   * overload to add members or to bind type parameters of a shape at once.
   */
  public fun supertypes(fqName: String, typeArguments: MemberContext.() -> List<ConeKotlinType> = { emptyList() }) {
    supertypes += SupertypeSpec.Named(fqName, typeArguments)
  }

  /**
   * [supertypes] for the class a named [Mirror][beverc.Mirror] stands for: `supertypes(RecordMirror::class)` with
   * `@Mirror("com.example.Record") interface RecordMirror`. The beverc compiler plugin rewrites the call, while the
   * plugin module compiles, into `supertypes("com.example.Record")`, so the name is written once and renames follow.
   *
   * [mirror] must be a class literal of a mirror with a name; an unnamed mirror stands for the class it is applied
   * to and is rejected. Type arguments of the mirror are not used: pass them as [typeArguments]. Only direct calls
   * are rewritten, so a callable reference to this overload is a compilation error.
   */
  @Suppress("UNUSED_PARAMETER")
  public fun supertypes(mirror: KClass<*>, typeArguments: MemberContext.() -> List<ConeKotlinType> = { emptyList() }) {
    throw IllegalStateException(
      "supertypes(KClass) is a compiler intrinsic. Apply the beverc compiler plugin to the module that calls it."
    )
  }

  /**
   * Generates the nested class [name] from [shape]: its kind, visibility, supertypes, constructors and members.
   * [bodies] fills them in IR; [key] is the origin of every generated declaration. [typeArguments] bind the shape's
   * type parameters, e.g. to [MemberContext.ownerStarProjectedType] (the class's own type parameters are not in scope).
   */
  public fun nestedClass(
    name: String,
    shape: ClassShape,
    key: GeneratedDeclarationKey = BevercShapeKey,
    typeArguments: MemberContext.() -> List<ConeKotlinType> = { emptyList() },
    bodies: GeneratedClassBuilder.() -> Unit = {},
  ) {
    val nestedName = Name.identifier(name)
    require(classes.none { it is ClassSpec.Nested && it.name == nestedName }) { "Nested class '$name' is generated twice" }
    classes += ClassSpec.Nested(nestedName, shape, key, typeArguments, GeneratedClassBuilder(shape).apply(bodies).build())
  }

  /**
   * Gives the class a companion with the members of [shape]. When the class has no companion, one is generated with
   * the shape's supertypes and constructors; a companion the user wrote only gets the members.
   */
  public fun companion(
    shape: ClassShape,
    key: GeneratedDeclarationKey = BevercShapeKey,
    typeArguments: MemberContext.() -> List<ConeKotlinType> = { emptyList() },
    bodies: GeneratedClassBuilder.() -> Unit = {},
  ) {
    require(shape.kind != TClassKind.INTERFACE) { "Shape '${shape.name}' is an interface and cannot describe a companion object" }
    classes += ClassSpec.Companion(shape, key, typeArguments, GeneratedClassBuilder(shape).apply(bodies).build())
  }

  /**
   * Generates a top-level class into [packageFqName] for every selected class, named by [name] (which must give a
   * distinct name per class).
   */
  public fun topLevelClass(
    packageFqName: String,
    name: (ClassInfo) -> String,
    shape: ClassShape,
    key: GeneratedDeclarationKey = BevercShapeKey,
    typeArguments: MemberContext.() -> List<ConeKotlinType> = { emptyList() },
    bodies: GeneratedClassBuilder.() -> Unit = {},
  ) {
    classes += ClassSpec.TopLevel(FqName(packageFqName), name, shape, key, typeArguments, GeneratedClassBuilder(shape).apply(bodies).build())
  }

  /**
   * Runs [block] in IR for every selected class, after beverc filled the bodies of what it generated, e.g. to fill
   * them with IR the plugin computes itself.
   */
  public fun ir(block: IrClassContext.() -> Unit) {
    irBlocks += block
  }
}

private fun requireName(template: FunctionTemplate, name: String) {
  require(!template.isLambda || name != template.name) { "A name is required to generate a function from a template lambda" }
}

@BevercDsl
public class FunctionsBuilder internal constructor() {
  internal val replacements = mutableListOf<Replacement>()
  internal val siblings = mutableListOf<SiblingSpec>()

  /** Replaces the bodies of the matching functions with [template]. */
  public fun replaceBody(template: FunctionTemplate) {
    replaceBody { template }
  }

  /** Replaces bodies with a template chosen per function; return `null` to keep a function unchanged. */
  public fun replaceBody(template: BodyContext.() -> FunctionTemplate?) {
    replacements += Replacement(name = null, template)
  }

  /**
   * Generates a member next to every matching member function, from the function [member] of [shape]: named [name]
   * (by default the original's, i.e. an overload), with [parameters] where the shape declares
   * `vararg ...: ParameterSplice`. [body] fills it in IR (an `external` shape function needs none).
   *
   * In IR, [BodyContext.generatedSibling] finds the sibling of a function, and [BodyContext.generatedFrom] the
   * function of a sibling: exactly, not by name.
   */
  public fun sibling(
    shape: ClassShape,
    member: String,
    key: GeneratedDeclarationKey = BevercShapeKey,
    typeArguments: SiblingContext.() -> List<ConeKotlinType> = { emptyList() },
    parameters: SiblingContext.() -> List<ShapeParameter> = { emptyList() },
    name: SiblingContext.() -> Name = { original.name },
    body: (BodyContext.() -> FunctionTemplate?)? = null,
  ) {
    require(shape.membersNamed(member).count { it is MemberShape.Function } == 1) {
      "Shape '${shape.name}' declares no single function '$member'"
    }
    siblings += SiblingSpec(shape, member, key, typeArguments, parameters, name, body)
  }
}

/** Information about the class a member is being generated into (FIR phase). */
public class MemberContext internal constructor(public val session: FirSession, public val owner: FirClassSymbol<*>) {
  public val classId: ClassId get() = owner.classId
  public val className: String get() = owner.classId.shortClassName.asString()

  /**
   * The type of the owner class with its own type parameters as arguments (`Box<T>`). Only valid where those are in
   * scope: in its supertypes and members. Use [ownerStarProjectedType] in nested, companion and top-level classes.
   */
  public val ownerType: ConeKotlinType
    get() = owner.constructType(owner.typeParameterSymbols.map { it.toConeType() }.toTypedArray(), isMarkedNullable = false)

  /** The type of the owner class with star projections (`Box<*>`); the same as [ownerType] for a non-generic class. */
  public val ownerStarProjectedType: ConeKotlinType
    get() = owner.constructType(owner.typeParameterSymbols.map { ConeStarProjection }.toTypedArray(), isMarkedNullable = false)

  /** The owner class: its name and declared members. */
  public val classInfo: ClassInfo by lazy { owner.toClassInfo() }

  /** Looks up any class of the compilation (sources or libraries) by fully qualified name. */
  public fun findClass(fqName: String): ClassInfo? = session.findClassInfo(fqName)
}

/** Information about a function whose body is being replaced (IR phase). */
public class BodyContext internal constructor(public val function: IrSimpleFunction, public val pluginContext: IrPluginContext) {
  public val functionName: String get() = function.name.asString()
  public val className: String? get() = (function.parent as? IrClass)?.name?.asString()
  public val fqName: String get() = function.kotlinFqName.asString()

  /** The class declaring the function, if it is a member. */
  public val classInfo: ClassInfo? by lazy { (function.parent as? IrClass)?.toClassInfo() }

  /** Looks up any class of the compilation (sources or libraries) by fully qualified name. */
  public fun findClass(fqName: String): ClassInfo? = pluginContext.findClassInfo(fqName)

  /**
   * The member a `sibling(...)` rule generated for [function] (with [key], if given), or `null`. Pass it to a
   * template as `functionRef(...)` to call exactly that function.
   */
  public fun generatedSibling(key: GeneratedDeclarationKey? = null): IrSimpleFunction? {
    val owner = function.parent as? IrClass ?: return null
    val original = function.firSymbol ?: return null
    return owner.declarations.firstOrNull { declaration ->
      declaration is IrSimpleFunction && declaration.origin is IrDeclarationOrigin.GeneratedByPlugin &&
        (key == null || declaration.isGeneratedWith(key)) && declaration.siblingOrigin?.original == original
    } as IrSimpleFunction?
  }

  /** When [function] is a generated sibling: the function it was generated for. */
  public val generatedFrom: IrSimpleFunction? by lazy {
    val original = function.siblingOrigin?.original ?: return@lazy null
    (function.parent as? IrClass)?.declarations?.firstOrNull { it is IrSimpleFunction && it.firSymbol == original } as IrSimpleFunction?
  }
}

internal sealed class ClassSelector {
  class Annotated(val annotation: FqName, val where: (ClassInfo) -> Boolean) : ClassSelector() {
    val predicate = LookupPredicate.create { annotated(annotation) }
  }

  class Named(val fqName: String) : ClassSelector()

  class Matching(val predicate: (ClassInfo) -> Boolean) : ClassSelector()

  fun matches(session: FirSession, owner: FirClassSymbol<*>): Boolean = when (this) {
    is Annotated -> session.predicateBasedProvider.matches(predicate, owner) && where(owner.toClassInfo())
    is Named -> owner.classId.asSingleFqName().asString() == fqName || owner.classId.asString() == fqName
    is Matching -> predicate(owner.toClassInfo())
  }

  fun matches(irClass: IrClass): Boolean = when (this) {
    // Local classes have no ClassInfo, so `where` cannot exclude them.
    is Annotated -> irClass.hasAnnotation(annotation) && (irClass.classId == null || where(irClass.toClassInfo()))
    is Named -> irClass.kotlinFqName.asString() == fqName || irClass.classId?.asString() == fqName
    is Matching -> irClass.classId != null && predicate(irClass.toClassInfo())
  }
}

internal sealed class FunctionSelector {
  class Annotated(val annotation: FqName) : FunctionSelector() {
    val predicate = LookupPredicate.create { annotated(annotation) }
  }

  class Named(val fqName: String) : FunctionSelector()

  fun matches(function: IrSimpleFunction): Boolean = when (this) {
    is Annotated -> function.hasAnnotation(annotation)
    is Named -> function.kotlinFqName.asString() == fqName
  }

  fun matches(session: FirSession, function: FirNamedFunctionSymbol): Boolean = when (this) {
    is Annotated -> session.predicateBasedProvider.matches(predicate, function)
    is Named -> function.callableId.asSingleFqName().asString() == fqName
  }
}

internal class MemberRule(
  val selector: ClassSelector,
  val functions: List<MemberFunction>,
  val replacements: List<Replacement>,
  val supertypes: List<SupertypeSpec>,
  val classes: List<ClassSpec>,
  val irBlocks: List<IrClassContext.() -> Unit>,
)

internal class FunctionRule(val selector: FunctionSelector, val replacements: List<Replacement>, val siblings: List<SiblingSpec>)

internal class MemberFunction(
  val name: String,
  val isOverride: Boolean,
  val instance: MemberContext.() -> TemplateInstance,
)

internal class Replacement(val name: String?, val template: BodyContext.() -> FunctionTemplate?)

internal class TopLevelFunction(val packageFqName: FqName, val instance: TemplateInstance, val fileName: String) {
  val callableId = CallableId(packageFqName, Name.identifier(instance.name))
}

public class BevercPlugin internal constructor(
  internal val memberRules: List<MemberRule>,
  internal val functionRules: List<FunctionRule>,
  topLevelFunctions: List<TopLevelFunction>,
) {
  internal val topLevelPackages: Set<FqName> = topLevelFunctions.mapTo(HashSet()) { it.packageFqName } +
    memberRules.flatMap { rule -> rule.classes.filterIsInstance<ClassSpec.TopLevel>().map { it.packageFqName } }
  internal val functionsById = topLevelFunctions.groupBy { it.callableId }

  /** Names of the members `replaceBody` rules redefine, to skip every other function quickly. */
  internal val replacedMemberNames: Set<String> =
    memberRules.flatMap { it.replacements }.mapNotNullTo(mutableSetOf()) { it.name }

  internal val irClassRules = memberRules.filter { it.classes.isNotEmpty() || it.irBlocks.isNotEmpty() }
  internal val supertypeRules = memberRules.filter { it.supertypes.isNotEmpty() }
  internal val siblingRules = functionRules.filter { it.siblings.isNotEmpty() }
  internal val hasTopLevelClasses: Boolean = memberRules.any { rule -> rule.classes.any { it is ClassSpec.TopLevel } }

  /** Registers FIR (signatures) and IR (bodies) extensions implementing this plugin. */
  public fun registerExtensions(storage: CompilerPluginRegistrar.ExtensionStorage) {
    with(storage) {
      FirExtensionRegistrarAdapter.registerExtension(BevercFirExtensionRegistrar(this@BevercPlugin))
      IrGenerationExtension.registerExtension(BevercIrGenerationExtension(this@BevercPlugin))
    }
  }
}

/** Marks declarations generated from templates; carries everything the IR phase needs to build the body. */
public class BevercTemplateKey(
  public val instance: TemplateInstance,
  public val isOverride: Boolean = false,
) : GeneratedDeclarationKey() {
  override fun toString(): String = "Beverc(${instance.name})"
}
