package beverc.model.expr

import beverc.model.ExpressionNode
import beverc.model.ModelCreator
import beverc.model.ModelReader
import beverc.model.ModelWriter
import beverc.model.TReturnTarget
import beverc.model.TType
import beverc.model.TValueSymbol

public enum class ExprLambdaParameterKind { EXTENSION_RECEIVER, REGULAR }

public data class ExprLambdaParameter(
  val symbol: TValueSymbol,
  val kind: ExprLambdaParameterKind,
  val type: TType,
) : ExpressionNode() {
  override fun write(writer: ModelWriter) {
    writer.write(symbol)
    writer.write(kind)
    writer.write(type)
  }

  public companion object CREATOR : ModelCreator<ExprLambdaParameter> {
    override fun read(reader: ModelReader): ExprLambdaParameter = ExprLambdaParameter(
      symbol = reader.read(),
      kind = reader.read(),
      type = reader.read(),
    )
  }

  val name: String get() = symbol.name
}

public data class ExprLambda(
  val target: TReturnTarget.Lambda,
  val parameters: List<ExprLambdaParameter>,
  val returnType: TType,
  val body: List<TExpr>,
  val type: TType,
  val origin: String?,
  val isSuspend: Boolean = false,
) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(target)
    writer.writeList(parameters)
    writer.write(returnType)
    writer.writeList(body)
    writer.write(type)
    writer.write(origin)
    writer.write(isSuspend)
  }

  public companion object CREATOR : ModelCreator<ExprLambda> {
    override fun read(reader: ModelReader): ExprLambda = ExprLambda(
      target = reader.read(),
      parameters = reader.readList(),
      returnType = reader.read(),
      body = reader.readList(),
      type = reader.read(),
      origin = reader.read(),
      isSuspend = reader.read(),
    )
  }
}
