package beverc.model

/**
 * Minimal S-expression format used to render template models (see [ModelNode.render]).
 *  - atoms: bare symbols (`call`, `true`, `12`) or quoted strings (`"kotlin/String"`)
 *  - lists: `(head item item ...)`
 */
internal sealed class SNode {
  data class Atom(val text: String, val quoted: Boolean) : SNode()
  data class SList(val items: List<SNode>) : SNode()
}

internal object SExpr {
  private const val MAX_LINE = 100

  fun compact(node: SNode): String = StringBuilder().also { writeCompact(node, it) }.toString()

  fun pretty(node: SNode): String = StringBuilder().also { writePretty(node, it, 0) }.toString()

  private fun writeCompact(node: SNode, out: StringBuilder) {
    when (node) {
      is SNode.Atom -> writeAtom(node, out)
      is SNode.SList -> {
        out.append('(')
        node.items.forEachIndexed { i, item ->
          if (i > 0) out.append(' ')
          writeCompact(item, out)
        }
        out.append(')')
      }
    }
  }

  private fun writePretty(node: SNode, out: StringBuilder, indent: Int) {
    val flat = compact(node)
    if (node is SNode.Atom || flat.length + indent <= MAX_LINE) {
      out.append(flat)
      return
    }
    node as SNode.SList
    out.append('(')
    // Keep the head and leading atoms on the first line, put nested lists on their own lines.
    var i = 0
    while (i < node.items.size && node.items[i] is SNode.Atom) {
      if (i > 0) out.append(' ')
      writeAtom(node.items[i] as SNode.Atom, out)
      i++
    }
    while (i < node.items.size) {
      out.append('\n')
      repeat(indent + 2) { out.append(' ') }
      writePretty(node.items[i], out, indent + 2)
      i++
    }
    out.append(')')
  }

  private fun writeAtom(atom: SNode.Atom, out: StringBuilder) {
    if (!atom.quoted) {
      out.append(atom.text)
      return
    }
    out.append('"')
    for (c in atom.text) {
      when {
        c == '"' -> out.append("\\\"")
        c == '\\' -> out.append("\\\\")
        c == '\n' -> out.append("\\n")
        c == '\r' -> out.append("\\r")
        c == '\t' -> out.append("\\t")
        c < ' ' -> out.append("\\u").append(c.code.toString(16).padStart(4, '0'))
        else -> out.append(c)
      }
    }
    out.append('"')
  }
}
