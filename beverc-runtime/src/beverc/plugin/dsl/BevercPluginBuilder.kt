package beverc.plugin.dsl

import beverc.model.FunctionTemplate
import beverc.model.TemplateInstance
import beverc.plugin.BevercPlugin
import beverc.plugin.selection.ClassInfo
import beverc.plugin.selection.ClassSelector
import beverc.plugin.selection.FunctionSelector
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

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
    memberRules += MembersBuilder().apply(block).build(selector)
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
    functionRules += FunctionsBuilder().apply(block).build(selector)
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
    topLevel += TopLevelFunction(FqName(packageFqName), template.instantiate(name, splices), containingFileName)
  }

  internal fun build() = BevercPlugin(memberRules.toList(), functionRules.toList(), topLevel.toList())
}

internal class TopLevelFunction(val packageFqName: FqName, val instance: TemplateInstance, val fileName: String) {
  val callableId = CallableId(packageFqName, Name.identifier(instance.name))
}
