package beverc.model

import beverc.model.expr.TExpr

/** A value visible in the template body: the receiver or a [TValueSymbol]. */
public sealed class TValueRef : ModelNode {
  /** The template's extension receiver (the dispatch receiver when generated as a member). */
  public data object Receiver : TValueRef(), ModelCreator<Receiver> {
    override fun write(writer: ModelWriter) {}

    override fun read(reader: ModelReader): Receiver = this
  }
}

/**
 * A declared value: a template parameter ([TParameter]), a local ([TExpr.Variable]), a lambda parameter
 * ([TExpr.LambdaParameter]) or the parameter of an unrolled block. The declaration and its uses hold this same object.
 */
public class TValueSymbol(public val name: String) : TValueRef(), ModelSymbol {
  override fun write(writer: ModelWriter) {
    writer.write(name)
  }

  public companion object CREATOR : ModelCreator<TValueSymbol> {
    override fun read(reader: ModelReader): TValueSymbol = TValueSymbol(name = reader.read())
  }

  override fun toString(): String = "TValueSymbol($name)"
}

/** A loop: the [TExpr.Loop] and the [TExpr.Break]s and [TExpr.Continue]s that leave it hold this same object. */
public class TLoopSymbol(public val label: String?) : ModelSymbol {
  override fun write(writer: ModelWriter) {
    writer.write(label)
  }

  public companion object CREATOR : ModelCreator<TLoopSymbol> {
    override fun read(reader: ModelReader): TLoopSymbol = TLoopSymbol(label = reader.read())
  }

  override fun toString(): String = "TLoopSymbol($label)"
}

/** What a [TExpr.Return] returns from. */
public sealed class TReturnTarget : ModelNode {
  /** The template function itself. */
  public data object Template : TReturnTarget(), ModelCreator<Template> {
    override fun write(writer: ModelWriter) {}

    override fun read(reader: ModelReader): Template = this
  }

  /** A lambda: the [TExpr.Lambda] and the `return@label`s in it hold this same object. */
  public class Lambda : TReturnTarget(), ModelSymbol {
    override fun write(writer: ModelWriter) {}

    public companion object CREATOR : ModelCreator<Lambda> {
      override fun read(reader: ModelReader): Lambda = Lambda()
    }

    override fun toString(): String = "TReturnTarget.Lambda"
  }
}

public enum class TAccessor { FUNCTION, GETTER, SETTER }

/** Symbolic reference to a callable that is re-resolved in the target compilation. */
public sealed class TCallee : ModelNode {
  /**
   * A function or property accessor.
   * @property packageFqName e.g. `kotlin.collections`
   * @property className relative class name (`Outer.Inner`) for members, `null` for top-level callables
   * @property signature see `beverc.ir.IrSignatures`; disambiguates overloads
   */
  public data class Callable(
    val packageFqName: String,
    val className: String?,
    val name: String,
    val accessor: TAccessor,
    val signature: String,
  ) : TCallee() {
    override fun write(writer: ModelWriter) {
      writer.write(packageFqName)
      writer.write(className)
      writer.write(name)
      writer.write(accessor)
      writer.write(signature)
    }

    public companion object CREATOR : ModelCreator<Callable> {
      override fun read(reader: ModelReader): Callable = Callable(
        packageFqName = reader.read(),
        className = reader.read(),
        name = reader.read(),
        accessor = reader.read(),
        signature = reader.read(),
      )
    }
  }

  /** An IR builtin operator (`EQEQ`, `less`, `CHECK_NOT_NULL`, ...) from `kotlin.internal.ir`. */
  public data class Builtin(val name: String, val signature: String) : TCallee() {
    override fun write(writer: ModelWriter) {
      writer.write(name)
      writer.write(signature)
    }

    public companion object CREATOR : ModelCreator<Builtin> {
      override fun read(reader: ModelReader): Builtin =
        Builtin(name = reader.read(), signature = reader.read())
    }
  }
}
