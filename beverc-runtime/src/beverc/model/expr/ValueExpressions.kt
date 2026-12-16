package beverc.model.expr

import beverc.model.ModelCreator
import beverc.model.ModelReader
import beverc.model.ModelWriter
import beverc.model.TConstKind
import beverc.model.TType
import beverc.model.TValueRef
import beverc.model.TValueSymbol

public data class ExprConst(val kind: TConstKind, val value: String?, val type: TType) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(kind)
    writer.write(value)
    writer.write(type)
  }

  public companion object CREATOR : ModelCreator<ExprConst> {
    override fun read(reader: ModelReader): ExprConst = ExprConst(
      kind = reader.read(),
      value = reader.read(),
      type = reader.read(),
    )
  }
}

public data class ExprGetValue(val ref: TValueRef) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(ref)
  }

  public companion object CREATOR : ModelCreator<ExprGetValue> {
    override fun read(reader: ModelReader): ExprGetValue = ExprGetValue(ref = reader.read())
  }
}

public data class ExprSetValue(val ref: TValueRef, val value: TExpr, val origin: String?) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(ref)
    writer.write(value)
    writer.write(origin)
  }

  public companion object CREATOR : ModelCreator<ExprSetValue> {
    override fun read(reader: ModelReader): ExprSetValue = ExprSetValue(
      ref = reader.read(),
      value = reader.read(),
      origin = reader.read(),
    )
  }
}

/** Declaration of a local variable. Only valid as a statement. */
public data class ExprVariable(
  val symbol: TValueSymbol,
  val type: TType,
  val isVar: Boolean,
  val origin: String?,
  val initializer: TExpr?,
) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(symbol)
    writer.write(type)
    writer.write(isVar)
    writer.write(origin)
    writer.write(initializer)
  }

  public companion object CREATOR : ModelCreator<ExprVariable> {
    override fun read(reader: ModelReader): ExprVariable = ExprVariable(
      symbol = reader.read(),
      type = reader.read(),
      isVar = reader.read(),
      origin = reader.read(),
      initializer = reader.read(),
    )
  }

  val name: String get() = symbol.name
}

public data class ExprStringConcat(val arguments: List<TExpr>, val type: TType) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.writeList(arguments)
    writer.write(type)
  }

  public companion object CREATOR : ModelCreator<ExprStringConcat> {
    override fun read(reader: ModelReader): ExprStringConcat =
      ExprStringConcat(arguments = reader.readList(), type = reader.read())
  }
}
