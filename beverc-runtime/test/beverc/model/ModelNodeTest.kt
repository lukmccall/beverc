package beverc.model

import beverc.BevercInternalApi
import beverc.internal.decodeModel
import beverc.internal.encodeModel
import beverc.model.expr.TExpr
import java.util.IdentityHashMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(BevercInternalApi::class)
class ModelNodeTest {
  private val string = TType.Class("kotlin/String", emptyList(), isNullable = false)
  private val int = TType.Class("kotlin/Int", listOf(TTypeArgument.Star), isNullable = true)
  private val unit = TType.Class("kotlin/Unit", emptyList(), isNullable = false)

  private fun template(body: List<TExpr>) = FunctionTemplate(
    name = "t",
    visibility = TVisibility.PUBLIC,
    isOperator = false,
    isInfix = true,
    typeParameters = listOf(TTypeParameter("T", TVariance.OUT, isReified = false, bounds = listOf(TType.This(true)))),
    receiverType = TType.This(isNullable = false),
    parameters = listOf(
      TParameter(TValueSymbol("label"), string, isSplice = true, null, false, false, null),
      TParameter(
        TValueSymbol("count"), int, isSplice = false, string, true, false, TExpr.Const(TConstKind.INT, "3", int),
      ),
    ),
    returnType = TType.Class(
      "kotlin/collections/Map",
      listOf(TTypeArgument.Star, TTypeArgument.Projection(TVariance.IN, TType.TypeParameter(0, true))),
      isNullable = true,
    ),
    body = TExpr.Block(body, unit, origin = "BODY", isComposite = false),
    isLambda = true,
  )

  /** One node of each expression kind, with distinct field values. */
  private val expressions: List<TExpr> = run {
    val x = TValueSymbol("x")
    val value = TExpr.GetValue(x)
    val variable = TExpr.Variable(x, string, isVar = true, origin = "VAR", initializer = TExpr.GetValue(TValueRef.Receiver))
    val loop = TLoopSymbol("outer")
    val lambda = TReturnTarget.Lambda()
    listOf(
      variable,
      TExpr.GetValue(TValueRef.Receiver),
      TExpr.SetValue(x, value, "EQ"),
      TExpr.Call(
        TCallee.Callable("kotlin", "String", "plus", TAccessor.GETTER, "0|rkotlin/Any"),
        listOf(int), listOf(value, null), string, "PLUS",
      ),
      TExpr.Call(TCallee.Builtin("EQEQ", "0|r*,r*"), emptyList(), listOf(value, value), int, null),
      TExpr.ConstructorCall("a/B", "1|r#T", listOf(string, int), 1, listOf(value), int, "NEW"),
      TExpr.GetObject("a/O", string),
      TExpr.GetEnumEntry("a/E", "ENTRY", int),
      TExpr.GetField("java/lang/System", "out", value, string),
      TExpr.ClassReference(string, int),
      TExpr.GetClass(value, int),
      TExpr.Return(lambda, value),
      TExpr.When(listOf(TExpr.Branch(value, variable, isElse = true)), string, "IF"),
      TExpr.StringConcat(listOf(value), string),
      TExpr.TypeOperator("CAST", string, value, int),
      TExpr.Loop(loop, isDoWhile = true, value, variable, "WHILE"),
      TExpr.Break(loop),
      TExpr.Continue(TLoopSymbol(null)),
      TExpr.Throw(value),
      TExpr.Try(value, listOf(TExpr.Catch(variable, value)), variable, string),
      TExpr.Vararg(listOf(value, TExpr.Spread(value)), string, int),
      TExpr.Lambda(
        lambda, listOf(TExpr.LambdaParameter(TValueSymbol("it"), TExpr.LambdaParameterKind.EXTENSION_RECEIVER, string)),
        int, listOf(TExpr.Return(lambda, value)), string, "LAMBDA", isSuspend = true,
      ),
      TExpr.Dynamic(
        TDynamicOp.CALL_MEMBER, TExpr.Const(TConstKind.STRING, "name", string), value, variable,
        listOf(TType.Dynamic(true)),
        listOf(TExpr.NamedArgument(variable, value), TExpr.TypeArguments(listOf(value))), TType.Dynamic(false),
      ),
      TExpr.ForEachProperty(value, TValueSymbol("name"), TValueSymbol("value"), listOf(variable)),
      TExpr.ForEachParameter(TValueSymbol("p"), listOf(value)),
      TExpr.MapParameters(TValueSymbol("p"), listOf(variable), value),
      TExpr.TargetInfo(TTargetInfo.HAS_ANNOTATION, value),
      TExpr.ParameterInfo(TValueSymbol("p"), TParameterInfo.IS_SUBTYPE_OF, variable),
      TExpr.Block(listOf(value), int, null, isComposite = true),
    )
  }

  private val shape = run {
    val r = TType.TypeParameter(0, isNullable = false)
    ClassShape(
      name = "CodecShape",
      kind = TClassKind.CLASS,
      visibility = TVisibility.PRIVATE,
      isOpen = true,
      typeParameters = listOf(TTypeParameter("R", TVariance.INVARIANT, isReified = true, bounds = emptyList())),
      supertypes = listOf(
        TType.Named("com.example.Codec", listOf(TTypeArgument.Projection(TVariance.INVARIANT, r)), false),
      ),
      constructors = listOf(ConstructorShape(TVisibility.PROTECTED, isPrimary = true, emptyList())),
      members = listOf(
        MemberShape.Property("name", TVisibility.PUBLIC, TModality.ABSTRACT, isOverride = true, string, isVar = false),
        MemberShape.Function(
          "decode", TVisibility.INTERNAL, TModality.OPEN, isOverride = false, isOperator = true, isInfix = false,
          isExternal = true, receiverType = TType.This(isNullable = true),
          parameters = listOf(TParameter(TValueSymbol("values"), string, isSplice = false, int, false, true, null)),
          returnType = r,
        ),
      ),
    )
  }

  /**
   * Reproduces the original version 1 decoder for compatibility tests. Invoking the primary constructor
   * independently of [ModelCreator] catches changes to the field order even if both read and write change.
   */
  private class Rebuild {
    private val symbols = IdentityHashMap<ModelSymbol, ModelNode>()

    fun rebuild(node: ModelNode): ModelNode {
      if (node is ModelSymbol) return symbols.getOrPut(node) { construct(node) }
      return construct(node)
    }

    private fun construct(node: ModelNode): ModelNode {
      val fields = node.recordedFields()
      if (fields.isEmpty() && node.javaClass.fields.any { it.name == "INSTANCE" }) return node
      val arguments = fields.map(::field).toTypedArray()
      val constructor = node.javaClass.constructors
        .singleOrNull { !it.isSynthetic && it.parameterCount == arguments.size }
        ?: error("${node.javaClass.name} has no constructor of ${arguments.size} parameters: `write` misses a field")
      return constructor.newInstance(*arguments) as ModelNode
    }

    private fun field(value: Any?): Any? = when (value) {
      is ModelNode -> rebuild(value)
      is List<*> -> value.map(::field)
      else -> value
    }
  }

  /** Compare node types, ordered fields and symbol sharing independently of the binary codec. */
  private fun structure(node: ModelNode): Any? {
    val numbers = IdentityHashMap<ModelSymbol, Int>()
    fun field(value: Any?): Any? = when (value) {
      is ModelNode -> {
        val symbol = if (value is ModelSymbol) numbers.getOrPut(value) { numbers.size } else null
        listOf(value.javaClass, symbol) + value.recordedFields().map(::field)
      }
      is List<*> -> value.map(::field)
      else -> value
    }
    return field(node)
  }

  @Test
  fun `each node writes its constructor arguments in order`() {
    for (node in listOf(template(expressions), shape) + expressions) {
      val rebuilt = Rebuild().rebuild(node)
      assertEquals(node.javaClass, rebuilt.javaClass)
      assertEquals(structure(node), structure(rebuilt), "rebuilt ${node.javaClass.simpleName}")
    }
  }

  @Test
  fun `a symbol is shared, not copied`() {
    val loop = TLoopSymbol("outer")
    val unit = TExpr.GetObject("kotlin/Unit", unit)
    val node = TExpr.Loop(loop, isDoWhile = false, unit, TExpr.Break(loop), null)
    val rebuilt = Rebuild().rebuild(node) as TExpr.Loop
    assertSame(rebuilt.symbol, (rebuilt.body as TExpr.Break).loop)
    assertEquals(listOf(loop, false, unit, TExpr.Break(loop), null), node.recordedFields())
  }

  @Test
  fun `each node decodes to what it encodes`() {
    for (node in listOf(template(expressions), shape) + expressions) {
      val decoded = decodeModel(*encodeModel(node).toTypedArray())
      assertEquals(node.javaClass, decoded.javaClass)
      assertEquals(structure(node), structure(decoded), "decoded ${node.javaClass.simpleName}")
    }
  }

  @Test
  fun `expressions keep the encoding of templates baked before the TExpr split`() {
    val node = TExpr.GetValue(TValueRef.Receiver)
    // The string constant emitted by the compiler plugin when GetValue was a nested class.
    val chunk = "\u0002\u0003\u000fUFyqs%HfuWbmvf\u0013UWbmvfSfg%Sfdfjwfs\u0008\u0001\u0002\u0008\u0002\u0001"
    assertEquals(node, decodeModel(chunk))
    assertEquals(listOf(chunk), encodeModel(node))
  }

  @Test
  fun `a decoded symbol is shared, not copied`() {
    val loop = TLoopSymbol("outer")
    val node = TExpr.Loop(loop, isDoWhile = false, TExpr.GetObject("kotlin/Unit", unit), TExpr.Break(loop), null)
    val decoded = decodeModel(*encodeModel(node).toTypedArray()) as TExpr.Loop
    assertSame(decoded.symbol, (decoded.body as TExpr.Break).loop)
  }

  @Test
  fun `a large model is split into chunks that each fit a string constant`() {
    // Every char from 0 to 0x2FF: the encoding has bytes of each value, some of which take two bytes in a class file.
    val text = (0 until 200_000).map { (it % 0x300).toChar() }.joinToString("")
    val const = TExpr.Const(TConstKind.STRING, text, string)
    val chunks = encodeModel(const)
    assertTrue(chunks.size > 1, "chunks: ${chunks.size}")
    for (chunk in chunks) {
      val size = chunk.sumOf { if (it in '\u0001'..'\u007f') 1 else if (it <= '\u07ff') 2 else 3 }
      assertTrue(size <= 65535, "a chunk of $size bytes")
    }
    assertEquals(const, decodeModel(*chunks.toTypedArray()))
  }

  @Test
  fun `a model of another format fails to decode`() {
    val chunks = encodeModel(TExpr.GetValue(TValueRef.Receiver)).toMutableList()
    chunks[0] = "\u00ff" + chunks[0].drop(1) // Version 254.
    val error = assertFailsWith<IllegalStateException> { decodeModel(*chunks.toTypedArray()) }
    assertTrue("format version 254" in error.message!!, error.message)
  }

  @Test
  fun `bound splices are not a part of the model`() {
    val t = template(emptyList())
    val bound = t.bindSplices(mapOf("label" to "Foo"))
    assertEquals(mapOf("label" to "Foo"), bound.boundSplices)
    assertEquals(structure(t), structure(bound))
  }

  @Test
  fun `instantiate validates splice values`() {
    val t = template(emptyList())
    assertEquals("Foo", t.instantiate(splices = mapOf("label" to "Foo")).splices["label"])
    assertFailsWith<IllegalArgumentException> { t.instantiate() }
    assertFailsWith<IllegalArgumentException> { t.instantiate(splices = mapOf("label" to 1)) }
    assertFailsWith<IllegalArgumentException> { t.instantiate(splices = mapOf("label" to null)) }
    assertFailsWith<IllegalArgumentException> { t.instantiate(splices = mapOf("label" to "x", "other" to 1)) }
  }
}
