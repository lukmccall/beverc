package beverc.model.expr

import beverc.model.ModelCreator
import beverc.model.ModelReader
import beverc.model.ModelWriter
import beverc.model.TCallee
import beverc.model.TType

/** Function or accessor call. [arguments] follow the callee's full parameter list, including receivers. */
public data class ExprCall(
  val callee: TCallee,
  val typeArguments: List<TType>,
  val arguments: List<TExpr?>,
  val type: TType,
  val origin: String?,
) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(callee)
    writer.writeList(typeArguments)
    writer.writeList(arguments)
    writer.write(type)
    writer.write(origin)
  }

  public companion object CREATOR : ModelCreator<ExprCall> {
    override fun read(reader: ModelReader): ExprCall = ExprCall(
      callee = reader.read(),
      typeArguments = reader.readList(),
      arguments = reader.readList(),
      type = reader.read(),
      origin = reader.read(),
    )
  }
}

public data class ExprConstructorCall(
  val classId: String,
  val signature: String,
  /** Type arguments of the class followed by type arguments of the constructor itself. */
  val typeArguments: List<TType>,
  val constructorTypeArgumentsCount: Int,
  val arguments: List<TExpr?>,
  val type: TType,
  val origin: String?,
) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(classId)
    writer.write(signature)
    writer.writeList(typeArguments)
    writer.write(constructorTypeArgumentsCount)
    writer.writeList(arguments)
    writer.write(type)
    writer.write(origin)
  }

  public companion object CREATOR : ModelCreator<ExprConstructorCall> {
    override fun read(reader: ModelReader): ExprConstructorCall = ExprConstructorCall(
      classId = reader.read(),
      signature = reader.read(),
      typeArguments = reader.readList(),
      constructorTypeArgumentsCount = reader.read(),
      arguments = reader.readList(),
      type = reader.read(),
      origin = reader.read(),
    )
  }
}

public data class ExprVararg(val elements: List<TExpr>, val elementType: TType, val type: TType) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.writeList(elements)
    writer.write(elementType)
    writer.write(type)
  }

  public companion object CREATOR : ModelCreator<ExprVararg> {
    override fun read(reader: ModelReader): ExprVararg = ExprVararg(
      elements = reader.readList(),
      elementType = reader.read(),
      type = reader.read(),
    )
  }
}

/** `*array` inside an [ExprVararg]. */
public data class ExprSpread(val expression: TExpr) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(expression)
  }

  public companion object CREATOR : ModelCreator<ExprSpread> {
    override fun read(reader: ModelReader): ExprSpread = ExprSpread(expression = reader.read())
  }
}
