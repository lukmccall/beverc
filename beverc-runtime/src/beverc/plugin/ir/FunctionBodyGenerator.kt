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
  override fun visitElement(element: IrElement) {
    element.acceptChildrenVoid(this)
  }

  override fun visitSimpleFunction(declaration: IrSimpleFunction) {
    when (val origin = declaration.origin) {
      is IrDeclarationOrigin.GeneratedByPlugin if declaration.body == null -> {
        val key = origin.pluginKey
        if (key is BevercTemplateKey) fillTemplate(declaration, key)
        else if (plugin != null && plugin.siblingRules.isNotEmpty()) fillSibling(declaration)
      }
      IrDeclarationOrigin.DEFINED if plugin != null && (declaration.body != null || declaration.isExternal) ->
        replaceBodyIfRequested(plugin, declaration)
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
    // Generated members have no source. Report failures on the class they were generated into.
    IrTemplates.reportingFailures(function, pluginContext) {
      IrTemplates.generateBody(function, key.instance, pluginContext)
    }
  }

  private fun fillSibling(function: IrSimpleFunction) {
    val origin = function.siblingOrigin ?: return
    val body = origin.spec.body ?: return
    if (!function.isGeneratedWith(origin.spec.key)) return
    val template = body.template(BodyContext(function, pluginContext)) ?: return
    IrTemplates.replaceBody(function, template, pluginContext)
  }

  private fun replaceBodyIfRequested(plugin: BevercPlugin, function: IrSimpleFunction) {
    val replacements = plugin.replacementsFor(function)
    if (replacements.isEmpty()) return
    val context = BodyContext(function, pluginContext)
    val template = replacements.firstNotNullOfOrNull { it.template(context) } ?: return
    IrTemplates.replaceBody(function, template, pluginContext)
  }
}

/** Function rules take precedence. Returning null lets the next matching rule supply the body. */
private fun BevercPlugin.replacementsFor(function: IrSimpleFunction): List<BodyReplacementSpec> = buildList {
  for (rule in functionRules) {
    if (rule.selector.matches(function)) addAll(rule.replacements)
  }

  val owner = function.parent as? IrClass ?: return@buildList
  val name = function.name.asString()
  if (name !in replacedMemberNames) return@buildList
  for (rule in memberRules) {
    val replacements = rule.replacements[name] ?: continue
    if (rule.selector.matches(owner)) addAll(replacements)
  }
}
