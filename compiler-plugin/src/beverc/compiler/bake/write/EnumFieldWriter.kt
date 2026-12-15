package beverc.compiler.bake.write

import beverc.compiler.bake.value.Leaf
import beverc.compiler.bake.value.Value
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.expressions.impl.IrGetEnumValueImpl
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.util.defaultType

/** An enum field: its entry in the enum class, as the plugin module sees it. */
internal data object EnumFieldWriter : FieldWriter<Enum<*>>(Enum::class.java) {
  override fun write(value: Enum<*>, expected: IrType, context: FieldContext): Value {
    val irClass = context.environment.irClass(value.declaringJavaClass)
    val entry = irClass.declarations.filterIsInstance<IrEnumEntry>().singleOrNull { it.name.asString() == value.name }
      ?: context.environment.mismatch("enum entry ${irClass.name}.${value.name} not found")
    val type = irClass.defaultType
    context.check(context.fits(type, expected), value)
    return Leaf(type) { s, e -> IrGetEnumValueImpl(s, e, type, entry.symbol) }
  }
}
