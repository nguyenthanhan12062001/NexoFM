package com.nexo.filemanager.core.format

/**
 * Alphanumeric natural comparator that sorts numeric runs by value (e.g. `img2.png` < `img10.png`)
 * without heap allocations during comparison.
 */
object NaturalOrderComparator : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        var ia = 0
        var ib = 0
        val la = a.length
        val lb = b.length

        while (ia < la && ib < lb) {
            val ca = a[ia]
            val cb = b[ib]
            val da = ca in '0'..'9'
            val db = cb in '0'..'9'

            if (da && db) {
                var zeroA = 0
                while (ia < la && a[ia] == '0') {
                    zeroA++
                    ia++
                }
                var zeroB = 0
                while (ib < lb && b[ib] == '0') {
                    zeroB++
                    ib++
                }

                val startA = ia
                while (ia < la && a[ia] in '0'..'9') ia++
                val startB = ib
                while (ib < lb && b[ib] in '0'..'9') ib++

                val lenA = ia - startA
                val lenB = ib - startB
                if (lenA != lenB) return lenA - lenB

                for (k in 0 until lenA) {
                    val diff = a[startA + k] - b[startB + k]
                    if (diff != 0) return diff
                }

                if (zeroA != zeroB) return zeroA - zeroB
            } else {
                val lca = ca.lowercaseChar()
                val lcb = cb.lowercaseChar()
                if (lca != lcb) return lca - lcb
                if (ca != cb) return ca - cb
                ia++
                ib++
            }
        }
        return la - lb
    }
}
