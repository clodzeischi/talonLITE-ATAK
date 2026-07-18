package com.atakmap.android.talonlite.core.math

import kotlin.math.abs

/**
 * A small dense double matrix, row-major. Hand-rolled so we pull in no linear-algebra
 * dependency (the TPC scanner gates on shipped deps) and kept deliberately simple — only
 * the handful of operations the Kalman filter needs.
 *
 * Dimension mismatches are programming errors (never external data), so they fail fast with
 * require() rather than being swallowed.
 */
class Matrix private constructor(
    val rows: Int,
    val cols: Int,
    private val values: DoubleArray,
) {
    operator fun get(row: Int, col: Int): Double = values[row * cols + col]

    operator fun times(other: Matrix): Matrix {
        require(cols == other.rows) { "size mismatch: ${rows}x$cols * ${other.rows}x${other.cols}" }
        val out = DoubleArray(rows * other.cols)
        for (r in 0 until rows) {
            for (k in 0 until cols) {
                val a = values[r * cols + k]
                if (a == 0.0) continue
                for (c in 0 until other.cols) {
                    out[r * other.cols + c] += a * other.values[k * other.cols + c]
                }
            }
        }
        return Matrix(rows, other.cols, out)
    }

    operator fun times(scalar: Double): Matrix =
        Matrix(rows, cols, DoubleArray(values.size) { values[it] * scalar })

    operator fun plus(other: Matrix): Matrix {
        require(rows == other.rows && cols == other.cols) { "size mismatch on +" }
        return Matrix(rows, cols, DoubleArray(values.size) { values[it] + other.values[it] })
    }

    operator fun minus(other: Matrix): Matrix {
        require(rows == other.rows && cols == other.cols) { "size mismatch on -" }
        return Matrix(rows, cols, DoubleArray(values.size) { values[it] - other.values[it] })
    }

    fun transpose(): Matrix {
        val out = DoubleArray(values.size)
        for (r in 0 until rows) for (c in 0 until cols) out[c * rows + r] = values[r * cols + c]
        return Matrix(cols, rows, out)
    }

    /** Inverse via Gauss-Jordan elimination with partial pivoting. Square matrices only. */
    fun inverse(): Matrix {
        require(rows == cols) { "only square matrices are invertible" }
        val n = rows
        val a = values.copyOf()
        val inv = DoubleArray(n * n)
        for (i in 0 until n) inv[i * n + i] = 1.0

        for (col in 0 until n) {
            var pivotRow = col
            var best = abs(a[col * n + col])
            for (r in col + 1 until n) {
                val v = abs(a[r * n + col])
                if (v > best) { best = v; pivotRow = r }
            }
            require(best > 1e-12) { "matrix is singular" }
            if (pivotRow != col) { swapRows(a, n, col, pivotRow); swapRows(inv, n, col, pivotRow) }

            val pivot = a[col * n + col]
            for (c in 0 until n) { a[col * n + c] /= pivot; inv[col * n + c] /= pivot }
            for (r in 0 until n) {
                if (r == col) continue
                val factor = a[r * n + col]
                if (factor == 0.0) continue
                for (c in 0 until n) {
                    a[r * n + c] -= factor * a[col * n + c]
                    inv[r * n + c] -= factor * inv[col * n + c]
                }
            }
        }
        return Matrix(n, n, inv)
    }

    private fun swapRows(m: DoubleArray, n: Int, r1: Int, r2: Int) {
        for (c in 0 until n) {
            val t = m[r1 * n + c]; m[r1 * n + c] = m[r2 * n + c]; m[r2 * n + c] = t
        }
    }

    companion object {
        fun of(rows: Int, cols: Int, vararg values: Double): Matrix {
            require(values.size == rows * cols) { "expected ${rows * cols} values, got ${values.size}" }
            return Matrix(rows, cols, values.copyOf())
        }

        fun identity(n: Int): Matrix {
            val v = DoubleArray(n * n)
            for (i in 0 until n) v[i * n + i] = 1.0
            return Matrix(n, n, v)
        }

        fun column(vararg values: Double): Matrix = Matrix(values.size, 1, values.copyOf())

        fun diagonal(vararg values: Double): Matrix {
            val n = values.size
            val v = DoubleArray(n * n)
            for (i in 0 until n) v[i * n + i] = values[i]
            return Matrix(n, n, v)
        }
    }
}
