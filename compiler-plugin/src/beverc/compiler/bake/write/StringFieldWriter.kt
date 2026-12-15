package beverc.compiler.bake.write

import beverc.compiler.bake.value.Leaf
import beverc.compiler.bake.value.Value
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isNullable
import org.jetbrains.kotlin.ir.types.isString

/** A `String` or `String?` field: a string constant. */
internal data object StringFieldWriter : FieldWriter<String>(String::class.java) {
  override fun write(value: String, expected: IrType, context: FieldContext): Value {
    val builtIns = context.environment.builtIns
    val fits = expected.isString() || (expected.isNullable() && expected.classOrNull == builtIns.stringClass)
    context.check(fits, value)
    return Leaf(builtIns.stringType) { s, e -> IrConstImpl.string(s, e, builtIns.stringType, value) }
  }
}
