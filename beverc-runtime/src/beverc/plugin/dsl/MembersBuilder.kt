package beverc.plugin.dsl

import beverc.model.ClassShape
import beverc.model.FunctionTemplate
import beverc.model.TClassKind
import beverc.plugin.BevercShapeKey
import beverc.plugin.dsl.context.BodyContext
import beverc.plugin.dsl.context.IrClassContext
import beverc.plugin.dsl.context.MemberContext
import beverc.plugin.dsl.rule.MemberRule
import beverc.plugin.dsl.spec.BodyReplacementSpec
import beverc.plugin.dsl.spec.ClassSpec
import beverc.plugin.dsl.spec.MemberFunctionSpec
import beverc.plugin.dsl.spec.SupertypeSpec
import beverc.plugin.selection.ClassInfo
import beverc.plugin.selection.ClassSelector
import org.jetbrains.kotlin.GeneratedDeclarationKey
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import kotlin.reflect.KClass

@BevercDsl
public class MembersBuilder internal constructor(private val selector: ClassSelector) {
  private val functions = mutableListOf<MemberFunctionSpec>()
  private val replacements = mutableMapOf<String, MutableList<BodyReplacementSpec>>()
  private val supertypes = mutableListOf<SupertypeSpec>()
  private val classes = mutableListOf<ClassSpec>()
  private val irBlocks = mutableListOf<IrClassContext.() -> Unit>()

  /**
   * Generates [template] as a new member named [name]. FIR evaluates [splices] once per class.
   */
  public fun function(
    template: FunctionTemplate,
    name: String = template.name,
    splices: MemberContext.() -> Map<String, Any?> = { emptyMap() },
  ) {
    template.requireFunctionName(name)
    functions += MemberFunctionSpec(name, isOverride = false) { template.instantiate(name, splices()) }
  }

  /** Generates a member from a template lambda with an explicit [name]. */
  public fun function(name: String, template: FunctionTemplate) {
    function(name) { template }
  }

  /** Creates the template for [name] separately for each class. */
  public fun function(name: String, template: MemberContext.() -> FunctionTemplate) {
    functions += MemberFunctionSpec(name, isOverride = false) { template().instantiate(name) }
  }

  /**
   * Overrides an inherited abstract or open function with a matching [template].
   * A leading `This` parameter is the receiver, as in `implement("toString", template { self: This -> "..." })`.
   */
  public fun implement(name: String, template: FunctionTemplate) {
    implement(name) { template }
  }

  /** [implement] with a template created per class. */
  public fun implement(name: String, template: MemberContext.() -> FunctionTemplate) {
    functions += MemberFunctionSpec(name, isOverride = true) { template().instantiate(name) }
  }

  /**
   * Replaces the bodies of all user-declared overloads of [name] with [template].
   * This also turns `external` functions into regular functions.
   */
  public fun replaceBody(name: String, template: FunctionTemplate) {
    replaceBody(name) { template }
  }

  /** Chooses a template per overload. Return `null` to let the next matching rule try. */
  public fun replaceBody(name: String, template: BodyContext.() -> FunctionTemplate?) {
    replacements.getOrPut(name) { mutableListOf() } += BodyReplacementSpec(template)
  }

  /**
   * Adds the interfaces declared by [shape], binding its type parameters with [typeArguments].
   * A superclass in the shape causes a compilation error on the selected class.
   */
  public fun supertypes(shape: ClassShape, typeArguments: MemberContext.() -> List<ConeKotlinType> = { emptyList() }) {
    supertypes += SupertypeSpec.Shaped(shape, typeArguments)
  }

  /**
   * Adds an interface by name. FIR resolves [fqName] in the target compilation, so the plugin itself need not
   * depend on the interface. Supply one argument per type parameter, for example
   * `supertypes("com.example.Describer") { listOf(ownerType) }`.
   *
   * Identical supertypes are skipped. Unresolved names, non-interfaces, and missing, extra or conflicting
   * type arguments cause a compilation error on the selected class.
   */
  public fun supertypes(fqName: String, typeArguments: MemberContext.() -> List<ConeKotlinType> = { emptyList() }) {
    supertypes += SupertypeSpec.Named(fqName, typeArguments)
  }

  /**
   * Adds an interface through a named [Mirror][beverc.Mirror]. For `@Mirror("com.example.Record")`, the compiler
   * plugin rewrites `supertypes(RecordMirror::class)` to `supertypes("com.example.Record")`.
   *
   * Call this overload directly with a class literal and supply [typeArguments] explicitly.
   * Unnamed mirrors and callable references to this overload are rejected.
   */
  @Suppress("UNUSED_PARAMETER")
  public fun supertypes(mirror: KClass<*>, typeArguments: MemberContext.() -> List<ConeKotlinType> = { emptyList() }) {
    error("supertypes(KClass) is a compiler intrinsic. Apply the beverc compiler plugin to the module that calls it.")
  }

  /**
   * Generates a nested class from [shape] with [key] as its origin and [bodies] supplying the IR implementations.
   * Use [MemberContext.ownerStarProjectedType] in [typeArguments] when the outer class is generic.
   */
  public fun nestedClass(
    name: String,
    shape: ClassShape,
    key: GeneratedDeclarationKey = BevercShapeKey,
    typeArguments: MemberContext.() -> List<ConeKotlinType> = { emptyList() },
    bodies: GeneratedClassBuilder.() -> Unit = {},
  ) {
    val nestedName = Name.identifier(name)
    require(classes.none { it is ClassSpec.Nested && it.name == nestedName }) {
      "Nested class '$name' is generated twice"
    }
    val builder = GeneratedClassBuilder(shape, key, typeArguments).apply(bodies)
    classes += ClassSpec.Nested(nestedName, builder)
  }

  /**
   * Adds [shape]'s members to the companion. If no companion exists, also generate its supertypes and constructors.
   */
  public fun companion(
    shape: ClassShape,
    key: GeneratedDeclarationKey = BevercShapeKey,
    typeArguments: MemberContext.() -> List<ConeKotlinType> = { emptyList() },
    bodies: GeneratedClassBuilder.() -> Unit = {},
  ) {
    require(shape.kind != TClassKind.INTERFACE) {
      "Shape '${shape.name}' is an interface and cannot describe a companion object"
    }
    val builder = GeneratedClassBuilder(shape, key, typeArguments).apply(bodies)
    classes += ClassSpec.Companion(builder)
  }

  /**
   * Generates one class per selected class in [packageFqName]. Each [name] must be unique.
   * Use [BevercPluginBuilder.classesAnnotatedWith] or [BevercPluginBuilder.classNamed] to select the classes.
   */
  public fun topLevelClass(
    packageFqName: String,
    name: (ClassInfo) -> String,
    shape: ClassShape,
    key: GeneratedDeclarationKey = BevercShapeKey,
    typeArguments: MemberContext.() -> List<ConeKotlinType> = { emptyList() },
    bodies: GeneratedClassBuilder.() -> Unit = {},
  ) {
    require(selector !is ClassSelector.Matching) {
      "topLevelClass needs classesAnnotatedWith or classNamed: " +
        "FIR lists top-level classes before it can match classes by structure"
    }
    val builder = GeneratedClassBuilder(shape, key, typeArguments).apply(bodies)
    classes += ClassSpec.TopLevel(FqName(packageFqName), name, builder)
  }

  /** Runs [block] for each selected class after beverc has filled the generated bodies in IR. */
  public fun ir(block: IrClassContext.() -> Unit) {
    irBlocks += block
  }

  internal fun build() = MemberRule(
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
