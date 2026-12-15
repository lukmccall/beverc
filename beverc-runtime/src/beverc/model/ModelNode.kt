package beverc.model

/**
 * A node of the template model.
 *
 * The model goes through three forms: the beverc compiler plugin reads the IR of a `@Template` function or `@Shape`
 * class (the input AST) into model nodes (the domain AST), then bakes the nodes into the plugin's bytecode as the code
 * that constructs them again. Each node describes itself once, in [write]: its tag and its constructor arguments. The
 * baking (in the compiler plugin) is a [ModelWriter] of that description.
 */
public sealed interface ModelNode {
  /**
   * Describes this node to [writer]: `writer.node(this, tag, fields...)`, with the fields in the order of the
   * parameters of the class's primary constructor. The baked code calls that constructor with them.
   */
  public fun <R> write(writer: ModelWriter<R>): R
}

/**
 * A node that other nodes refer to: a declaration and its uses hold the same object, and symbols are compared by
 * identity. A symbol has only plain fields (no child nodes), so a model is a tree whose nodes may share symbols.
 */
public sealed interface ModelSymbol : ModelNode

/** Turns [ModelNode]s into some [R], such as the code that constructs them. */
public interface ModelWriter<R> {
  /**
   * The [node], with its [tag] and its [fields]: the arguments of its primary constructor, in order. A field is a
   * [ModelNode], a list of fields, a `String`, an `Int`, a `Boolean`, an enum entry or `null`.
   */
  public fun node(node: ModelNode, tag: String, vararg fields: Any?): R
}
