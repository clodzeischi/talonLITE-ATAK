package com.atakmap.android.talonlite.core.math

import org.junit.Assert.assertEquals
import org.junit.Test

class MatrixTest {
    @Test fun identityIsMultiplicativeNoOp() {
        val a = Matrix.of(2, 2, 1.0, 2.0, 3.0, 4.0)
        val i = Matrix.identity(2)
        val out = a * i
        assertEquals(1.0, out[0, 0], 1e-12)
        assertEquals(4.0, out[1, 1], 1e-12)
    }

    @Test fun multiplyMatchesHandComputation() {
        val a = Matrix.of(2, 3, 1.0, 2.0, 3.0, 4.0, 5.0, 6.0)
        val b = Matrix.of(3, 2, 7.0, 8.0, 9.0, 10.0, 11.0, 12.0)
        val out = a * b // [[58,64],[139,154]]
        assertEquals(58.0, out[0, 0], 1e-12)
        assertEquals(64.0, out[0, 1], 1e-12)
        assertEquals(139.0, out[1, 0], 1e-12)
        assertEquals(154.0, out[1, 1], 1e-12)
    }

    @Test fun transposeSwapsRowsAndCols() {
        val a = Matrix.of(2, 3, 1.0, 2.0, 3.0, 4.0, 5.0, 6.0)
        val t = a.transpose()
        assertEquals(3, t.rows)
        assertEquals(2, t.cols)
        assertEquals(2.0, t[1, 0], 1e-12)
        assertEquals(4.0, t[0, 1], 1e-12)
    }

    @Test fun inverseTimesOriginalIsIdentity() {
        val a = Matrix.of(3, 3, 2.0, 1.0, 1.0, 1.0, 3.0, 2.0, 1.0, 0.0, 0.0)
        val product = a * a.inverse()
        for (r in 0 until 3) for (c in 0 until 3) {
            assertEquals(if (r == c) 1.0 else 0.0, product[r, c], 1e-9)
        }
    }

    @Test fun inverseOfDiagonalInvertsEachEntry() {
        val inv = Matrix.diagonal(2.0, 4.0).inverse()
        assertEquals(0.5, inv[0, 0], 1e-12)
        assertEquals(0.25, inv[1, 1], 1e-12)
    }
}
