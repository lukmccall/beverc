package beverc.model

import kotlinx.serialization.Serializable

/**
 * A node in a template or class shape captured by the compiler plugin.
 * The baked format stores fields in declaration order. Polymorphic values include the concrete type name.
 */
@Serializable
public sealed interface ModelNode

/** Base for expressions and their parts (branches, catches and lambda parameters) in [beverc.model.expr]. */
@Serializable
public abstract class ExpressionNode internal constructor() : ModelNode

/**
 * A node that other nodes refer to: a declaration and its uses hold the same object, and symbols are compared by
 * identity. A symbol has only plain fields (no child nodes), so a model is a tree whose nodes may share symbols.
 */
@Serializable
public sealed interface ModelSymbol : ModelNode
