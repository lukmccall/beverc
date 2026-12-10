package beverc.compiler

import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.config.CompilerConfiguration

/**
 * The beverc compiler plugin. It is applied to the module that *implements* a compiler plugin and captures
 * `@Template` functions into template models (see `beverc.model`), replacing `beverc.template(::f)` calls.
 */
class BevercComponentRegistrar : CompilerPluginRegistrar() {
  override val pluginId: String
    get() = BuildConfig.KOTLIN_PLUGIN_ID

  override val supportsK2: Boolean
    get() = true

  override fun ExtensionStorage.registerExtensions(configuration: CompilerConfiguration) {
    IrGenerationExtension.registerExtension(BevercIrGenerationExtension())
  }
}
