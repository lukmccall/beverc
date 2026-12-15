// A template too large for one JVM method (64 KB of bytecode): the baker splits its model into helper functions,
// `beverc$model$<n>$<m>`, which read the shared `symbols` array. captureLarge.generated.txt shows the model read back
// from them.
import beverc.*

@Template
fun large(seed: Int): Int {
  var total = seed
  val a0 = total * 2 + 0
  total = if (a0 % 2 == 0) a0 / 2 else a0 - 0
  val a1 = total * 3 + 1
  total = if (a1 % 2 == 0) a1 / 2 else a1 - 1
  val a2 = total * 4 + 2
  total = if (a2 % 2 == 0) a2 / 2 else a2 - 2
  val a3 = total * 5 + 3
  total = if (a3 % 2 == 0) a3 / 2 else a3 - 3
  val a4 = total * 6 + 4
  total = if (a4 % 2 == 0) a4 / 2 else a4 - 4
  val a5 = total * 7 + 5
  total = if (a5 % 2 == 0) a5 / 2 else a5 - 5
  val a6 = total * 8 + 6
  total = if (a6 % 2 == 0) a6 / 2 else a6 - 6
  val a7 = total * 2 + 7
  total = if (a7 % 2 == 0) a7 / 2 else a7 - 7
  val a8 = total * 3 + 8
  total = if (a8 % 2 == 0) a8 / 2 else a8 - 8
  val a9 = total * 4 + 9
  total = if (a9 % 2 == 0) a9 / 2 else a9 - 9
  val a10 = total * 5 + 10
  total = if (a10 % 2 == 0) a10 / 2 else a10 - 10
  val a11 = total * 6 + 11
  total = if (a11 % 2 == 0) a11 / 2 else a11 - 11
  val a12 = total * 7 + 12
  total = if (a12 % 2 == 0) a12 / 2 else a12 - 12
  val a13 = total * 8 + 13
  total = if (a13 % 2 == 0) a13 / 2 else a13 - 13
  val a14 = total * 2 + 14
  total = if (a14 % 2 == 0) a14 / 2 else a14 - 14
  val a15 = total * 3 + 15
  total = if (a15 % 2 == 0) a15 / 2 else a15 - 15
  val a16 = total * 4 + 16
  total = if (a16 % 2 == 0) a16 / 2 else a16 - 16
  val a17 = total * 5 + 17
  total = if (a17 % 2 == 0) a17 / 2 else a17 - 17
  val a18 = total * 6 + 18
  total = if (a18 % 2 == 0) a18 / 2 else a18 - 18
  val a19 = total * 7 + 19
  total = if (a19 % 2 == 0) a19 / 2 else a19 - 19
  val a20 = total * 8 + 20
  total = if (a20 % 2 == 0) a20 / 2 else a20 - 20
  val a21 = total * 2 + 21
  total = if (a21 % 2 == 0) a21 / 2 else a21 - 21
  val a22 = total * 3 + 22
  total = if (a22 % 2 == 0) a22 / 2 else a22 - 22
  val a23 = total * 4 + 23
  total = if (a23 % 2 == 0) a23 / 2 else a23 - 23
  val a24 = total * 5 + 24
  total = if (a24 % 2 == 0) a24 / 2 else a24 - 24
  val a25 = total * 6 + 25
  total = if (a25 % 2 == 0) a25 / 2 else a25 - 25
  val a26 = total * 7 + 26
  total = if (a26 % 2 == 0) a26 / 2 else a26 - 26
  val a27 = total * 8 + 27
  total = if (a27 % 2 == 0) a27 / 2 else a27 - 27
  val a28 = total * 2 + 28
  total = if (a28 % 2 == 0) a28 / 2 else a28 - 28
  val a29 = total * 3 + 29
  total = if (a29 % 2 == 0) a29 / 2 else a29 - 29
  val a30 = total * 4 + 30
  total = if (a30 % 2 == 0) a30 / 2 else a30 - 30
  val a31 = total * 5 + 31
  total = if (a31 % 2 == 0) a31 / 2 else a31 - 31
  val a32 = total * 6 + 32
  total = if (a32 % 2 == 0) a32 / 2 else a32 - 32
  val a33 = total * 7 + 33
  total = if (a33 % 2 == 0) a33 / 2 else a33 - 33
  val a34 = total * 8 + 34
  total = if (a34 % 2 == 0) a34 / 2 else a34 - 34
  val a35 = total * 2 + 35
  total = if (a35 % 2 == 0) a35 / 2 else a35 - 35
  val a36 = total * 3 + 36
  total = if (a36 % 2 == 0) a36 / 2 else a36 - 36
  val a37 = total * 4 + 37
  total = if (a37 % 2 == 0) a37 / 2 else a37 - 37
  val a38 = total * 5 + 38
  total = if (a38 % 2 == 0) a38 / 2 else a38 - 38
  val a39 = total * 6 + 39
  total = if (a39 % 2 == 0) a39 / 2 else a39 - 39
  val a40 = total * 7 + 40
  total = if (a40 % 2 == 0) a40 / 2 else a40 - 40
  val a41 = total * 8 + 41
  total = if (a41 % 2 == 0) a41 / 2 else a41 - 41
  val a42 = total * 2 + 42
  total = if (a42 % 2 == 0) a42 / 2 else a42 - 42
  val a43 = total * 3 + 43
  total = if (a43 % 2 == 0) a43 / 2 else a43 - 43
  val a44 = total * 4 + 44
  total = if (a44 % 2 == 0) a44 / 2 else a44 - 44
  val a45 = total * 5 + 45
  total = if (a45 % 2 == 0) a45 / 2 else a45 - 45
  val a46 = total * 6 + 46
  total = if (a46 % 2 == 0) a46 / 2 else a46 - 46
  val a47 = total * 7 + 47
  total = if (a47 % 2 == 0) a47 / 2 else a47 - 47
  val a48 = total * 8 + 48
  total = if (a48 % 2 == 0) a48 / 2 else a48 - 48
  val a49 = total * 2 + 49
  total = if (a49 % 2 == 0) a49 / 2 else a49 - 49
  val a50 = total * 3 + 50
  total = if (a50 % 2 == 0) a50 / 2 else a50 - 50
  val a51 = total * 4 + 51
  total = if (a51 % 2 == 0) a51 / 2 else a51 - 51
  val a52 = total * 5 + 52
  total = if (a52 % 2 == 0) a52 / 2 else a52 - 52
  val a53 = total * 6 + 53
  total = if (a53 % 2 == 0) a53 / 2 else a53 - 53
  val a54 = total * 7 + 54
  total = if (a54 % 2 == 0) a54 / 2 else a54 - 54
  val a55 = total * 8 + 55
  total = if (a55 % 2 == 0) a55 / 2 else a55 - 55
  val a56 = total * 2 + 56
  total = if (a56 % 2 == 0) a56 / 2 else a56 - 56
  val a57 = total * 3 + 57
  total = if (a57 % 2 == 0) a57 / 2 else a57 - 57
  val a58 = total * 4 + 58
  total = if (a58 % 2 == 0) a58 / 2 else a58 - 58
  val a59 = total * 5 + 59
  total = if (a59 % 2 == 0) a59 / 2 else a59 - 59
  val a60 = total * 6 + 60
  total = if (a60 % 2 == 0) a60 / 2 else a60 - 60
  val a61 = total * 7 + 61
  total = if (a61 % 2 == 0) a61 / 2 else a61 - 61
  val a62 = total * 8 + 62
  total = if (a62 % 2 == 0) a62 / 2 else a62 - 62
  val a63 = total * 2 + 63
  total = if (a63 % 2 == 0) a63 / 2 else a63 - 63
  val a64 = total * 3 + 64
  total = if (a64 % 2 == 0) a64 / 2 else a64 - 64
  val a65 = total * 4 + 65
  total = if (a65 % 2 == 0) a65 / 2 else a65 - 65
  val a66 = total * 5 + 66
  total = if (a66 % 2 == 0) a66 / 2 else a66 - 66
  val a67 = total * 6 + 67
  total = if (a67 % 2 == 0) a67 / 2 else a67 - 67
  val a68 = total * 7 + 68
  total = if (a68 % 2 == 0) a68 / 2 else a68 - 68
  val a69 = total * 8 + 69
  total = if (a69 % 2 == 0) a69 / 2 else a69 - 69
  val a70 = total * 2 + 70
  total = if (a70 % 2 == 0) a70 / 2 else a70 - 70
  val a71 = total * 3 + 71
  total = if (a71 % 2 == 0) a71 / 2 else a71 - 71
  val a72 = total * 4 + 72
  total = if (a72 % 2 == 0) a72 / 2 else a72 - 72
  val a73 = total * 5 + 73
  total = if (a73 % 2 == 0) a73 / 2 else a73 - 73
  val a74 = total * 6 + 74
  total = if (a74 % 2 == 0) a74 / 2 else a74 - 74
  val a75 = total * 7 + 75
  total = if (a75 % 2 == 0) a75 / 2 else a75 - 75
  val a76 = total * 8 + 76
  total = if (a76 % 2 == 0) a76 / 2 else a76 - 76
  val a77 = total * 2 + 77
  total = if (a77 % 2 == 0) a77 / 2 else a77 - 77
  val a78 = total * 3 + 78
  total = if (a78 % 2 == 0) a78 / 2 else a78 - 78
  val a79 = total * 4 + 79
  total = if (a79 % 2 == 0) a79 / 2 else a79 - 79
  val a80 = total * 5 + 80
  total = if (a80 % 2 == 0) a80 / 2 else a80 - 80
  val a81 = total * 6 + 81
  total = if (a81 % 2 == 0) a81 / 2 else a81 - 81
  val a82 = total * 7 + 82
  total = if (a82 % 2 == 0) a82 / 2 else a82 - 82
  val a83 = total * 8 + 83
  total = if (a83 % 2 == 0) a83 / 2 else a83 - 83
  val a84 = total * 2 + 84
  total = if (a84 % 2 == 0) a84 / 2 else a84 - 84
  val a85 = total * 3 + 85
  total = if (a85 % 2 == 0) a85 / 2 else a85 - 85
  val a86 = total * 4 + 86
  total = if (a86 % 2 == 0) a86 / 2 else a86 - 86
  val a87 = total * 5 + 87
  total = if (a87 % 2 == 0) a87 / 2 else a87 - 87
  val a88 = total * 6 + 88
  total = if (a88 % 2 == 0) a88 / 2 else a88 - 88
  val a89 = total * 7 + 89
  total = if (a89 % 2 == 0) a89 / 2 else a89 - 89
  val a90 = total * 8 + 90
  total = if (a90 % 2 == 0) a90 / 2 else a90 - 90
  val a91 = total * 2 + 91
  total = if (a91 % 2 == 0) a91 / 2 else a91 - 91
  val a92 = total * 3 + 92
  total = if (a92 % 2 == 0) a92 / 2 else a92 - 92
  val a93 = total * 4 + 93
  total = if (a93 % 2 == 0) a93 / 2 else a93 - 93
  val a94 = total * 5 + 94
  total = if (a94 % 2 == 0) a94 / 2 else a94 - 94
  val a95 = total * 6 + 95
  total = if (a95 % 2 == 0) a95 / 2 else a95 - 95
  val a96 = total * 7 + 96
  total = if (a96 % 2 == 0) a96 / 2 else a96 - 96
  val a97 = total * 8 + 97
  total = if (a97 % 2 == 0) a97 / 2 else a97 - 97
  val a98 = total * 2 + 98
  total = if (a98 % 2 == 0) a98 / 2 else a98 - 98
  val a99 = total * 3 + 99
  total = if (a99 % 2 == 0) a99 / 2 else a99 - 99
  val a100 = total * 4 + 100
  total = if (a100 % 2 == 0) a100 / 2 else a100 - 100
  val a101 = total * 5 + 101
  total = if (a101 % 2 == 0) a101 / 2 else a101 - 101
  val a102 = total * 6 + 102
  total = if (a102 % 2 == 0) a102 / 2 else a102 - 102
  val a103 = total * 7 + 103
  total = if (a103 % 2 == 0) a103 / 2 else a103 - 103
  val a104 = total * 8 + 104
  total = if (a104 % 2 == 0) a104 / 2 else a104 - 104
  val a105 = total * 2 + 105
  total = if (a105 % 2 == 0) a105 / 2 else a105 - 105
  val a106 = total * 3 + 106
  total = if (a106 % 2 == 0) a106 / 2 else a106 - 106
  val a107 = total * 4 + 107
  total = if (a107 % 2 == 0) a107 / 2 else a107 - 107
  val a108 = total * 5 + 108
  total = if (a108 % 2 == 0) a108 / 2 else a108 - 108
  val a109 = total * 6 + 109
  total = if (a109 % 2 == 0) a109 / 2 else a109 - 109
  val a110 = total * 7 + 110
  total = if (a110 % 2 == 0) a110 / 2 else a110 - 110
  val a111 = total * 8 + 111
  total = if (a111 % 2 == 0) a111 / 2 else a111 - 111
  val a112 = total * 2 + 112
  total = if (a112 % 2 == 0) a112 / 2 else a112 - 112
  val a113 = total * 3 + 113
  total = if (a113 % 2 == 0) a113 / 2 else a113 - 113
  val a114 = total * 4 + 114
  total = if (a114 % 2 == 0) a114 / 2 else a114 - 114
  val a115 = total * 5 + 115
  total = if (a115 % 2 == 0) a115 / 2 else a115 - 115
  val a116 = total * 6 + 116
  total = if (a116 % 2 == 0) a116 / 2 else a116 - 116
  val a117 = total * 7 + 117
  total = if (a117 % 2 == 0) a117 / 2 else a117 - 117
  val a118 = total * 8 + 118
  total = if (a118 % 2 == 0) a118 / 2 else a118 - 118
  val a119 = total * 2 + 119
  total = if (a119 % 2 == 0) a119 / 2 else a119 - 119
  val a120 = total * 3 + 120
  total = if (a120 % 2 == 0) a120 / 2 else a120 - 120
  val a121 = total * 4 + 121
  total = if (a121 % 2 == 0) a121 / 2 else a121 - 121
  val a122 = total * 5 + 122
  total = if (a122 % 2 == 0) a122 / 2 else a122 - 122
  val a123 = total * 6 + 123
  total = if (a123 % 2 == 0) a123 / 2 else a123 - 123
  val a124 = total * 7 + 124
  total = if (a124 % 2 == 0) a124 / 2 else a124 - 124
  val a125 = total * 8 + 125
  total = if (a125 % 2 == 0) a125 / 2 else a125 - 125
  val a126 = total * 2 + 126
  total = if (a126 % 2 == 0) a126 / 2 else a126 - 126
  val a127 = total * 3 + 127
  total = if (a127 % 2 == 0) a127 / 2 else a127 - 127
  val a128 = total * 4 + 128
  total = if (a128 % 2 == 0) a128 / 2 else a128 - 128
  val a129 = total * 5 + 129
  total = if (a129 % 2 == 0) a129 / 2 else a129 - 129
  val a130 = total * 6 + 130
  total = if (a130 % 2 == 0) a130 / 2 else a130 - 130
  val a131 = total * 7 + 131
  total = if (a131 % 2 == 0) a131 / 2 else a131 - 131
  val a132 = total * 8 + 132
  total = if (a132 % 2 == 0) a132 / 2 else a132 - 132
  val a133 = total * 2 + 133
  total = if (a133 % 2 == 0) a133 / 2 else a133 - 133
  val a134 = total * 3 + 134
  total = if (a134 % 2 == 0) a134 / 2 else a134 - 134
  val a135 = total * 4 + 135
  total = if (a135 % 2 == 0) a135 / 2 else a135 - 135
  val a136 = total * 5 + 136
  total = if (a136 % 2 == 0) a136 / 2 else a136 - 136
  val a137 = total * 6 + 137
  total = if (a137 % 2 == 0) a137 / 2 else a137 - 137
  val a138 = total * 7 + 138
  total = if (a138 % 2 == 0) a138 / 2 else a138 - 138
  val a139 = total * 8 + 139
  total = if (a139 % 2 == 0) a139 / 2 else a139 - 139
  val a140 = total * 2 + 140
  total = if (a140 % 2 == 0) a140 / 2 else a140 - 140
  val a141 = total * 3 + 141
  total = if (a141 % 2 == 0) a141 / 2 else a141 - 141
  val a142 = total * 4 + 142
  total = if (a142 % 2 == 0) a142 / 2 else a142 - 142
  val a143 = total * 5 + 143
  total = if (a143 % 2 == 0) a143 / 2 else a143 - 143
  val a144 = total * 6 + 144
  total = if (a144 % 2 == 0) a144 / 2 else a144 - 144
  val a145 = total * 7 + 145
  total = if (a145 % 2 == 0) a145 / 2 else a145 - 145
  val a146 = total * 8 + 146
  total = if (a146 % 2 == 0) a146 / 2 else a146 - 146
  val a147 = total * 2 + 147
  total = if (a147 % 2 == 0) a147 / 2 else a147 - 147
  val a148 = total * 3 + 148
  total = if (a148 % 2 == 0) a148 / 2 else a148 - 148
  val a149 = total * 4 + 149
  total = if (a149 % 2 == 0) a149 / 2 else a149 - 149
  return total
}

fun box(): String {
  // A template is still an ordinary function.
  if (large(1) != EXPECTED) return "Fail: large(1) = ${large(1)}, expected $EXPECTED"

  val t = template(::large)
  if (t.regularParameters.map { it.name } != listOf("seed")) return "Fail: params"

  // The builder of the model, `beverc$model$<n>`, and its helpers, `beverc$model$<n>$<m>`, are functions of this file.
  val prefix = "beverc\$model\$"
  val helpers = Class.forName("CaptureLargeKt").declaredMethods
    .count { it.name.startsWith(prefix) && '$' in it.name.removePrefix(prefix) }
  return if (helpers > 0) "OK" else "Fail: the model is not split"
}

private const val EXPECTED = 1161337748
