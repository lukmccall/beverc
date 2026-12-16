package beverc.plugin.ir

import beverc.plugin.BevercPlugin
import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid

/**
 * Generates bodies for declarations created from shapes and templates, applies `replaceBody` rules,
 * then runs the plugin's `ir { }` blocks.
 *
 * [BevercPlugin.registerExtensions] registers this extension automatically. Custom FIR extensions can
 * register it without a plugin to fill functions marked with [beverc.plugin.BevercTemplateKey].
 */
public class BevercIrGenerationExtension(private val plugin: BevercPlugin? = null) : IrGenerationExtension {
  override fun generate(moduleFragment: IrModuleFragment, pluginContext: IrPluginContext) {
    val classes = ClassBodyGenerator(plugin, pluginContext)
    classes.generateBodies(moduleFragment)
    moduleFragment.acceptChildrenVoid(FunctionBodyGenerator(plugin, pluginContext))
    classes.runIrBlocks()
  }
}
