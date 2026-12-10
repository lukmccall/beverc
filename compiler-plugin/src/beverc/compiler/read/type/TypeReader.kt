package beverc.compiler.read.type

import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.fail
import beverc.model.TType
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.symbols.IrClassifierSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.util.render

/**
 * Reads one kind of IR type, by its classifier [S], into its [TType]. The [TypeContext] holds the type parameters in
 * scope; the reader reads the type arguments with it.
 *
 * A type is not an [IrElement] (and a [TType] is not a `TExpr`), and signatures have types outside of any body, so
 * types have readers of their own, next to the [ElementReader]s.
 */
internal abstract class TypeReader<S : IrClassifierSymbol>(val symbolClass: Class<S>) {
  /** Whether this reader reads the types of [classifier] (one of [symbolClass]). */
  open fun accepts(classifier: S): Boolean = true

  abstract fun read(type: IrSimpleType, classifier: S, at: IrElement, context: TypeContext): TType

  /** Whether [classifier] is one of [symbolClass] this reader [accepts]. */
  fun acceptsAny(classifier: IrClassifierSymbol): Boolean =
    symbolClass.isInstance(classifier) && accepts(symbolClass.cast(classifier))

  /** Reads [type], whose classifier must be one this reader [accepts]. */
  fun readAny(type: IrSimpleType, at: IrElement, context: TypeContext): TType =
    read(type, symbolClass.cast(type.classifier), at, context)

  companion object {
    /**
     * Every type a template or a shape can use, and the model type it becomes. The first reader that accepts the
     * classifier reads the type.
     */
    val ALL: List<TypeReader<*>> = listOf(
      ThisTypeReader,           // beverc.This, a mirror of `This`   → This
      MirrorTypeReader,         // a named mirror                    → Named
      DynamicTypeReader,        // beverc.Dynamic                    → Dynamic
      HandleTypeReader,         // FunctionRef, ExprRef, ...         → Class (without type arguments)
      ClassTypeReader,          // any other class                   → Class
      TypeParameterTypeReader,  // a type parameter in scope         → TypeParameter
    )

    /** The model of [type], used at [at]. */
    fun readType(type: IrType, at: IrElement, context: TypeContext): TType {
      val simple = type as? IrSimpleType ?: fail(at, "type ${type.render()}")
      val reader = ALL.firstOrNull { it.acceptsAny(simple.classifier) } ?: fail(at, "type ${type.render()}")
      return reader.readAny(simple, at, context)
    }
  }
}
