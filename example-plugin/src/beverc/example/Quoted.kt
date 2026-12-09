package beverc.example

import beverc.Mirror
import beverc.This
import beverc.callMember
import beverc.coerceTo
import beverc.construct
import beverc.get
import beverc.getField
import beverc.getMember
import beverc.ir.IrDeclarations
import beverc.ir.IrQuotes
import beverc.ir.IrTemplates
import beverc.ir.exprListRef
import beverc.ir.exprRef
import beverc.ir.fieldRef
import beverc.ir.functionRef
import beverc.ir.typeRef
import beverc.javaClass
import beverc.newInstance
import beverc.plugin.bevercPlugin
import beverc.run
import beverc.set
import beverc.setField
import beverc.setMember
import beverc.spread
import beverc.template
import beverc.typeArgs
import org.jetbrains.kotlin.GeneratedDeclarationKey
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.util.functions

/*
 * Templates applied from the plugin's own IR code, for every `@Quoted` class:
 *
 *  - `IrDeclarations` adds a field, a static field, a function and an annotation, and turns the inherited fake
 *    override `kind()` into a real member;
 *  - `build()` gets a body made of `IrQuotes` parts (a local, statements, a `return`) with `IrTemplates.setBody`; the
 *    templates use the splices `exprRef`, `exprListRef` and `typeRef`;
 *  - `fields()` reads and writes the added fields through `fieldRef`;
 *  - `callAdded()` calls the added function through `functionRef` (`IrTemplates.generateBody`);
 *  - `resolve()` makes by-name calls: a `@JvmField` write, a `null` argument and explicit type arguments.
 */

/** The user's annotation `beverc.example.Tag(value: String)`. */
@Mirror("beverc.example.Tag")
internal interface TagMirror

internal object QuotedKey : GeneratedDeclarationKey() {
  override fun toString(): String = "Quoted"
}

val QuotedFeature = bevercPlugin {
  classesAnnotatedWith("beverc.example.Quoted") {
    ir {
      val context = pluginContext
      val builtIns = context.irBuiltIns
      val origin = IrDeclarationOrigin.GeneratedByPlugin(QuotedKey)
      fun function(name: String) = owner.functions.singleOrNull { it.name.asString() == name && !it.isFakeOverride }

      IrDeclarations.addAnnotation(owner, template { -> construct<TagMirror>("quoted") }, context)

      val label = IrDeclarations.addField(
        owner, "label", builtIns.stringType, DescriptorVisibilities.PRIVATE, origin, isStatic = false, isFinal = false,
        initializer = template { -> "initial" }, context = context,
      )
      val counter = IrDeclarations.addField(
        owner, "COUNTER", builtIns.intType, DescriptorVisibilities.PRIVATE, origin, isStatic = true, isFinal = false,
        initializer = template { -> 7 }, context = context,
      )
      val times = IrDeclarations.addFunction(
        owner, "times", builtIns.intType, DescriptorVisibilities.PRIVATE, origin,
        parameters = listOf("n" to builtIns.intType), context = context,
      )
      IrTemplates.replaceBody(times, template { n: Int -> n * 10 }, context)

      owner.functions.singleOrNull { it.name.asString() == "kind" && it.isFakeOverride }?.let { kind ->
        IrDeclarations.realizeFakeOverride(kind, origin)
        IrTemplates.replaceBody(kind, template { -> "realized" }, context)
      }

      function("build")?.let { build ->
        val quotes = IrQuotes(context, build)
        val log = quotes.variable("log", builtIns.stringType, isVar = true, initializer = template { -> "start" })
        val logRef = exprRef(log)
        val numbers = exprListRef(listOf(quotes.expression(template { -> 1 }), quotes.expression(template { -> 2 })))
        val steps = exprListRef(listOf(
          quotes.expression(template { -> logRef.set(logRef.get<String>() + " step1") }),
          quotes.expression(template { -> logRef.set(logRef.get<String>() + " step2") }),
        ))
        val greeting = exprRef(quotes.expression(template { -> "hi" }))
        val string = typeRef(builtIns.stringType)
        val statements = quotes.statements(template { self: This ->
          steps.run()
          logRef.set(logRef.get<String>() + " sum=" + listOf(*numbers.spread<Int>()).sum())
          logRef.set(logRef.get<String>() + " " + greeting.get<String>())
          logRef.set(logRef.get<String>() + " class=" + string.javaClass().simpleName)
          val value: Any? = "coerced"
          logRef.set(logRef.get<String>() + " " + self.callMember<String>("echo", value.coerceTo(string)))
        })
        IrTemplates.setBody(build, listOf(log) + statements + quotes.returning(template { -> logRef.get<String>() }), context)
      }

      function("fields")?.let { fields ->
        val labelRef = fieldRef(label)
        val counterRef = fieldRef(counter)
        IrTemplates.replaceBody(fields, template { self: This ->
          val before = self.getField<String>(labelRef)
          self.setField(labelRef, "changed")
          null.setField(counterRef, counterRef.get<Int>() + 1)
          "$before->${self.getField<String>(labelRef)} counter=${counterRef.get<Int>()}"
        }, context)
      }

      function("callAdded")?.let { callAdded ->
        val timesRef = functionRef(times)
        IrTemplates.generateBody(callAdded, template { self: This -> "times=${self.callMember<Int>(timesRef, 4)}" }, context)
      }

      function("resolve")?.let { resolve ->
        val string = typeRef(builtIns.stringType)
        IrTemplates.replaceBody(resolve, template { self: This ->
          self.setMember("hits", 5)
          // `null` fits only `orDefault(String?)`; the explicit type argument only the generic `typeName`.
          self.callMember<String>("orDefault", null) + " " + self.callMember<String>("typeName", typeArgs(string)) + " " +
            newInstance("test.Holder", typeArgs(string), "v").getMember<String>("value")
        }, context)
      }
    }
  }
}
