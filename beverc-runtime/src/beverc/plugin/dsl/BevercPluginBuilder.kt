package beverc.plugin.dsl

import beverc.model.FunctionTemplate
import beverc.plugin.BevercPlugin
import beverc.plugin.dsl.rule.FunctionRule
import beverc.plugin.dsl.rule.MemberRule
import beverc.plugin.dsl.spec.TopLevelFunctionSpec
import beverc.plugin.selection.ClassInfo
import beverc.plugin.selection.ClassSelector
import beverc.plugin.selection.FunctionSelector
import org.jetbrains.kotlin.name.FqName

@DslMarker
public annotation class BevercDsl

@BevercDsl
public class BevercPluginBuilder internal constructor() {
  private val memberRules = mutableListOf<MemberRule>()
  private val functionRules = mutableListOf<FunctionRule>()
  private val topLevelFunctions = mutableListOf<TopLevelFunctionSpec>()

  /**
   * Selects classes annotated with [annotationFqName]. Both FIR and IR apply [where],
   * for example `where = { it.isClass && !it.isGeneric }`.
   */
  public fun classesAnnotatedWith(
    annotationFqName: String,
    where: (ClassInfo) -> Boolean = { true },
    block: MembersBuilder.() -> Unit,
  ) {
    members(ClassSelector.Annotated(FqName(annotationFqName), where), block)
  }

  /** Selects a class by its fully qualified name, such as `"com.example.X"`. */
  public fun classNamed(fqName: String, block: MembersBuilder.() -> Unit) {
    members(ClassSelector.Named(fqName), block)
  }

  /** Selects source classes by their [ClassInfo], for example `classesMatching({ it.hasProperty("id") }) { ... }`. */
  public fun classesMatching(predicate: (ClassInfo) -> Boolean, block: MembersBuilder.() -> Unit) {
    members(ClassSelector.Matching(predicate), block)
  }

  private fun members(selector: ClassSelector, block: MembersBuilder.() -> Unit) {
    memberRules += MembersBuilder(selector).apply(block).build()
  }

  /** Selects functions annotated with [annotationFqName]. */
  public fun functionsAnnotatedWith(annotationFqName: String, block: FunctionsBuilder.() -> Unit) {
    functions(FunctionSelector.Annotated(FqName(annotationFqName)), block)
  }

  /** Selects all overloads of a top-level or member function by its fully qualified name. */
  public fun functionsNamed(fqName: String, block: FunctionsBuilder.() -> Unit) {
    functions(FunctionSelector.Named(fqName), block)
  }

  private fun functions(selector: FunctionSelector, block: FunctionsBuilder.() -> Unit) {
    functionRules += FunctionsBuilder(selector).apply(block).build()
  }

  /** Generates a top-level function into [packageFqName]. */
  public fun topLevelFunction(
    packageFqName: String,
    template: FunctionTemplate,
    name: String = template.name,
    splices: Map<String, Any?> = emptyMap(),
    containingFileName: String = "BevercGenerated",
  ) {
    template.requireFunctionName(name)
    val instance = template.instantiate(name, splices)
    topLevelFunctions += TopLevelFunctionSpec(
      packageFqName = FqName(packageFqName),
      instance = instance,
      fileName = containingFileName
    )
  }

  internal fun build(): BevercPlugin {
    return BevercPlugin(memberRules.toList(), functionRules.toList(), topLevelFunctions.toList())
  }
}
