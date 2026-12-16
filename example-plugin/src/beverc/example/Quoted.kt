@file:OptIn(org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI::class)

package beverc.example

import beverc.This
import beverc.callMember
import beverc.coerceTo
import beverc.get
import beverc.getField
import beverc.getMember
import beverc.ir.IrTemplates
import beverc.ir.exprListRef
import beverc.ir.exprRef
import beverc.ir.fieldRef
import beverc.ir.functionRef
import beverc.ir.typeRef
import beverc.javaClass
import beverc.newInstance
import beverc.plugin.bevercPlugin
import beverc.plugin.dsl.context.IrClassContext
import beverc.run
import beverc.set
import beverc.setField
import beverc.setMember
import beverc.spread
import beverc.template
import beverc.typeArgs
import org.jetbrains.kotlin.GeneratedDeclarationKey
import org.jetbrains.kotlin.backend.common.lower.DeclarationIrBuilder
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.builders.declarations.addField
import org.jetbrains.kotlin.ir.builders.declarations.addFunction
import org.jetbrains.kotlin.ir.builders.declarations.addValueParameter
import org.jetbrains.kotlin.ir.builders.irAnnotation
import org.jetbrains.kotlin.ir.builders.irBlockBody
import org.jetbrains.kotlin.ir.builders.irGet
import org.jetbrains.kotlin.ir.builders.irInt
import org.jetbrains.kotlin.ir.builders.irReturn
import org.jetbrains.kotlin.ir.builders.irString
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.createExpressionBody
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName

private object QuotedKey : GeneratedDeclarationKey() {
  override fun toString(): String = "Quoted"
}

private val quotedOrigin = IrDeclarationOrigin.GeneratedByPlugin(QuotedKey)

/** Use Kotlin's IR builders for declarations and mix template fragments into a hand-written body. */
val QuotedFeature = bevercPlugin {
  classesAnnotatedWith("beverc.example.Quoted") {
    ir {
      addTag()
      addFields()
      addTimes()
      overrideKind()
      function("build")?.let { fillBuild(it) }
      function("resolve")?.let { fillResolve(it) }
    }
  }
}

private fun IrClassContext.function(name: String): IrSimpleFunction? {
  return owner.functions.singleOrNull { it.name.asString() == name && !it.isFakeOverride }
}

private fun IrClassContext.addTag() {
  val tag = ClassId.topLevel(FqName("beverc.example.Tag"))
  val constructor = pluginContext.finderForBuiltins().findConstructors(tag).single()
  val builder = DeclarationIrBuilder(pluginContext, owner.symbol)
  owner.annotations += builder.irAnnotation(constructor).apply {
    arguments[0] = builder.irString("quoted")
  }
}

private fun IrClassContext.addFields() {
  val label = owner.addField("label", pluginContext.irBuiltIns.stringType)
  label.origin = quotedOrigin
  label.initializer = pluginContext.irFactory.createExpressionBody(
    IrTemplates.expression(template { -> "initial" }, label, pluginContext)
  )

  val counter = owner.addField("COUNTER", pluginContext.irBuiltIns.intType)
  counter.origin = quotedOrigin
  counter.isStatic = true
  counter.initializer = pluginContext.irFactory.createExpressionBody(
    IrTemplates.expression(template { -> 7 }, counter, pluginContext)
  )

  val fields = function("fields") ?: return
  val labelRef = fieldRef(label)
  val counterRef = fieldRef(counter)
  val body = template { self: This ->
    val before = self.getField<String>(labelRef)
    self.setField(labelRef, "changed")
    null.setField(counterRef, counterRef.get<Int>() + 1)
    "$before->${self.getField<String>(labelRef)} counter=${counterRef.get<Int>()}"
  }
  IrTemplates.replaceBody(fields, body, pluginContext)
}

private fun IrClassContext.addTimes() {
  val intType = pluginContext.irBuiltIns.intType
  val times = owner.addFunction(
    name = "times",
    returnType = intType,
    visibility = DescriptorVisibilities.PRIVATE,
    origin = quotedOrigin,
  )
  times.addValueParameter("n", intType)
  IrTemplates.generateBody(times, template { n: Int -> n * 10 }, pluginContext)

  val callAdded = function("callAdded") ?: return
  val timesRef = functionRef(times)
  val body = template { self: This -> "times=${self.callMember<Int>(timesRef, 4)}" }
  IrTemplates.replaceBody(callAdded, body, pluginContext)
}

private fun IrClassContext.overrideKind() {
  val kind = owner.functions.singleOrNull { it.name.asString() == "kind" && it.isFakeOverride } ?: return
  // Keep the link to the inherited declaration when turning the fake override into a real method.
  kind.overriddenSymbols = kind.overriddenSymbols.map { it.owner.resolveFakeOverride()?.symbol ?: it }.distinct()
  kind.isFakeOverride = false
  kind.origin = quotedOrigin
  kind.modality = Modality.FINAL
  kind.dispatchReceiverParameter?.type = owner.defaultType
  IrTemplates.replaceBody(kind, template { -> "realized" }, pluginContext)
}

private fun IrClassContext.fillBuild(build: IrSimpleFunction) {
  val string = typeRef(pluginContext.irBuiltIns.stringType)
  // Synthetic offsets, as on the IR the templates materialize: from Kotlin 2.5.0 the JVM backend folds adjacent string
  // constants into one, taking its start from the first and its end from the last, and IR validation rejects a
  // constant whose offsets mix SYNTHETIC_OFFSET and UNDEFINED_OFFSET (the builder's default).
  build.body = DeclarationIrBuilder(pluginContext, build.symbol, SYNTHETIC_OFFSET, SYNTHETIC_OFFSET).irBlockBody {
    val log = scope.createTemporaryVariable(
      irString("start"),
      nameHint = "log",
      isMutable = true,
      origin = IrDeclarationOrigin.DEFINED,
      inventUniqueName = false,
    )
    +log

    // Pass IR values into a template and use the resulting expressions in another template.
    val logRef = exprRef(log)
    val numbers = exprListRef(listOf(irInt(1), irInt(2)))
    val greeting = exprRef(irString("hi"))
    val expressions = listOf(" step1", " step2").map { suffix ->
      val step = template { -> logRef.set(logRef.get<String>() + suffix) }
      IrTemplates.expression(step, build, pluginContext)
    }
    val steps = exprListRef(expressions)

    val append = template { self: This ->
      steps.run()
      logRef.set(logRef.get<String>() + " sum=" + listOf(*numbers.spread<Int>()).sum())
      logRef.set(logRef.get<String>() + " " + greeting.get<String>())
      logRef.set(logRef.get<String>() + " class=" + string.javaClass().simpleName)
      val value: Any? = "coerced"
      logRef.set(logRef.get<String>() + " " + self.callMember<String>("echo", value.coerceTo(string)))
    }
    +IrTemplates.statements(append, build, pluginContext)
    +irReturn(irGet(log))
  }
}

private fun IrClassContext.fillResolve(resolve: IrSimpleFunction) {
  val string = typeRef(pluginContext.irBuiltIns.stringType)
  val body = template { self: This ->
    self.setMember("hits", 5)
    // Only the nullable overload accepts null. Only the generic overload accepts the explicit type argument.
    self.callMember<String>("orDefault", null) + " " + self.callMember<String>("typeName", typeArgs(string)) + " " +
      newInstance("test.Holder", typeArgs(string), "v").getMember<String>("value")
  }
  IrTemplates.replaceBody(resolve, body, pluginContext)
}
