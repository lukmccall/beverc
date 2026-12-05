package beverc.compiler

import beverc.compiler.ir.BevercTemplateCaptureExtension
import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.compiler.plugin.AbstractCliOption
import org.jetbrains.kotlin.compiler.plugin.CliOption
import org.jetbrains.kotlin.compiler.plugin.CommandLineProcessor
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
    IrGenerationExtension.registerExtension(BevercTemplateCaptureExtension())
  }
}

@Suppress("unused") // Used via reflection.
class BevercCommandLineProcessor : CommandLineProcessor {
  override val pluginId: String
    get() = BuildConfig.KOTLIN_PLUGIN_ID
  override val pluginOptions: Collection<CliOption>
    get() = emptyList()

  override fun processOption(option: AbstractCliOption, value: String, configuration: CompilerConfiguration) {
    error("Unexpected config option: '${option.optionName}'")
  }
}
