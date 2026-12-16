package beverc.model.expr

import beverc.model.ModelCreator
import beverc.model.ModelReader
import beverc.model.ModelWriter
import beverc.model.TType

public data class ExprGetObject(val classId: String, val type: TType) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(classId)
    writer.write(type)
  }

  public companion object CREATOR : ModelCreator<ExprGetObject> {
    override fun read(reader: ModelReader): ExprGetObject =
      ExprGetObject(classId = reader.read(), type = reader.read())
  }
}

public data class ExprGetEnumEntry(val classId: String, val entryName: String, val type: TType) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(classId)
    writer.write(entryName)
    writer.write(type)
  }

  public companion object CREATOR : ModelCreator<ExprGetEnumEntry> {
    override fun read(reader: ModelReader): ExprGetEnumEntry = ExprGetEnumEntry(
      classId = reader.read(),
      entryName = reader.read(),
      type = reader.read(),
    )
  }
}

/** Static (Java) field read, e.g. `System.out`. */
public data class ExprGetField(
  val classId: String,
  val fieldName: String,
  val receiver: TExpr?,
  val type: TType,
) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(classId)
    writer.write(fieldName)
    writer.write(receiver)
    writer.write(type)
  }

  public companion object CREATOR : ModelCreator<ExprGetField> {
    override fun read(reader: ModelReader): ExprGetField = ExprGetField(
      classId = reader.read(),
      fieldName = reader.read(),
      receiver = reader.read(),
      type = reader.read(),
    )
  }
}

public data class ExprClassReference(val classType: TType, val type: TType) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(classType)
    writer.write(type)
  }

  public companion object CREATOR : ModelCreator<ExprClassReference> {
    override fun read(reader: ModelReader): ExprClassReference =
      ExprClassReference(classType = reader.read(), type = reader.read())
  }
}

public data class ExprGetClass(val argument: TExpr, val type: TType) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(argument)
    writer.write(type)
  }

  public companion object CREATOR : ModelCreator<ExprGetClass> {
    override fun read(reader: ModelReader): ExprGetClass =
      ExprGetClass(argument = reader.read(), type = reader.read())
  }
}

/** [operator] is the name of an `IrTypeOperator` constant. */
public data class ExprTypeOperator(
  val operator: String,
  val typeOperand: TType,
  val argument: TExpr,
  val type: TType,
) : TExpr() {
  override fun write(writer: ModelWriter) {
    writer.write(operator)
    writer.write(typeOperand)
    writer.write(argument)
    writer.write(type)
  }

  public companion object CREATOR : ModelCreator<ExprTypeOperator> {
    override fun read(reader: ModelReader): ExprTypeOperator = ExprTypeOperator(
      operator = reader.read(),
      typeOperand = reader.read(),
      argument = reader.read(),
      type = reader.read(),
    )
  }
}
