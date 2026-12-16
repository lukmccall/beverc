package beverc.plugin.ir

import beverc.ir.BevercTemplateException
import beverc.ir.IrTemplates
import beverc.plugin.BevercPlugin
import beverc.plugin.BevercTemplateKey
import beverc.plugin.dsl.context.BodyContext
import beverc.plugin.dsl.spec.BodyReplacementSpec
import beverc.plugin.isGeneratedWith
import beverc.plugin.siblingOrigin
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid

internal class FunctionBodyGenerator(
  private val plugin: BevercPlugin?,
  private val pluginContext: IrPluginContext,
) : IrVisitorVoid() {
  private val hasSiblings = !plugin?.siblingRules.isNullOrEmpty()

  override fun visitElement(element: IrElement) {
    element.acceptChildrenVoid(this)
  }

  override fun visitSimpleFunction(declaration: IrSimpleFunction) {
    when (val origin = declaration.origin) {
      is IrDeclarationOrigin.GeneratedByPlugin if declaration.body == null -> {
        val key = origin.pluginKey
        if (key is BevercTemplateKey) {
          fillTemplate(declaration, key)
        } else if (hasSiblings) {
          fillSibling(declaration)
        }
      }

      IrDeclarationOrigin.DEFINED if (declaration.body != null || declaration.isExternal) -> {
        replaceBodyIfRequested(declaration)
      }
    }
    super.visitSimpleFunction(declaration)
  }

  private fun fillTemplate(function: IrSimpleFunction, key: BevercTemplateKey) {
    if (key.isOverride && function.overriddenSymbols.isEmpty()) {
      throw BevercTemplateException(
        "beverc: implemented function '${function.name}' does not override anything in " +
          "${(function.parent as? IrClass)?.name}; check its name and signature"
      )
    }

    IrTemplates.reportingFailures(function, pluginContext) {
      IrTemplates.generateBody(function, key.instance, pluginContext)
    }
  }

  private fun fillSibling(function: IrSimpleFunction) {
    val spec = function.siblingOrigin?.spec
      ?: return

    val body = spec.body
      ?: return

    if (!function.isGeneratedWith(spec.key)) {
      return
    }

    val template = body.template(BodyContext(function, pluginContext))
      ?: return

    IrTemplates.replaceBody(function, template, pluginContext)
  }

  /** Function rules take precedence. A null template lets the next matching rule supply the body. */
  private fun replaceBodyIfRequested(function: IrSimpleFunction) {
    val plugin = plugin
      ?: return

    for (rule in plugin.functionRules) {
      if (!rule.selector.matches(function)) {
        continue
      }

      if (applyFirstReplacement(function, rule.replacements)) {
        return
      }
    }

    val owner = function.parent as? IrClass
      ?: return

    val name = function.name.asString()
    if (name !in plugin.replacedMemberNames) {
      return
    }

    for (rule in plugin.memberRules) {
      val replacements = rule.replacements[name]
        ?: continue

      if (!rule.selector.matches(owner)) {
        continue
      }

      if (applyFirstReplacement(function, replacements)) {
        return
      }
    }
  }

  private fun applyFirstReplacement(function: IrSimpleFunction, replacements: List<BodyReplacementSpec>): Boolean {
    val context = BodyContext(function, pluginContext)
    val template = replacements.firstNotNullOfOrNull { it.template(context) }
      ?: return false

    IrTemplates.replaceBody(function, template, pluginContext)

    return true
  }
}
