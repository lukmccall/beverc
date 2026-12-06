package beverc.example.handlers

import beverc.compiler.handlers.checkGeneratedDump
import beverc.example.services.ExampleTestDirectives
import beverc.example.services.ExampleTestDirectives.DUMP_TOP_LEVEL_FUNCTIONS
import org.jetbrains.kotlin.fir.backend.FirMetadataSource
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationContainer
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrBody
import org.jetbrains.kotlin.ir.util.FakeOverridesStrategy
import org.jetbrains.kotlin.ir.util.KotlinLikeDumpOptions
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.dumpKotlinLike
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.test.backend.handlers.AbstractIrHandler
import org.jetbrains.kotlin.test.backend.handlers.IrTextDumpHandler.Companion.groupWithTestFiles
import org.jetbrains.kotlin.test.backend.ir.IrBackendInput
import org.jetbrains.kotlin.test.directives.model.DirectivesContainer
import org.jetbrains.kotlin.test.model.BackendKind
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.moduleStructure
import org.jetbrains.kotlin.test.utils.MultiModuleInfoDumper
import org.jetbrains.kotlin.test.utils.withExtension

/**
 * Dumps the IR the plugin generated, as Kotlin-like source, into `*.generated.kt.txt` (the same narrowing as
 * expo-modules-v2-android's `RecordKotlinLikeDumpHandler`). What is kept:
 *  - declarations with a plugin origin, in full: generated members with their bodies, generated classes;
 *  - the user's functions and properties whose body or initializer the plugin replaced (`replaceBody`, `ir { }`);
 *  - the user's classes that hold any of these, or that the plugin added supertypes to, as their header plus those.
 *
 * The test's own code (`box()`, helpers, the members the user wrote) is left out: the box test checks its behaviour.
 * Generated top-level functions are left out unless the test asks for them with
 * [ExampleTestDirectives.DUMP_TOP_LEVEL_FUNCTIONS]: the plugin generates them into every compilation.
 */
class GeneratedKotlinLikeDumpHandler(
  testServices: TestServices,
  artifactKind: BackendKind<IrBackendInput>,
) : AbstractIrHandler(testServices, artifactKind) {
  private val dumper = MultiModuleInfoDumper("// MODULE: %s")

  override val directiveContainers: List<DirectivesContainer>
    get() = listOf(ExampleTestDirectives)

  override fun processModule(module: TestModule, info: IrBackendInput) {
    // The files of the modules this one `dependsOn` (multiplatform) are compiled with it: each goes under its own
    // module. Files the plugin generated have no test file.
    val irFiles = info.irModuleFragment.files
      .groupWithTestFiles(testServices, ordered = true)
      .filterNot { (owner, _) -> owner?.second?.isAdditional == true }
      .map { (owner, irFile) -> (owner?.first ?: module) to irFile }

    val options = KotlinLikeDumpOptions(
      printFileName = true,
      printFilePath = false,
      printFakeOverridesStrategy = FakeOverridesStrategy.NONE,
      normalizeNames = true,
      stableOrder = true,
      inferElseBranches = true,
    )

    for ((fileModule, irFile) in irFiles) {
      val generated = irFile.generatedDeclarationsOnly()
      if (DUMP_TOP_LEVEL_FUNCTIONS !in fileModule.directives) {
        generated.declarations.removeAll { it is IrSimpleFunction && it.isPluginGenerated() }
      }
      if (generated.declarations.isEmpty()) continue
      dumper.builderForModule(fileModule).append(generated.dumpKotlinLike(options).tidy())
    }
  }

  override fun processAfterAllModules(someAssertionWasFailed: Boolean) {
    val expectedFile = testServices.moduleStructure.originalTestDataFiles.first().withExtension(DUMP_EXTENSION)
    val dump = if (dumper.isEmpty()) null else dumper.generateResultingDump()
    assertions.checkGeneratedDump(expectedFile, dump, someAssertionWasFailed)
  }

  companion object {
    const val DUMP_EXTENSION = "generated.kt.txt"
  }
}

/**
 * A pruned copy: the compiled IR must stay intact for the backend. The copy has no FIR metadata, so the classes the
 * plugin added supertypes to are looked up on the original.
 */
private fun IrFile.generatedDeclarationsOnly(): IrFile {
  val withPluginSupertypes = buildSet { collectClassesWithPluginSupertypes(this) }
  return deepCopyWithSymbols().also { it.pruneNonGenerated(withPluginSupertypes) }
}

private fun IrDeclarationContainer.collectClassesWithPluginSupertypes(into: MutableSet<FqName>) {
  for (declaration in declarations) {
    if (declaration !is IrClass) continue
    if ((declaration.metadata as? FirMetadataSource.Class)?.fir?.hasPluginSupertypes() == true) {
      into += declaration.kotlinFqName
    }
    declaration.collectClassesWithPluginSupertypes(into)
  }
}

private fun IrDeclarationContainer.pruneNonGenerated(withPluginSupertypes: Set<FqName>) {
  for (declaration in declarations) {
    if (declaration is IrClass && !declaration.isPluginGenerated()) declaration.pruneNonGenerated(withPluginSupertypes)
  }
  declarations.retainAll { declaration ->
    when {
      declaration.isPluginGenerated() || declaration.hasPluginBody() -> true
      declaration is IrClass ->
        declaration.declarations.isNotEmpty() || declaration.kotlinFqName in withPluginSupertypes
      else -> false
    }
  }
}

private fun IrDeclaration.isPluginGenerated(): Boolean = origin is IrDeclarationOrigin.GeneratedByPlugin

/**
 * Whether the plugin replaced the body or initializer of this declaration the user wrote. beverc's helpers build them
 * at [SYNTHETIC_OFFSET]; the user's have real offsets. The compiler also builds bodies without one (data class and
 * enum members, delegation): those declarations are not [IrDeclarationOrigin.DEFINED].
 */
private fun IrDeclaration.hasPluginBody(): Boolean = origin == IrDeclarationOrigin.DEFINED && when (this) {
  is IrFunction -> body.isBuiltByPlugin()
  // Accessors are checked by the property's origin: a default one is not DEFINED.
  is IrProperty -> backingField?.initializer.isBuiltByPlugin() ||
    listOfNotNull(getter, setter).any { it.body.isBuiltByPlugin() }
  else -> false
}

/** A negative offset: [SYNTHETIC_OFFSET], or `UNDEFINED_OFFSET` of a body built by hand in an `ir { }` block. */
private fun IrBody?.isBuiltByPlugin(): Boolean = this != null && startOffset < 0

private val DEFAULT_ACCESSOR = Regex("""\n[ \t]*(override )?[gs]et(?=\n)""")
private val BLANK_LINES = Regex("""\n([ \t]*\n)+""")
private val BLANK_LINE_BEFORE_BRACE = Regex("""\n[ \t]*\n(?=[ \t]*\})""")

/** Drops rendering noise no [KotlinLikeDumpOptions] flag controls: bare default accessors and blank-line runs. */
private fun String.tidy(): String = this
  .replace(DEFAULT_ACCESSOR, "")
  .replace(BLANK_LINES, "\n\n")
  .replace(BLANK_LINE_BEFORE_BRACE, "\n")
