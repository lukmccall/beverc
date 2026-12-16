package beverc.plugin.ir

import beverc.ir.IrDeclarations
import beverc.ir.IrTemplates
import beverc.plugin.BevercPlugin
import beverc.plugin.dsl.ClassSpec
import beverc.plugin.dsl.ClassTarget
import beverc.plugin.dsl.IrClassContext
import beverc.plugin.dsl.MemberRule
import beverc.plugin.isGeneratedWith
import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.util.classId
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.name.ClassId

/**
 * Generates bodies for declarations created from shapes and templates, applies `replaceBody` rules,
 * then runs the plugin's `ir { }` blocks.
 *
 * [BevercPlugin.registerExtensions] registers this extension automatically. Custom FIR extensions can
 * register it without a plugin to fill functions marked with [beverc.plugin.BevercTemplateKey].
 */
public class BevercIrGenerationExtension(private val plugin: BevercPlugin? = null) : IrGenerationExtension {
  override fun generate(moduleFragment: IrModuleFragment, pluginContext: IrPluginContext) {
    val selectedClasses = selectClasses(moduleFragment)
    val topLevelClasses = if (plugin?.topLevelClassRules.isNullOrEmpty()) emptyMap() else topLevelClassesOf(moduleFragment)
    for ((rule, owner) in selectedClasses) {
      if (rule.classes.isNotEmpty()) IrClassContext(owner, pluginContext).fillClasses(rule.classes, topLevelClasses)
    }

    moduleFragment.acceptChildrenVoid(FunctionBodyGenerator(plugin, pluginContext))

    for ((rule, owner) in selectedClasses) {
      if (rule.irBlocks.isEmpty()) continue
      val context = IrClassContext(owner, pluginContext)
      rule.irBlocks.forEach { it(context) }
    }
  }

  /** The user's classes selected by a rule with IR work, collected before anything is changed. */
  private fun selectClasses(moduleFragment: IrModuleFragment): List<Pair<MemberRule, IrClass>> {
    val rules = plugin?.irClassRules.orEmpty()
    if (rules.isEmpty()) return emptyList()
    val selected = mutableListOf<Pair<MemberRule, IrClass>>()
    moduleFragment.acceptChildrenVoid(object : IrVisitorVoid() {
      override fun visitElement(element: IrElement) {
        element.acceptChildrenVoid(this)
      }

      override fun visitClass(declaration: IrClass) {
        if (declaration.origin !is IrDeclarationOrigin.GeneratedByPlugin) {
          for (rule in rules) {
            if (rule.selector.matches(declaration)) selected += rule to declaration
          }
        }
        super.visitClass(declaration)
      }
    })
    return selected
  }

  private fun topLevelClassesOf(moduleFragment: IrModuleFragment): Map<ClassId, IrClass> = buildMap {
    for (file in moduleFragment.files) {
      for (declaration in file.declarations) {
        if (declaration is IrClass) declaration.classId?.let { put(it, declaration) }
      }
    }
  }

  private fun IrClassContext.fillClasses(specs: List<ClassSpec>, topLevel: Map<ClassId, IrClass>) {
    for (spec in specs) {
      val generated = when (val target = spec.target) {
        is ClassTarget.Nested -> owner.declarations.asSequence().filterIsInstance<IrClass>()
          .firstOrNull { it.name == target.name && it.isGeneratedWith(spec.key) }
        ClassTarget.Companion -> companion
        is ClassTarget.TopLevel -> topLevel[target.classId(classInfo)]
      } ?: continue // FIR may have failed to resolve the class.
      fillMembers(generated, spec)
    }
  }

  private fun IrClassContext.fillMembers(generated: IrClass, spec: ClassSpec) {
    val bodies = spec.bodies
    for (declaration in generated.declarations.toList()) {
      if (!declaration.isGeneratedWith(spec.key)) continue
      when (declaration) {
        is IrConstructor -> if (declaration.body == null) {
          IrTemplates.constructorBody(declaration, bodies.constructor?.invoke(this), pluginContext)
        }
        is IrProperty -> bodies.properties[declaration.name.asString()]?.let { template ->
          IrDeclarations.initializeProperty(declaration, template(), pluginContext)
        }
        is IrSimpleFunction -> bodies.functions[declaration.name.asString()]?.let { template ->
          IrTemplates.replaceBody(declaration, template(), pluginContext)
        }
        else -> {}
      }
    }
  }
}
