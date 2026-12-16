package beverc.plugin

// Keep existing Kotlin imports valid after grouping the DSL and compiler extensions.
public typealias BevercDsl = beverc.plugin.dsl.BevercDsl
public typealias BevercPluginBuilder = beverc.plugin.dsl.BevercPluginBuilder
public typealias FunctionsBuilder = beverc.plugin.dsl.FunctionsBuilder
public typealias MembersBuilder = beverc.plugin.dsl.MembersBuilder
public typealias GeneratedClassBuilder = beverc.plugin.dsl.GeneratedClassBuilder
public typealias MemberContext = beverc.plugin.dsl.MemberContext
public typealias SiblingContext = beverc.plugin.dsl.SiblingContext
public typealias IrClassContext = beverc.plugin.dsl.IrClassContext
public typealias BodyContext = beverc.plugin.dsl.BodyContext

public typealias ClassInfo = beverc.plugin.selection.ClassInfo

public typealias BevercDeclarationGenerator = beverc.plugin.fir.BevercDeclarationGenerator
public typealias BevercSupertypeGenerator = beverc.plugin.fir.BevercSupertypeGenerator
public typealias BevercSupertypeChecker = beverc.plugin.fir.BevercSupertypeChecker

public typealias BevercIrGenerationExtension = beverc.plugin.ir.BevercIrGenerationExtension
