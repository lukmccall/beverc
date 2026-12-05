package beverc.example

import beverc.Dynamic
import beverc.Mirror
import beverc.ParameterSplice
import beverc.Shape
import beverc.This
import beverc.callMember
import beverc.forEachParameter
import beverc.fir.ShapeParameter
import beverc.ir.IrTemplates
import beverc.ir.functionRef
import beverc.mapParameters
import beverc.plugin.bevercPlugin
import beverc.shape
import beverc.template
import org.jetbrains.kotlin.GeneratedDeclarationKey
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.util.functions

/*
 * Declarations the `bevercPlugin {}` DSL generates from shapes, without a hand-written FIR or IR extension:
 *
 *  - `@Registered class Point` gets a top-level `object beverc.generated.PointInfo { val typeName = "Point" }`
 *    (`topLevelClass`), only for non-generic classes (`where`), and its `registeredAs()` is filled in IR by an
 *    `ir { }` block;
 *  - every `@WithSibling fun greet(name: String): String` gets an overload `greet(prefix: String, name: String)`
 *    (`sibling`), and the original delegates to exactly that overload (`generatedSibling`), even when several
 *    functions share its name.
 */

/** A named mirror used as a supertype by class literal: `supertypes(LabelMirror::class)`. */
@Mirror("beverc.example.Label")
internal interface LabelMirror

/** A mirror of a nested, generic interface: `supertypes(ComparerMirror::class) { listOf(ownerType) }`. */
@Mirror("beverc.example.Outer.Comparer")
internal interface ComparerMirror

/** The object generated for each registered class: public, like the shape. Member bodies are ignored (filled in IR). */
@Shape
object RegistrationShape {
  val typeName: String = ""
}

/** The sibling: a `prefix` first, then the original's parameters; `R` is the original's return type. */
@Shape
private abstract class PrefixedShape<R> {
  abstract fun prefixed(prefix: String, vararg parameters: ParameterSplice): R
}

internal object SiblingKey : GeneratedDeclarationKey() {
  override fun toString(): String = "Sibling"
}

val GeneratedFeature = bevercPlugin {
  // Existing interfaces as supertypes by mirror or by name, without a shape. The last two get the class itself as
  // type argument.
  classesAnnotatedWith("beverc.example.Labeled", where = { it.isClass && !it.isGeneric }) {
    supertypes(LabelMirror::class)
    supertypes("beverc.example.Holder") { listOf(ownerType) }
    supertypes(ComparerMirror::class) { listOf(ownerType) }
  }

  // Misconfigured on purpose (testData/diagnostics/supertypesNotApplicable.kt): each one is an error on the class.
  classesAnnotatedWith("beverc.example.MisconfiguredSupertypes") {
    supertypes("beverc.example.Missing")
    supertypes("beverc.example.Holder")
    supertypes("beverc.example.Label") { listOf(ownerType) }
    supertypes("beverc.example.LabelBase")
  }

  classesAnnotatedWith("beverc.example.Registered", where = { !it.isGeneric }) {
    topLevelClass("beverc.generated", { "${it.simpleName}Info" }, shape(RegistrationShape::class)) {
      property("typeName") {
        val typeName = className
        template { -> typeName }
      }
    }
    ir {
      val registeredAs = owner.functions.single { it.name.asString() == "registeredAs" }
      val name = classInfo.fqName
      IrTemplates.replaceBody(registeredAs, template { -> "registered as $name" }, pluginContext)
    }
  }

  functionsAnnotatedWith("beverc.example.WithSibling") {
    sibling(
      shape(PrefixedShape::class), "prefixed", SiblingKey,
      typeArguments = { listOf(original.resolvedReturnType) },
      parameters = { original.valueParameterSymbols.map { ShapeParameter(it.name, it.resolvedReturnType) } },
      // The sibling joins all of its arguments, and names the function it was generated for.
      body = {
        val from = generatedFrom!!.parameters.count { it.kind == IrParameterKind.Regular }
        template { ->
          buildString {
            forEachParameter { p -> append(p.value).append(' ') }
            append("(from $from)")
          }
        }
      },
    )
    // The original calls exactly its own sibling, not whichever overload resolution would pick.
    replaceBody {
      val sibling = functionRef(generatedSibling(SiblingKey)!!)
      template { self: This -> self.callMember<Dynamic>(sibling, "Hello", mapParameters { p -> p.value }) }
    }
  }
}
