// RUN_PIPELINE_TILL: FIR2IR
import beverc.*
import beverc.plugin.bevercPlugin

@Mirror("com.example.Named")
interface NamedMirror

@Mirror
interface UnnamedMirror

class NotAMirror

val plugin = bevercPlugin {
  classesAnnotatedWith("my.Annotation") {
    supertypes(NamedMirror::class)
    <!NOT_A_MIRROR_REFERENCE!>supertypes(UnnamedMirror::class)<!>
    <!NOT_A_MIRROR_REFERENCE!>supertypes(NotAMirror::class)<!>
  }
}
