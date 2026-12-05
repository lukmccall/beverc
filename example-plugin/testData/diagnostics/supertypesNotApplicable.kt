// RUN_PIPELINE_TILL: FRONTEND
// RENDER_DIAGNOSTICS_FULL_TEXT
// supertypes(...) rules that cannot be applied are errors on the selected class, not crashes or dropped supertypes.

// FILE: api.kt
package beverc.example

annotation class Labeled

annotation class MisconfiguredSupertypes

interface Label

interface Holder<T>

interface Outer {
  interface Comparer<T>
}

abstract class LabelBase

// FILE: main.kt
package test

import beverc.example.Holder
import beverc.example.Labeled
import beverc.example.MisconfiguredSupertypes
import beverc.example.Outer

// Unknown class, missing type argument, extra type argument, a class instead of an interface.
@MisconfiguredSupertypes
<!SUPERTYPE_NOT_APPLICABLE, SUPERTYPE_NOT_APPLICABLE, SUPERTYPE_NOT_APPLICABLE, SUPERTYPE_NOT_APPLICABLE!>class Broken<!>

// The rule adds Holder<Conflict>, but the class already declares Holder<String>.
@Labeled
<!SUPERTYPE_NOT_APPLICABLE!>class Conflict<!> : Holder<String>

// The same supertype with the same arguments is not added twice and is not an error.
@Labeled
class Same : Holder<Same>, Outer.Comparer<Same>
