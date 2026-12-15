package beverc.compiler.bake.write

import beverc.compiler.bake.value.ListOf
import beverc.compiler.bake.value.Value
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.typeOrNull
import org.jetbrains.kotlin.ir.types.typeWith

/** A `List` field: its elements, each written for the list's element type. */
internal data object ListFieldWriter : FieldWriter<List<*>>(List::class.java) {
  override fun write(value: List<*>, expected: IrType, context: FieldContext): Value {
    val builtIns = context.environment.builtIns
    context.check(expected.classOrNull == builtIns.listClass, value)
    val elementType = (expected as IrSimpleType).arguments.single().typeOrNull ?: builtIns.anyNType
    val elements = value.mapTo(ArrayList()) { context.field(it, elementType) }
    return ListOf(builtIns.listClass.typeWith(elementType), elementType, elements)
  }
}
