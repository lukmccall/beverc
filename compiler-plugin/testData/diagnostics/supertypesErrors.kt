// RUN_PIPELINE_TILL: FIR2IR
import beverc.*
import beverc.plugin.bevercPlugin
import beverc.plugin.dsl.MembersBuilder
import kotlin.reflect.KClass

@Mirror("com.example.Named")
interface NamedMirror

@Mirror
interface UnnamedMirror

@Mirror(" ")
interface BlankMirror

class NotAMirror

val plugin = bevercPlugin {
  classesAnnotatedWith("my.Annotation") {
    supertypes(NamedMirror::class)
    <!NOT_A_MIRROR_REFERENCE!>supertypes(UnnamedMirror::class)<!>
    <!NOT_A_MIRROR_REFERENCE!>supertypes(NotAMirror::class)<!>
    <!NOT_A_MIRROR_REFERENCE!>supertypes(BlankMirror::class)<!>
    val mirror: KClass<*> = NamedMirror::class
    <!NOT_A_MIRROR_REFERENCE!>supertypes(mirror)<!>
  }
}

// Only calls are rewritten: a reference to the KClass overload would throw when invoked. (A reference that is not
// adapted to the default argument is reported too, but naming its type needs the compiler on the classpath.)
val byMirror: MembersBuilder.(KClass<*>) -> Unit = <!NOT_A_MIRROR_REFERENCE!>MembersBuilder::supertypes<!>

// The String overload is an ordinary function.
val byName: MembersBuilder.(String) -> Unit = MembersBuilder::supertypes
