// Checks the functions that decode the models: a large model is decoded by one function, each model is decoded once,
// and code in classes calls them through synthetic accessors.

// FILE: holders.kt
// No top-level declarations: the class of this file holds only the generated functions.
import beverc.*
import beverc.model.FunctionTemplate

class Holder {
  val template: FunctionTemplate = template(::greeting)

  companion object {
    val shared: FunctionTemplate = template(::greeting)
  }
}

object Registry {
  fun lambda(): FunctionTemplate {
    val n = "x"
    return template { -> n }
  }
}

// FILE: main.kt
import beverc.*

@Template
fun greeting(name: String): String = "Hello, $name!"

/** Large: as constructor calls, its model needed more than one function. */
@Template
fun big(x: Int): Int {
  var r = x
  r += 1
  r += 2
  r += 3
  r += 4
  r += 5
  r += 6
  r += 7
  r += 8
  r += 9
  r += 10
  r += 11
  r += 12
  r += 13
  r += 14
  r += 15
  r += 16
  r += 17
  r += 18
  r += 19
  r += 20
  r += 21
  r += 22
  r += 23
  r += 24
  r += 25
  r += 26
  r += 27
  r += 28
  r += 29
  r += 30
  r += 31
  r += 32
  r += 33
  r += 34
  r += 35
  r += 36
  r += 37
  r += 38
  r += 39
  r += 40
  r += 41
  r += 42
  r += 43
  r += 44
  r += 45
  r += 46
  r += 47
  r += 48
  r += 49
  r += 50
  r += 51
  r += 52
  r += 53
  r += 54
  r += 55
  r += 56
  r += 57
  r += 58
  r += 59
  r += 60
  r += 61
  r += 62
  r += 63
  r += 64
  r += 65
  r += 66
  r += 67
  r += 68
  r += 69
  r += 70
  r += 71
  r += 72
  r += 73
  r += 74
  r += 75
  r += 76
  r += 77
  r += 78
  r += 79
  r += 80
  r += 81
  r += 82
  r += 83
  r += 84
  r += 85
  r += 86
  r += 87
  r += 88
  r += 89
  r += 90
  r += 91
  r += 92
  r += 93
  r += 94
  r += 95
  r += 96
  r += 97
  r += 98
  r += 99
  r += 100
  r += 101
  r += 102
  r += 103
  r += 104
  r += 105
  r += 106
  r += 107
  r += 108
  r += 109
  r += 110
  r += 111
  r += 112
  r += 113
  r += 114
  r += 115
  r += 116
  r += 117
  r += 118
  r += 119
  r += 120
  r += 121
  r += 122
  r += 123
  r += 124
  r += 125
  r += 126
  r += 127
  r += 128
  r += 129
  r += 130
  r += 131
  r += 132
  r += 133
  r += 134
  r += 135
  r += 136
  r += 137
  r += 138
  r += 139
  r += 140
  r += 141
  r += 142
  r += 143
  r += 144
  r += 145
  r += 146
  r += 147
  r += 148
  r += 149
  r += 150
  return r
}

fun box(): String {
  val big = template(::big)
  val statements = big.body!!.statements.size
  if (statements != 152) return "Fail: $statements statements"
  val builders = Class.forName("MainKt").declaredMethods.count { it.name.startsWith("beverc\$model\$") }
  if (builders != 1) return "Fail: the large model is decoded by $builders functions"
  // Both properties call the builder of the same model, which keeps the model it decoded: they hold the same object.
  if (Holder().template !== Holder.shared) return "Fail: the model is decoded again"
  if (Holder().template.name != "greeting") return "Fail: Holder"
  if (Holder.shared.name != "greeting") return "Fail: Holder.shared"
  val lambda = Registry.lambda()
  if (lambda.boundSplices != mapOf("n" to "x")) return "Fail: lambda ${lambda.boundSplices}"
  return "OK"
}
