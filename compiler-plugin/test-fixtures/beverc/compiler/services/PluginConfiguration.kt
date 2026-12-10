package beverc.compiler.services

import beverc.compiler.BevercComponentRegistrar
import org.jetbrains.kotlin.cli.jvm.config.addJvmClasspathRoots
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.test.builders.TestConfigurationBuilder
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.EnvironmentConfigurator
import org.jetbrains.kotlin.test.services.RuntimeClasspathProvider
import org.jetbrains.kotlin.test.services.TestServices
import java.io.File

fun TestConfigurationBuilder.configurePlugin() {
  useConfigurators({ RegistrarConfigurator(it, BevercComponentRegistrar()) }, ::BevercRuntimeConfigurator)
  useCustomRuntimeClasspathProviders(::BevercRuntimeClasspathProvider)
}

/** Registers the extensions of [registrar] in every test compilation. */
class RegistrarConfigurator(
  testServices: TestServices,
  private val registrar: CompilerPluginRegistrar,
) : EnvironmentConfigurator(testServices) {
  override fun CompilerPluginRegistrar.ExtensionStorage.registerCompilerExtensions(
    module: TestModule,
    configuration: CompilerConfiguration,
  ) {
    with(registrar) { registerExtensions(configuration) }
  }
}

/** Puts `beverc-runtime` on the compile classpath of test sources (`@Template`, `This`, `template()`). */
private class BevercRuntimeConfigurator(testServices: TestServices) : EnvironmentConfigurator(testServices) {
  override fun configureCompilerConfiguration(configuration: CompilerConfiguration, module: TestModule) {
    configuration.addJvmClasspathRoots(bevercRuntimeClasspath)
  }
}

private class BevercRuntimeClasspathProvider(testServices: TestServices) : RuntimeClasspathProvider(testServices) {
  override fun runtimeClassPaths(module: TestModule): List<File> = bevercRuntimeClasspath
}

private val bevercRuntimeClasspath: List<File> by lazy {
  val property = System.getProperty("bevercRuntime.classpath")
    ?: error("Unable to get a valid classpath from 'bevercRuntime.classpath' property")
  property.split(File.pathSeparator).map(::File)
}
