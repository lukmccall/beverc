package beverc.model.expr

import beverc.model.ExpressionNode
import beverc.model.ModelCreator
import beverc.model.ModelReader
import beverc.model.ModelWriter
import beverc.model.TLoopSymbol
import beverc.model.TReturnTarget
import beverc.model.TType

/** Return from the template function or from a lambda in it. */
public data class ExprReturn(val target: TReturnTarget, val value: TExpr) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(target)
    writer.write(value)
  }

  public companion object CREATOR : ModelCreator<ExprReturn> {
    override fun read(reader: ModelReader): ExprReturn =
      ExprReturn(target = reader.read(), value = reader.read())
  }
}

public data class ExprBlock(
  val statements: List<TExpr>,
  val type: TType,
  val origin: String?,
  val isComposite: Boolean,
) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.writeList(statements)
    writer.write(type)
    writer.write(origin)
    writer.write(isComposite)
  }

  public companion object CREATOR : ModelCreator<ExprBlock> {
    override fun read(reader: ModelReader): ExprBlock = ExprBlock(
      statements = reader.readList(),
      type = reader.read(),
      origin = reader.read(),
      isComposite = reader.read(),
    )
  }
}

public data class ExprBranch(val condition: TExpr, val result: TExpr, val isElse: Boolean) : ExpressionNode() {
  override fun write(writer: ModelWriter) {
    writer.write(condition)
    writer.write(result)
    writer.write(isElse)
  }

  public companion object CREATOR : ModelCreator<ExprBranch> {
    override fun read(reader: ModelReader): ExprBranch = ExprBranch(
      condition = reader.read(),
      result = reader.read(),
      isElse = reader.read(),
    )
  }
}

public data class ExprWhen(val branches: List<ExprBranch>, val type: TType, val origin: String?) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.writeList(branches)
    writer.write(type)
    writer.write(origin)
  }

  public companion object CREATOR : ModelCreator<ExprWhen> {
    override fun read(reader: ModelReader): ExprWhen = ExprWhen(
      branches = reader.readList(),
      type = reader.read(),
      origin = reader.read(),
    )
  }
}

public data class ExprLoop(
  val symbol: TLoopSymbol,
  val isDoWhile: Boolean,
  val condition: TExpr,
  val body: TExpr?,
  val origin: String?,
) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(symbol)
    writer.write(isDoWhile)
    writer.write(condition)
    writer.write(body)
    writer.write(origin)
  }

  public companion object CREATOR : ModelCreator<ExprLoop> {
    override fun read(reader: ModelReader): ExprLoop = ExprLoop(
      symbol = reader.read(),
      isDoWhile = reader.read(),
      condition = reader.read(),
      body = reader.read(),
      origin = reader.read(),
    )
  }

  val label: String? get() = symbol.label
}

public data class ExprBreak(val loop: TLoopSymbol) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(loop)
  }

  public companion object CREATOR : ModelCreator<ExprBreak> {
    override fun read(reader: ModelReader): ExprBreak = ExprBreak(loop = reader.read())
  }
}

public data class ExprContinue(val loop: TLoopSymbol) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(loop)
  }

  public companion object CREATOR : ModelCreator<ExprContinue> {
    override fun read(reader: ModelReader): ExprContinue = ExprContinue(loop = reader.read())
  }
}

public data class ExprThrow(val value: TExpr) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(value)
  }

  public companion object CREATOR : ModelCreator<ExprThrow> {
    override fun read(reader: ModelReader): ExprThrow = ExprThrow(value = reader.read())
  }
}

public data class ExprCatch(val parameter: ExprVariable, val result: TExpr) : ExpressionNode() {
  override fun write(writer: ModelWriter) {
    writer.write(parameter)
    writer.write(result)
  }

  public companion object CREATOR : ModelCreator<ExprCatch> {
    override fun read(reader: ModelReader): ExprCatch =
      ExprCatch(parameter = reader.read(), result = reader.read())
  }
}

public data class ExprTry(
  val tryResult: TExpr,
  val catches: List<ExprCatch>,
  val finallyExpression: TExpr?,
  val type: TType,
) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(tryResult)
    writer.writeList(catches)
    writer.write(finallyExpression)
    writer.write(type)
  }

  public companion object CREATOR : ModelCreator<ExprTry> {
    override fun read(reader: ModelReader): ExprTry = ExprTry(
      tryResult = reader.read(),
      catches = reader.readList(),
      finallyExpression = reader.read(),
      type = reader.read(),
    )
  }
}
