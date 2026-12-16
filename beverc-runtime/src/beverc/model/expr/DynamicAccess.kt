package beverc.model.expr

import beverc.model.ModelCreator
import beverc.model.ModelReader
import beverc.model.ModelWriter
import beverc.model.TDynamicOp
import beverc.model.TType

/**
 * An access resolved in the target compilation. For a by-name operation, [name] must evaluate to
 * a constant string. For a handle operation, [name] identifies the captured handle.
 */
public data class ExprDynamic(
  val op: TDynamicOp,
  val name: TExpr,
  /** The dispatch receiver for members or the extension receiver for top-level extensions. */
  val receiver: TExpr?,
  /** Extension receiver of a *member* extension (the dispatch receiver is [receiver]). */
  val extensionReceiver: TExpr?,
  /** Explicit type arguments from mirror calls. An empty list requests type inference. */
  val typeArguments: List<TType>,
  /** Positional arguments and [ExprNamedArgument]s. */
  val arguments: List<TExpr>,
  val type: TType,
) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(op)
    writer.write(name)
    writer.write(receiver)
    writer.write(extensionReceiver)
    writer.writeList(typeArguments)
    writer.writeList(arguments)
    writer.write(type)
  }

  public companion object CREATOR : ModelCreator<ExprDynamic> {
    override fun read(reader: ModelReader): ExprDynamic = ExprDynamic(
      op = reader.read(),
      name = reader.read(),
      receiver = reader.read(),
      extensionReceiver = reader.read(),
      typeArguments = reader.readList(),
      arguments = reader.readList(),
      type = reader.read(),
    )
  }
}

/** `typeArgs(t1, t2)` supplies spliced [beverc.TypeRef]s as explicit type arguments in a by-name call. */
public data class ExprTypeArguments(val types: List<TExpr>) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.writeList(types)
  }

  public companion object CREATOR : ModelCreator<ExprTypeArguments> {
    override fun read(reader: ModelReader): ExprTypeArguments = ExprTypeArguments(types = reader.readList())
  }
}

/** `arg("name", value)` inside an [ExprDynamic] call. [name] is resolved like [ExprDynamic.name]. */
public data class ExprNamedArgument(val name: TExpr, val value: TExpr) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(name)
    writer.write(value)
  }

  public companion object CREATOR : ModelCreator<ExprNamedArgument> {
    override fun read(reader: ModelReader): ExprNamedArgument =
      ExprNamedArgument(name = reader.read(), value = reader.read())
  }
}
