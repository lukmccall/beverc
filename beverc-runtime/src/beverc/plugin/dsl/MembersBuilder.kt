package beverc.plugin.dsl

import beverc.model.ClassShape
import beverc.model.FunctionTemplate
import beverc.model.TClassKind
import beverc.model.TemplateInstance
import beverc.plugin.BevercShapeKey
import beverc.plugin.selection.ClassInfo
import beverc.plugin.selection.ClassSelector
import org.jetbrains.kotlin.GeneratedDeclarationKey
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import kotlin.reflect.KClass

@BevercDsl
public class MembersBuilder internal constructor() {
  private val functions = mutableListOf<MemberFunction>()
  private val replacements = mutableMapOf<String, MutableList<BodyReplacement>>()
  private val supertypes = mutableListOf<SupertypeSpec>()
  private val classes = mutableListOf<ClassSpec>()
  private val irBlocks = mutableListOf<IrClassContext.() -> Unit>()

  /**
   * Generates [template] as a new member function named [name]. Splice values may depend on the owner class:
   * [splices] is evaluated once per class during FIR generation.
   */
  public fun function(
    template: FunctionTemplate,
    name: String = template.name,
    splices: MemberContext.() -> Map<String, Any?> = { emptyMap() },
  ) {
    template.requireFunctionName(name)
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
    replacements.getOrPut(name) { mutableListOf() } += template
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
    val target = ClassTarget.Nested(Name.identifier(name))
    require(classes.none { it.target == target }) { "Nested class '$name' is generated twice" }
    classes += ClassSpec(target, shape, key, typeArguments, bodies)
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
    classes += ClassSpec(ClassTarget.Companion, shape, key, typeArguments, bodies)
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
    val target = ClassTarget.TopLevel(FqName(packageFqName), name)
    classes += ClassSpec(target, shape, key, typeArguments, bodies)
  }

  /**
   * Runs [block] in IR for every selected class, after beverc filled the bodies of what it generated, e.g. to fill
   * them with IR the plugin computes itself.
   */
  public fun ir(block: IrClassContext.() -> Unit) {
    irBlocks += block
  }

  internal fun build(selector: ClassSelector) = MemberRule(
    selector = selector,
    functions = functions.toList(),
    replacements = replacements.mapValues { it.value.toList() },
    supertypes = supertypes.toList(),
    classes = classes.toList(),
    irBlocks = irBlocks.toList(),
  )
}

internal fun FunctionTemplate.requireFunctionName(name: String) {
  require(!isLambda || name != this.name) { "A name is required to generate a function from a template lambda" }
}

internal class MemberRule(
  val selector: ClassSelector,
  val functions: List<MemberFunction>,
  val replacements: Map<String, List<BodyReplacement>>,
  val supertypes: List<SupertypeSpec>,
  val classes: List<ClassSpec>,
  val irBlocks: List<IrClassContext.() -> Unit>,
) {
  val topLevelClasses = classes.mapNotNull { spec ->
    val target = spec.target as? ClassTarget.TopLevel ?: return@mapNotNull null
    target to spec
  }

  init {
    require(selector !is ClassSelector.Matching || topLevelClasses.isEmpty()) {
      "topLevelClass needs classesAnnotatedWith or classNamed: FIR lists top-level classes before it can match classes by structure"
    }
  }
}

internal class MemberFunction(
  val name: String,
  val isOverride: Boolean,
  val instance: MemberContext.() -> TemplateInstance,
)

/** Supertypes added to every selected class: those of a shape, or an existing class named in the target compilation. */
internal sealed class SupertypeSpec(val typeArguments: MemberContext.() -> List<ConeKotlinType>) {
  class Shaped(val shape: ClassShape, typeArguments: MemberContext.() -> List<ConeKotlinType>) :
    SupertypeSpec(typeArguments)

  class Named(val fqName: String, typeArguments: MemberContext.() -> List<ConeKotlinType>) :
    SupertypeSpec(typeArguments)
}
