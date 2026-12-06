package beverc.example.services

import org.jetbrains.kotlin.test.directives.model.SimpleDirectivesContainer

/** Directives the example plugin's tests understand on top of the stock ones. */
object ExampleTestDirectives : SimpleDirectivesContainer() {
  val DUMP_TOP_LEVEL_FUNCTIONS by directive(
    "Also dump the plugin's top-level functions: they are generated into every compilation, so they are left out " +
      "of the `*.generated.*` dumps of tests that do not use them",
  )
}
