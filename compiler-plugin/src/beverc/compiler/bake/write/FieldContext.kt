package beverc.compiler.bake.write

import beverc.compiler.bake.BakeSite
import beverc.compiler.bake.value.Value
import beverc.compiler.bake.write.FieldWriter.Companion.writeField
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.isSubclassOf

/**
 * Where a [FieldWriter] writes: the [parameter] of the constructor of [owner] that takes the field (for messages), and
 * the [writer] of the nodes the field holds. The elements of a list field are written in the same context.
 */
internal class FieldContext(
  val site: BakeSite,
  val writer: ValueWriter,
  private val owner: IrClass,
  private val parameter: IrValueParameter,
) {
  /** The value of [field], for a parameter of type [expected]. */
  fun field(field: Any?, expected: IrType): Value {
    return writeField(field, expected, this)
  }

  /** Fails when [value] does not [fit][fits] the parameter. */
  fun check(fits: Boolean, value: Any?) {
    if (!fits) {
      site.mismatch("$where cannot take ${value?.javaClass?.name ?: "null"}")
    }
  }

  /** Whether a value of type [actual] fits a parameter of type [expected]. */
  fun fits(actual: IrType, expected: IrType): Boolean {
    val actualClass = actual.classOrNull?.owner ?: return false
    val expectedClass = expected.classOrNull?.owner ?: return false
    return actualClass.isSubclassOf(expectedClass)
  }

  fun mismatch(message: String): Nothing = site.mismatch("$where: $message")

  private val where: String
    get() = "${owner.name}(${parameter.name})"
}
