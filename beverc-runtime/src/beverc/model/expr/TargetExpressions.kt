package beverc.model.expr

import beverc.model.ModelCreator
import beverc.model.ModelReader
import beverc.model.ModelWriter
import beverc.model.TParameterInfo
import beverc.model.TTargetInfo
import beverc.model.TValueSymbol

/**
 * `receiver.forEachProperty { name, value -> body }` runs [body] once per property when applied.
 * The lambda parameters are the locals [name] and [value]. The body has no trailing `return`.
 */
public data class ExprForEachProperty(
  val receiver: TExpr,
  val name: TValueSymbol,
  val value: TValueSymbol,
  val body: List<TExpr>,
) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(receiver)
    writer.write(name)
    writer.write(value)
    writer.writeList(body)
  }

  public companion object CREATOR : ModelCreator<ExprForEachProperty> {
    override fun read(reader: ModelReader): ExprForEachProperty = ExprForEachProperty(
      receiver = reader.read(),
      name = reader.read(),
      value = reader.read(),
      body = reader.readList(),
    )
  }
}

/** `forEachParameter { p -> body }` runs [body] once per regular [parameter]. */
public data class ExprForEachParameter(val parameter: TValueSymbol, val body: List<TExpr>) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(parameter)
    writer.writeList(body)
  }

  public companion object CREATOR : ModelCreator<ExprForEachParameter> {
    override fun read(reader: ModelReader): ExprForEachParameter =
      ExprForEachParameter(parameter = reader.read(), body = reader.readList())
  }
}

/** `mapParameters` supplies one argument per regular parameter in a by-name call. */
public data class ExprMapParameters(
  val parameter: TValueSymbol,
  val statements: List<TExpr>,
  val result: TExpr,
) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(parameter)
    writer.writeList(statements)
    writer.write(result)
  }

  public companion object CREATOR : ModelCreator<ExprMapParameters> {
    override fun read(reader: ModelReader): ExprMapParameters = ExprMapParameters(
      parameter = reader.read(),
      statements = reader.readList(),
      result = reader.read(),
    )
  }
}

/** A member of [beverc.targetFunction] describes the function the template is applied to. */
public data class ExprTargetInfo(val op: TTargetInfo, val argument: TExpr?) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(op)
    writer.write(argument)
  }

  public companion object CREATOR : ModelCreator<ExprTargetInfo> {
    override fun read(reader: ModelReader): ExprTargetInfo =
      ExprTargetInfo(op = reader.read(), argument = reader.read())
  }
}

/** A member of a [beverc.TemplateParameter] (`p.name`, `p.value`, `p.hasAnnotation("...")`, ...). */
public data class ExprParameterInfo(
  val parameter: TValueSymbol,
  val op: TParameterInfo,
  val argument: TExpr?,
) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(parameter)
    writer.write(op)
    writer.write(argument)
  }

  public companion object CREATOR : ModelCreator<ExprParameterInfo> {
    override fun read(reader: ModelReader): ExprParameterInfo = ExprParameterInfo(
      parameter = reader.read(),
      op = reader.read(),
      argument = reader.read(),
    )
  }
}
