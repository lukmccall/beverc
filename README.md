![Beverc — Kotlin compiler plugins in plain Kotlin.](assets/banner.svg)

Write Kotlin K2 compiler plugins in plain Kotlin: `@Shape` classes describe the FIR declarations,
`@Template` functions describe the IR bodies.

## Setup

```kotlin
// build.gradle.kts of your compiler plugin
dependencies {
    kotlinCompilerPluginClasspathMain(project(":compiler-plugin"))  // or apply :gradle-plugin
    implementation(project(":beverc-runtime"))
}
```

When publishing a standalone plugin jar, shade both `beverc-runtime` and its transitive dependency
`kotlinx-serialization-core` into the jar.

```kotlin
class MyRegistrar : CompilerPluginRegistrar() {
    override val pluginId get() = "my.plugin"
    override val supportsK2 get() = true
    override fun ExtensionStorage.registerExtensions(configuration: CompilerConfiguration) {
        MyPlugin.registerExtensions(this)
    }
}
```

## Templates

```kotlin
@Template
fun This.greet(@Splice className: String, name: String = "stranger"): String =  // `This` = the target class
    "Hello, $name! I am $className."                                            // @Splice = compile-time constant

@Template
fun <T> This.replicate(item: T, times: Int): List<T> = List(times) { item }

@Template
fun String.shout(@Splice suffix: String): String = uppercase() + suffix
```

## Generating and replacing members

```kotlin
val MyPlugin = bevercPlugin {
    classesAnnotatedWith("my.Greeter") {
        function(template(This::greet)) { mapOf("className" to className) }  // splices per class
        function(template("replicate"))                                     // generic templates by name
        function("shout") { val n = className; template { self: This, s: String -> "$n: $s" } }

        implement("toString") { val n = className; template { self: This -> "$n#${self.hashCode()}" } }
        implement("compareTo", template { self: This, other: This -> self.hashCode().compareTo(other.hashCode()) })

        replaceBody("compute", template { x: Int -> x * 2 })                // user-written member
    }

    functionsAnnotatedWith("my.Stub") {
        replaceBody {
            when {
                functionName.startsWith("add") -> template { a: Int, b: Int -> a + b }
                function.returnType.isString() -> { val n = functionName; template { -> "stubbed $n" } }
                else -> null                                                // keep the original body
            }
        }
    }

    topLevelFunction("my.generated", template(String::shout), splices = mapOf("suffix" to "!!!"))
}
```

## Selecting classes and functions

```kotlin
classesAnnotatedWith("my.Annotation", where = { it.isClass && !it.isGeneric }) { ... }
classNamed("com.example.X") { ... }
classesMatching({ it.hasProperty("id") && it.hasFunction("describe") }) {
    replaceBody("describe") {
        val info = classInfo!!
        val first = info.propertyNames.first()
        val other = findClass("com.example.Point")?.propertyNames.orEmpty().joinToString()
        template { self: This -> "${info.simpleName}: $first=${self.getMember<Any?>(first)} ($other)" }
    }
}
functionsAnnotatedWith("my.Stub") { ... }
functionsNamed("com.example.compute") { ... }
```

## Accessing user declarations

By name:

```kotlin
replaceBody("toReplace", template { self: This ->
    self.setMember("counter", self.getMember<Int>("counter") + 1)
    val point = newInstance("test.Point", self.getMember<Int>("x"), 2)
    val box = newInstance("test.Box", 21)                                  // Box<Int>, inferred
    listOf(
        self.callMember<Int>("twice", 1),
        point.isInstanceOf("test.Point"),
        point.castTo("test.Point"),
        objectInstance("test.Registry").getMember<String>("name"),
        callFunction<Int>("test.helper", 1),
        getProperty<String>("test.greeting"),
        box.callMember<Dynamic>("map", { v: Int -> v * 2 }),
        box.callMember<String>("describe", arg("suffix", "?")),            // named argument
        "hi".callExtension<String>("test.shout"),
        "abc".getExtension<Int>("test.doubleLength"),
        self.callMemberExtension<String>("tag", "x"),
        self.getMemberExtension<Int>("doubled", 5),
    ).joinToString()
})

replaceBody("dump", template { self: This ->                              // unrolled per property
    buildString { self.forEachProperty { name, value -> append(name).append('=').append(value).append(';') } }
})
```

Through typed mirrors:

```kotlin
@Mirror interface HasX { val x: Int; fun twice(n: Int): Int }              // the class the template is applied to
@Mirror("test.Point") interface PointMirror { val x: Int; val y: Int }
@Mirror("test.Box") interface BoxMirror<T> { fun describe(prefix: String = "Box", suffix: String = "!"): String }
@Mirror("test.Registry") interface RegistryMirror { val name: String }
@Mirror interface Tagger { fun String.tag(): String }

replaceBody("viaMirror", template { self: HasX -> self.x * 3 + self.twice(1) })
replaceBody("pointSum", template { point: PointMirror -> point.x + point.y })
replaceBody("format", template { self: Tagger -> with(self) { "x".tag() } })
function("makePoint", template { self: HasX, y: Int -> construct<PointMirror>(self.x, y) })  // returns test.Point
function("registryName", template { -> mirror<RegistryMirror>().name })
```

## One template for many functions

```kotlin
functionsAnnotatedWith("my.Delegated") {
    replaceBody(template { self: This ->
        if (targetFunction.hasAnnotation(Deprecated::class)) self.callMember<Unit>("log", targetFunction.name)
        val result = self.callMember<Dynamic>(
            targetFunction.name,
            self.getMember<String>("prefix"),
            mapParameters { p -> if (p.hasAnnotation("my.Upper")) p.value.callExtension<String>("kotlin.text.uppercase") else p.value },
        )
        forEachParameter { p -> if (p.isSubtypeOf(Int::class)) self.callMember<Unit>("log", p.name) }
        result
    })
}

functionsAnnotatedWith("my.Forward") {
    replaceBody {
        val impl = functionRef(function.parentAsClass.functions.single { it.name.asString() == "${functionName}Impl" })
        template { self: This -> self.callMember<Dynamic>(impl, mapParameters { p -> p.value }) }
    }
}
```

## Generating declarations from shapes

```kotlin
@Shape private interface DescribableShape : DescribableMirror
@Shape private abstract class DescriberShape<T> : DescriberMirror<T> {
    abstract override val typeName: String
    abstract override fun describe(value: T): String
}
@Shape private abstract class CompanionShape<T> private constructor() { abstract val describer: DescriberMirror<T> }
@Shape object InfoShape { val typeName: String = "" }
@Shape private abstract class PrefixedShape<R> { abstract fun prefixed(prefix: String, vararg parameters: ParameterSplice): R }

val Generated = bevercPlugin {
    classesAnnotatedWith("my.Described") {
        supertypes(shape(DescribableShape::class))
        supertypes(LabelMirror::class)
        supertypes("com.example.Holder") { listOf(ownerType) }

        nestedClass("Describer", shape(DescriberShape::class), Key, typeArguments = { listOf(ownerType) }) {
            property("typeName") { val n = className; template { -> n } }
            function("describe", template { value: Dynamic -> "..." })
        }
        companion(shape(CompanionShape::class), Key, typeArguments = { listOf(ownerType) }) {
            property("describer") {
                val ctor = constructorRef(nestedClass("Describer")!!.primaryConstructor!!)
                template { -> ctor.call<Dynamic>() }
            }
        }
        topLevelClass("my.generated", { "${it.simpleName}Info" }, shape(InfoShape::class)) {
            property("typeName") { val n = className; template { -> n } }
        }
        ir {
            val fn = owner.functions.single { it.name.asString() == "registeredAs" }
            IrTemplates.replaceBody(fn, template { -> "registered" }, pluginContext)
        }
    }

    functionsAnnotatedWith("my.WithSibling") {
        sibling(shape(PrefixedShape::class), "prefixed", Key,
            typeArguments = { listOf(original.resolvedReturnType) },
            parameters = { original.valueParameterSymbols.map { ShapeParameter(it.name, it.resolvedReturnType) } },
            body = { template { -> buildString { forEachParameter { p -> append(p.value) } } } })
        replaceBody {
            val sibling = functionRef(generatedSibling(Key)!!)
            template { self: This -> self.callMember<Dynamic>(sibling, "Hello", mapParameters { p -> p.value }) }
        }
    }
}
```

From a hand-written FIR extension:

```kotlin
private val codecShape = shape(CodecShape::class)

override fun getCallableNamesForClass(classSymbol, context) = codecShape.callableNames
override fun generateNestedClassLikeDeclaration(owner, name, context) =
    createNestedClassFromShape(owner, name, codecShape.bind(owner.defaultType()), Key).symbol
override fun generateFunctions(callableId, context) =
    createFunctionsFromShape(context!!.owner, codecShape.bind(recordType), callableId.callableName, Key).map { it.symbol }

createFunctionFromShape(owner, shape, "nativeOverload", Key, name = original.name,
    parameters = original.valueParameterSymbols.map { ShapeParameter(it.name, typeOf(it)) })
createMemberFunctionFromTemplate(owner, template(This::greet).instantiate("greet", mapOf("className" to "X")))
createTopLevelFunctionFromTemplate(FqName("my.generated"), template(String::shout).instantiate(splices = mapOf("suffix" to "!")))
```

## Templates from your own IR code

For a complete body, use `IrTemplates.replaceBody` on an existing function or `IrTemplates.generateBody` on a
generated function. `IrTemplates.constructorBody` emits the superclass call and instance initializers before the
template's statements.

To mix templates with Kotlin's IR builders, pass the enclosing declaration as the scope.
`IrTemplates.expression` produces one `IrExpression` and `IrTemplates.statements` produces a list of statements.
This example rewrites `fun build(): String` to return `"start done"`.

```kotlin
ir {
    val function = owner.functions.single { it.name.asString() == "build" }
    function.body = DeclarationIrBuilder(pluginContext, function.symbol).irBlockBody {
        val initial = IrTemplates.expression(template { -> "start" }, function, pluginContext)
        val log = irTemporary(initial, nameHint = "log", isMutable = true)
        val logRef = exprRef(log)
        val append = template { -> logRef.set(logRef.get<String>() + " done") }
        +IrTemplates.statements(append, function, pluginContext)
        +irReturn(irGet(log))
    }
}
```

`exprRef(log)` lets the template read and write the local created by the IR builder.
See [Quoted.kt](example-plugin/src/beverc/example/Quoted.kt) for examples using `exprListRef`, `typeRef`,
`fieldRef` and `functionRef` with Kotlin's declaration builders.
