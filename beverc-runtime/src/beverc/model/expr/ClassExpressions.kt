package beverc.model.expr

import beverc.model.TType
import kotlinx.serialization.Serializable

@Serializable
public data class ExprGetObject(
  val classId: String,
  val type: TType
) : TExpr()

@Serializable
public data class ExprGetEnumEntry(
  val classId: String,
  val entryName: String,
  val type: TType
) : TExpr()

/** Static (Java) field read, e.g. `System.out`. */
@Serializable
public data class ExprGetField(
  val classId: String,
  val fieldName: String,
  val receiver: TExpr?,
  val type: TType,
) : TExpr()

@Serializable
public data class ExprClassReference(
  val classType: TType,
  val type: TType
) : TExpr()

@Serializable
public data class ExprGetClass(
  val argument: TExpr,
  val type: TType
) : TExpr()

/** [operator] is the name of an `IrTypeOperator` constant. */
@Serializable
public data class ExprTypeOperator(
  val operator: String,
  val typeOperand: TType,
  val argument: TExpr,
  val type: TType,
) : TExpr()
