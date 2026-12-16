package beverc.plugin

import beverc.ir.BevercTemplateException
import beverc.ir.IrDeclarations
import beverc.ir.IrTemplates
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
 * IR part of beverc:
 *  - fills bodies of all functions generated from templates (i.e. with a [BevercTemplateKey] origin);
 *  - fills bodies of declarations [plugin] generated from shapes, and runs its `ir { }` blocks;
 *  - replaces bodies of existing functions matched by [plugin]'s `replaceBody` rules.
 *
 * Registered automatically by [BevercPlugin.registerExtensions]; register it yourself (without a plugin) if you
 * use `createMemberFunctionFromTemplate` / `createTopLevelFunctionFromTemplate` from your own FIR extensions.
 */
public class BevercIrGenerationExtension(private val plugin: BevercPlugin? = null) : IrGenerationExtension {
  override fun generate(moduleFragment: IrModuleFragment, pluginContext: IrPluginContext) {
    val selectedClasses = selectClasses(moduleFragment)
    val topLevelClasses = if (plugin?.hasTopLevelClasses == true) topLevelClassesOf(moduleFragment) else emptyMap()
    for ((rule, owner) in selectedClasses) fillGeneratedClasses(rule, owner, topLevelClasses, pluginContext)

    moduleFragment.acceptChildrenVoid(object : IrVisitorVoid() {
      override fun visitElement(element: IrElement) {
        element.acceptChildrenVoid(this)
      }

      override fun visitSimpleFunction(declaration: IrSimpleFunction) {
        when (val origin = declaration.origin) {
          is IrDeclarationOrigin.GeneratedByPlugin if declaration.body == null -> {
            val key = origin.pluginKey
            if (key is BevercTemplateKey) {
              fillTemplate(declaration, key, pluginContext)
            } else if (plugin != null && plugin.siblingRules.isNotEmpty()) {
              fillSibling(declaration, pluginContext)
            }
          }
          IrDeclarationOrigin.DEFINED if plugin != null && (declaration.body != null || declaration.isExternal) ->
            replaceBodyIfRequested(plugin, declaration, pluginContext)
        }
        super.visitSimpleFunction(declaration)
      }
    })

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

  private fun fillGeneratedClasses(
    rule: MemberRule,
    owner: IrClass,
    topLevel: Map<ClassId, IrClass>,
    pluginContext: IrPluginContext,
  ) {
    if (rule.classes.isEmpty()) return
    val context = IrClassContext(owner, pluginContext)
    for (spec in rule.classes) {
      val generated = when (spec) {
        is ClassSpec.Nested -> owner.declarations.filterIsInstance<IrClass>()
          .firstOrNull { it.name == spec.name && it.isGeneratedWith(spec.key) }
        is ClassSpec.Companion -> context.companion
        is ClassSpec.TopLevel -> topLevel[spec.classId(context.classInfo)]
      } ?: continue // FIR did not generate it (e.g. the class failed to resolve)
      for (declaration in generated.declarations.toList()) {
        if (!declaration.isGeneratedWith(spec.key)) continue
        when (declaration) {
          is IrConstructor -> if (declaration.body == null) {
            IrTemplates.constructorBody(declaration, spec.bodies.constructor?.invoke(context), pluginContext)
          }
          is IrProperty -> spec.bodies.properties[declaration.name.asString()]?.let { template ->
            IrDeclarations.initializeProperty(declaration, template(context), pluginContext)
          }
          is IrSimpleFunction -> spec.bodies.functions[declaration.name.asString()]?.let { template ->
            IrTemplates.replaceBody(declaration, template(context), pluginContext)
          }
          else -> {}
        }
      }
    }
  }

  private fun fillTemplate(function: IrSimpleFunction, key: BevercTemplateKey, pluginContext: IrPluginContext) {
    if (key.isOverride && function.overriddenSymbols.isEmpty()) {
      throw BevercTemplateException(
        "beverc: implemented function '${function.name}' does not override anything in " +
          "${(function.parent as? IrClass)?.name}; check its name and signature"
      )
    }
    // Generated members have no source. Report failures on the class they were generated into.
    IrTemplates.reportingFailures(function, pluginContext) {
      IrTemplates.generateBody(function, key.instance, pluginContext)
    }
  }

  private fun fillSibling(function: IrSimpleFunction, pluginContext: IrPluginContext) {
    val origin = function.siblingOrigin ?: return
    val body = origin.spec.body ?: return
    if (!function.isGeneratedWith(origin.spec.key)) return
    val template = BodyContext(function, pluginContext).body() ?: return
    IrTemplates.replaceBody(function, template, pluginContext)
  }

  private fun replaceBodyIfRequested(plugin: BevercPlugin, function: IrSimpleFunction, pluginContext: IrPluginContext) {
    val ownerClass = function.parent as? IrClass
    val name = function.name.asString()
    // Function rules take precedence. A rule returning null lets the next matching rule supply the body.
    val replacements = buildList {
      for (rule in plugin.functionRules) {
        if (rule.selector.matches(function)) addAll(rule.replacements)
      }
      if (ownerClass != null && name in plugin.replacedMemberNames) {
        for (rule in plugin.memberRules) {
          if (rule.selector.matches(ownerClass)) rule.replacements.filterTo(this) { it.name == name }
        }
      }
    }
    if (replacements.isEmpty()) return
    val context = BodyContext(function, pluginContext)
    val template = replacements.firstNotNullOfOrNull { it.template(context) } ?: return
    IrTemplates.replaceBody(function, template, pluginContext)
  }
}
