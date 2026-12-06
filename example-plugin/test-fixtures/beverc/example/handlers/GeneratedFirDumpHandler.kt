@file:OptIn(DirectDeclarationsAccess::class) // Rendering, like the stock FirRenderer, reads declarations as they are.

package beverc.example.handlers

import beverc.compiler.handlers.checkGeneratedDump
import beverc.example.services.ExampleTestDirectives
import beverc.example.services.ExampleTestDirectives.DUMP_TOP_LEVEL_FUNCTIONS
import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.cli.pipeline.FrontendFilesForPluginsGenerationPipelinePhase
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirClass
import org.jetbrains.kotlin.fir.declarations.FirDeclaration
import org.jetbrains.kotlin.fir.declarations.FirDeclarationOrigin
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.declarations.FirFunction
import org.jetbrains.kotlin.fir.declarations.FirRegularClass
import org.jetbrains.kotlin.fir.declarations.FirResolvePhase
import org.jetbrains.kotlin.fir.extensions.generatedMembers
import org.jetbrains.kotlin.fir.extensions.generatedNestedClassifiers
import org.jetbrains.kotlin.fir.renderer.FirClassMemberRenderer
import org.jetbrains.kotlin.fir.renderer.FirRenderer
import org.jetbrains.kotlin.fir.symbols.lazyDeclarationResolver
import org.jetbrains.kotlin.test.directives.model.DirectivesContainer
import org.jetbrains.kotlin.test.frontend.fir.FirOutputArtifact
import org.jetbrains.kotlin.test.frontend.fir.handlers.FirAnalysisHandler
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.moduleStructure
import org.jetbrains.kotlin.test.utils.MultiModuleInfoDumper
import org.jetbrains.kotlin.test.utils.withExtension

/**
 * Dumps the FIR the plugin generated into `*.generated.fir.txt`: the stock `FIR_DUMP` prints the whole test file,
 * which buries the few lines that matter. What is kept:
 *  - declarations with a plugin origin (members, nested and top-level classes, top-level functions), in full;
 *  - the user's classes that hold one, or that the plugin added supertypes to, as their header plus those members.
 *
 * Generated top-level functions are left out unless the test asks for them with
 * [ExampleTestDirectives.DUMP_TOP_LEVEL_FUNCTIONS]: the plugin generates them into every compilation.
 *
 * Bodies the plugin fills or replaces exist only in IR; see [GeneratedKotlinLikeDumpHandler].
 */
class GeneratedFirDumpHandler(testServices: TestServices) : FirAnalysisHandler(testServices) {
  private val dumper = MultiModuleInfoDumper("// MODULE: %s")

  override val directiveContainers: List<DirectivesContainer>
    get() = listOf(ExampleTestDirectives)

  override fun processModule(module: TestModule, info: FirOutputArtifact) {
    // A module and the modules it depends on (`dependsOn`, multiplatform) come as one artifact, a part per module.
    for (part in info.partsForDependsOnModules) {
      val withTopLevelFunctions = DUMP_TOP_LEVEL_FUNCTIONS in part.module.directives
      val testFiles = part.firFilesByTestFile.filterKeys { !it.isAdditional }.values
      val generatedFiles =
        FrontendFilesForPluginsGenerationPipelinePhase.createFilesWithGeneratedDeclarations(part.session)
      // As in the stock FirDumpHandler: rendering may resolve generated declarations lazily.
      val resolver = part.session.lazyDeclarationResolver
      resolver.startResolvingPhase(FirResolvePhase.BODY_RESOLVE)
      try {
        for (file in testFiles + generatedFiles) {
          val rendered = renderGenerated(file, part.session, withTopLevelFunctions) ?: continue
          val builder = dumper.builderForModule(part.module)
          if (builder.isNotEmpty()) builder.appendLine()
          builder.append(rendered)
        }
      } finally {
        resolver.finishResolvingPhase(FirResolvePhase.BODY_RESOLVE)
      }
    }
  }

  override fun processAfterAllModules(someAssertionWasFailed: Boolean) {
    val expectedFile = testServices.moduleStructure.originalTestDataFiles.first().withExtension(DUMP_EXTENSION)
    val dump = if (dumper.isEmpty()) null else dumper.generateResultingDump()
    assertions.checkGeneratedDump(expectedFile, dump, someAssertionWasFailed)
  }

  /** The generated declarations of [file] and the classes holding them, or `null` when there are none. */
  private fun renderGenerated(file: FirFile, session: FirSession, withTopLevelFunctions: Boolean): String? {
    val declarations = file.declarations.filter { declaration ->
      declaration.isOrHoldsGenerated(session) && (withTopLevelFunctions || declaration !is FirFunction)
    }
    if (declarations.isEmpty()) return null
    return buildString {
      appendLine("FILE: ${file.name}")
      for (declaration in declarations) {
        val renderer = FirRenderer(classMemberRenderer = GeneratedMembersRenderer(session))
        appendLine(renderer.renderElementAsString(declaration).trimEnd().prependIndent("    "))
      }
    }
  }

  /** Renders only the members of a class that the plugin generated (or that hold one). */
  private class GeneratedMembersRenderer(private val session: FirSession) : FirClassMemberRenderer() {
    override fun render(regularClass: FirRegularClass) {
      val members = regularClass.declarations + regularClass.generatedMembers(session) +
        regularClass.generatedNestedClassifiers(session)
      render(members.filter { it.isOrHoldsGenerated(session) })
    }
  }

  companion object {
    const val DUMP_EXTENSION = "generated.fir.txt"
  }
}

private fun FirDeclaration.isOrHoldsGenerated(session: FirSession): Boolean = when {
  origin is FirDeclarationOrigin.Plugin -> true
  this !is FirRegularClass -> false
  hasPluginSupertypes() -> true
  else -> (declarations + generatedMembers(session) + generatedNestedClassifiers(session))
    .any { it.isOrHoldsGenerated(session) }
}

/** Whether a `FirSupertypeGenerationExtension` added supertypes: their type references have a plugin source. */
internal fun FirClass.hasPluginSupertypes(): Boolean =
  superTypeRefs.any { it.source?.kind is KtFakeSourceElementKind.PluginGenerated }
