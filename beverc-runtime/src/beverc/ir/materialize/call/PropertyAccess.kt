package beverc.ir.materialize.call

import beverc.ir.materialize.MaterializeContext
import beverc.ir.materialize.isAssignable
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrGetFieldImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrSetFieldImpl
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.name.FqName

private val JVM_FIELD = FqName("kotlin.jvm.JvmField")

/** Resolves a getter or setter, falling back to a backing field when the JVM has no accessor. */
internal fun MaterializeContext.accessProperty(name: String, args: CallArguments, isSet: Boolean): IrExpression {
  val receiver = args.dispatch!!
  val owner = receiverClass(receiver, name)
  val properties = owner.declarations.filterIsInstance<IrProperty>()
  val matches = properties.filter { it.name.asString() == name }
  fun className() = runCatching { owner.kotlinFqName.asString() }.getOrDefault("<unknown>")
  if (matches.isEmpty()) {
    fail("class ${className()} has no property '$name' (properties: ${properties.map { it.name }})")
  }

  // @JvmField can still have accessors in IR, but calls to them would fail on the JVM.
  val jvmField = matches.singleOrNull()?.let { (it.resolveFakeOverride() ?: it).backingField }
    ?.takeIf { args.extension == null && it.hasAnnotation(JVM_FIELD) }
  val property = matches.first()
  if (jvmField == null) {
    val accessors = matches.mapNotNull { if (isSet) it.setter else it.getter }
    if (accessors.isNotEmpty()) return resolveCall("${owner.name}.$name", accessors, args)
    if (isSet) fail("property '$name' of ${className()} is not a `var`")
  }

  val field = jvmField ?: property.backingField ?: fail("property '$name' of ${className()} is not readable")
  checkAccessible(property, owner, "property '$name'")
  if (!isSet) return IrGetFieldImpl(SYNTHETIC_OFFSET, SYNTHETIC_OFFSET, field.symbol, field.type, receiver)

  if (!property.isVar) fail("property '$name' of ${className()} is not a `var`")
  val value = args.positional.single()
  if (!isAssignable(value.type, field.type)) {
    fail(
      "property '$name' of ${className()} has type ${field.type.render()}, " +
        "but the template assigns ${value.type.render()}"
    )
  }
  return IrSetFieldImpl(
    startOffset = SYNTHETIC_OFFSET,
    endOffset = SYNTHETIC_OFFSET,
    symbol = field.symbol,
    receiver = receiver,
    value = value,
    type = builtIns.unitType,
  )
}
