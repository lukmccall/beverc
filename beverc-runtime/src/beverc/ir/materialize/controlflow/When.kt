package beverc.ir.materialize.controlflow

import beverc.ir.materialize.MaterializeContext
import beverc.ir.materialize.expr
import beverc.ir.materialize.type
import beverc.model.TType
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.expressions.IrBranch
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrBranchImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrElseBranchImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrWhenImpl
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.isNullableNothing
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET as OFFSET

/**
 * Skip unreachable branches before resolving their bodies. A guarded call may only exist
 * on targets where its condition holds. The first constant true condition ends the search.
 */
internal fun MaterializeContext.materializeWhen(node: TExpr.When): IrExpression {
  val branches = mutableListOf<IrBranch>()
  for (branch in node.branches) {
    val condition = expr(branch.condition)
    val constant = (condition as? IrConst)?.value as? Boolean
    if (constant == false) continue

    val result = expr(branch.result)
    if (constant == true && branches.isEmpty()) return result
    if (constant == true || branch.isElse) {
      branches += IrElseBranchImpl(OFFSET, OFFSET, condition, result)
      break
    }
    branches += IrBranchImpl(OFFSET, OFFSET, condition, result)
  }
  if (branches.isEmpty()) return IrBlockImpl(OFFSET, OFFSET, builtIns.unitType, null, emptyList())
  val inferred = if (node.type is TType.Dynamic) commonType(branches) else null
  return IrWhenImpl(OFFSET, OFFSET, inferred ?: type(node.type), origin(node.origin), branches)
}

/** Keep a shared concrete type for dynamic results. A throw contributes no type and null adds nullability. */
private fun commonType(branches: List<IrBranch>): IrType? {
  val types = branches.map { it.result.type }
  val common = types.filterNot { it.isNothing() || it.isNullableNothing() }
    .map { it.makeNotNull() }
    .distinct()
    .singleOrNull() ?: return null
  return if (types.any { it.isMarkedNullable() }) common.makeNullable() else common
}
