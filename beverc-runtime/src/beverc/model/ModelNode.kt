package beverc.model

/** A node in a template or class shape captured by the compiler plugin. */
public sealed interface ModelNode {
  /** Writes every field, including nulls, in the order that this node's [ModelCreator] reads them. */
  public fun write(writer: ModelWriter)
}

/** Base for expressions and their parts (branches, catches and lambda parameters) in [beverc.model.expr]. */
public abstract class ExpressionNode internal constructor() : ModelNode

/**
 * A node that other nodes refer to: a declaration and its uses hold the same object, and symbols are compared by
 * identity. A symbol has only plain fields (no child nodes), so a model is a tree whose nodes may share symbols.
 */
public sealed interface ModelSymbol : ModelNode
