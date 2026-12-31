package com.example.engine.effects

import kotlin.math.min

internal object MotionFastMaskBlur {

    fun blur(
        data: IntArray,
        temp: IntArray,
        width: Int,
        height: Int,
        radius: Int,
        passes: Int = 2
    ) {
        if (
            radius <= 0 ||
            width <= 0 ||
            height <= 0 ||
            passes <= 0
        ) {
            return
        }

        val size = width * height

        require(data.size >= size)
        require(temp.size >= size)
        require(data !== temp)

        val rx = min(radius, width - 1)
        val ry = min(radius, height - 1)

        var pass = 0

        while (pass < passes) {

            horizontal(
                data,
                temp,
                width,
                height,
                rx
            )

            vertical(
                temp,
                data,
                width,
                height,
                ry
            )

            pass++
        }
    }

    private fun horizontal(
        src: IntArray,
        dst: IntArray,
        width: Int,
        height: Int,
        radius: Int
    ) {
        if (radius <= 0) {
            System.arraycopy(
                src,
                0,
                dst,
                0,
                width * height
            )
            return
        }

        val window = radius * 2 + 1
        val half = window / 2

        var y = 0

        while (y < height) {

            val row = y * width
            val last = row + width - 1

            var sum = src[row] * (radius + 1)

            var i = 1

            while (i <= radius) {
                sum += src[row + i]
                i++
            }

            var x = 0

            while (x < width) {

                dst[row + x] =
                    (sum + half) / window

                val removeIndex =
                    (row + x - radius)
                        .coerceAtLeast(row)

                val addIndex =
                    (row + x + radius + 1)
                        .coerceAtMost(last)

                sum += src[addIndex] - src[removeIndex]

                x++
            }

            y++
        }
    }

    private fun vertical(
        src: IntArray,
        dst: IntArray,
        width: Int,
        height: Int,
        radius: Int
    ) {
        if (radius <= 0) {
            System.arraycopy(
                src,
                0,
                dst,
                0,
                width * height
            )
            return
        }

        val window = radius * 2 + 1
        val half = window / 2
        val lastRow = height - 1

        var x = 0

        while (x < width) {

            var sum = src[x] * (radius + 1)

            var i = 1

            while (i <= radius) {
                sum += src[i * width + x]
                i++
            }

            var y = 0

            while (y < height) {

                dst[y * width + x] =
                    (sum + half) / window

                val removeY =
                    (y - radius).coerceAtLeast(0)

                val addY =
                    (y + radius + 1)
                        .coerceAtMost(lastRow)

                sum +=
                    src[addY * width + x] -
                    src[removeY * width + x]

                y++
            }

            x++
        }
    }
}