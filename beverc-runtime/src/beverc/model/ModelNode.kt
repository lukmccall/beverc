package beverc.model

import java.util.IdentityHashMap

/**
 * A node of the template model.
 *
 * The model goes through three forms: the beverc compiler plugin reads the IR of a `@Template` function or `@Shape`
 * class (the input AST) into model nodes (the domain AST), then bakes the nodes into the plugin's bytecode as the code
 * that constructs them again. Each node describes itself once, in [write]: its tag and its constructor arguments. The
 * rendering ([render]) and the baking (in the compiler plugin) are [ModelWriter]s of that description.
 */
public sealed interface ModelNode {
  /**
   * Describes this node to [writer]: `writer.node(this, tag, fields...)`, with the fields in the order of the
   * parameters of the class's primary constructor. The baked code calls that constructor with them.
   */
  public fun <R> write(writer: ModelWriter<R>): R

  /** A readable, deterministic rendering of this node as an S-expression. Useful in tests and for debugging. */
  public fun render(compact: Boolean = false): String =
    write(SExprWriter()).let { if (compact) SExpr.compact(it) else SExpr.pretty(it) }
}

/**
 * A node that other nodes refer to: a declaration and its uses hold the same object, and symbols are compared by
 * identity. A symbol has only plain fields (no child nodes), so a model is a tree whose nodes may share symbols.
 */
public sealed interface ModelSymbol : ModelNode

/** Turns [ModelNode]s into some [R]: a rendering, or code. */
public interface ModelWriter<R> {
  /**
   * The [node], with its [tag] and its [fields]: the arguments of its primary constructor, in order. A field is a
   * [ModelNode], a list of fields, a `String`, an `Int`, a `Boolean`, an enum entry or `null`.
   */
  public fun node(node: ModelNode, tag: String, vararg fields: Any?): R
}

/**
 * Renders a node as `(tag field ...)`; a node without fields is its bare tag, `null` is `_`. A [ModelSymbol] gets a
 * number in the order of first appearance, `(value#1 "x")`, so its declaration and its uses can be matched.
 */
internal class SExprWriter : ModelWriter<SNode> {
  private val numbers = IdentityHashMap<ModelSymbol, Int>()

  override fun node(node: ModelNode, tag: String, vararg fields: Any?): SNode {
    val head = if (node is ModelSymbol) "$tag#${numbers.getOrPut(node) { numbers.size + 1 }}" else tag
    return if (fields.isEmpty()) SNode.Atom(head, quoted = false)
    else SNode.SList(listOf(SNode.Atom(head, quoted = false)) + fields.map(::field))
  }

  private fun field(value: Any?): SNode = when (value) {
    null -> SNode.Atom("_", quoted = false)
    is ModelNode -> value.write(this)
    is List<*> -> SNode.SList(value.map(::field))
    is String -> SNode.Atom(value, quoted = true)
    is Enum<*> -> SNode.Atom(value.name, quoted = false)
    is Int, is Boolean -> SNode.Atom(value.toString(), quoted = false)
    else -> error("Not a model field: ${value.javaClass.name}")
  }
}
