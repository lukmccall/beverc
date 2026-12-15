package beverc.compiler.bake.value

import beverc.compiler.bake.ModelBaker.Companion.MAX_NODES_PER_FUNCTION
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.types.IrType

/**
 * A model value before it becomes IR: the expression that constructs it, of [type]. [split] moves large subtrees into
 * helper functions, then [emit] builds the IR.
 */
internal sealed class Value(val type: IrType) {
  /** The number of values the expression constructs. A split value costs one: the call of its helper. */
  var cost: Int = 1
    protected set

  /** The values the expression constructs directly, which [split] can replace. `null` when the value has none. */
  protected open val children: MutableList<Value>? get() = null

  /** What the expression costs besides its [children]: its own call. */
  protected open val overhead: Int get() = 1

  /** The expression that constructs the value, in [context]. */
  abstract fun emit(context: EmitContext): IrExpression

  /**
   * Moves the largest subtrees (bottom up) into helper functions until each function constructs at most [limit]
   * values. Updates the [cost]s.
   */
  fun split(limit: Int = MAX_NODES_PER_FUNCTION) {
    val children = children ?: return
    children.forEach { it.split() }
    updateCost()
    while (cost > limit) {
      val largest = children.indices.filter { children[it].cost > 1 }.maxByOrNull { children[it].cost } ?: break
      cost -= children[largest].cost - 1
      children[largest] = Split(children[largest])
    }
  }

  protected fun updateCost() {
    cost = overhead + children.orEmpty().sumOf { it.cost }
  }
}
