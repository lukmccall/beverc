package beverc.plugin.dsl

import beverc.model.ClassShape
import beverc.model.TClassKind
import beverc.model.TVisibility
import beverc.plugin.bevercPlugin
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.fail

class ClassGenerationTest {
  private val shape = ClassShape(
    name = "Helper",
    kind = TClassKind.CLASS,
    visibility = TVisibility.PUBLIC,
    isOpen = false,
    typeParameters = emptyList(),
    supertypes = emptyList(),
    constructors = emptyList(),
    members = emptyList(),
  )

  @Test
  fun `a structural selector rejects a top-level class before running its block`() {
    val error = assertFailsWith<IllegalArgumentException> {
      bevercPlugin {
        classesMatching({ true }) {
          topLevelClass("test", { "Helper" }, shape) { fail("Unexpected class configuration") }
        }
      }
    }
    assertContains(error.message.orEmpty(), "topLevelClass needs classesAnnotatedWith or classNamed")
  }

  @Test
  fun `a nested class name must be unique within its rule`() {
    val error = assertFailsWith<IllegalArgumentException> {
      bevercPlugin {
        classNamed("test.Owner") {
          nestedClass("Helper", shape)
          nestedClass("Helper", shape)
        }
      }
    }
    assertContains(error.message.orEmpty(), "Nested class 'Helper' is generated twice")
  }

  @Test
  fun `a generated class keeps the configuration it had when its block finished`() {
    lateinit var builder: GeneratedClassBuilder
    val plugin = bevercPlugin {
      classNamed("test.Owner") {
        nestedClass("Helper", shape) { builder = this }
      }
    }
    builder.constructorBody { null }
    assertNull(plugin.memberRules.single().classes.single().constructorBody)
  }
}
