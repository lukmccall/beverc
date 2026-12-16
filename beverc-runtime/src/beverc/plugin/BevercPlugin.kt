package beverc.plugin

import beverc.plugin.dsl.BevercPluginBuilder
import beverc.plugin.dsl.rule.FunctionRule
import beverc.plugin.dsl.rule.MemberRule
import beverc.plugin.dsl.spec.TopLevelFunctionSpec
import beverc.plugin.fir.BevercFirExtensionRegistrar
import beverc.plugin.ir.BevercIrGenerationExtension
import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.fir.extensions.FirExtensionRegistrarAdapter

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
public fun bevercPlugin(block: BevercPluginBuilder.() -> Unit): BevercPlugin {
  return BevercPluginBuilder()
    .apply(block)
    .build()
}

public class BevercPlugin internal constructor(
  internal val memberRules: List<MemberRule>,
  internal val functionRules: List<FunctionRule>,
  topLevelFunctions: List<TopLevelFunctionSpec>,
) {
  internal val functionsById = topLevelFunctions.groupBy { it.callableId }
  internal val topLevelClassRules = memberRules.filter { it.topLevelClasses.isNotEmpty() }
  internal val topLevelPackages = buildSet {
    topLevelFunctions.mapTo(this) { it.packageFqName }
    for (rule in topLevelClassRules){
      rule
        .topLevelClasses
        .mapTo(this) { it.packageFqName }
    }
  }

  internal val declarationRules = memberRules.filter { it.functions.isNotEmpty() || it.classes.isNotEmpty() }
  internal val irClassRules = memberRules.filter { it.classes.isNotEmpty() || it.irBlocks.isNotEmpty() }
  internal val supertypeRules = memberRules.filter { it.supertypes.isNotEmpty() }
  internal val siblingRules = functionRules.filter { it.siblings.isNotEmpty() }
  internal val replacedMemberNames = memberRules.flatMapTo(mutableSetOf()) { it.replacements.keys }

  /** Registers FIR (signatures) and IR (bodies) extensions implementing this plugin. */
  public fun registerExtensions(storage: CompilerPluginRegistrar.ExtensionStorage) {
    with(storage) {
      FirExtensionRegistrarAdapter.registerExtension(BevercFirExtensionRegistrar(this@BevercPlugin))
      IrGenerationExtension.registerExtension(BevercIrGenerationExtension(this@BevercPlugin))
    }
  }
}
