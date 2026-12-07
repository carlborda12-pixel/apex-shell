package com.apextech.shell

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

object Search {
    private val MARKS = Regex("\\p{Mn}+")

    fun normalize(s: String): String =
        Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(MARKS, "")

    /**
     * Puntaje de coincidencia (mayor = mejor, 0 = no coincide).
     * empieza con > empieza una palabra > contiene > iniciales/difusa.
     */
    fun score(name: String, q: String): Int {
        if (q.isEmpty()) return 1
        if (name.startsWith(q)) return 1000 - name.length
        val w = wordStart(name, q)
        if (w >= 0) return 800 - w
        val c = name.indexOf(q)
        if (c >= 0) return 600 - c
        // difusa: las letras de la búsqueda aparecen en orden ("wsp" -> whatsapp)
        var i = 0
        var gaps = 0
        var last = -1
        for (idx in name.indices) {
            if (i < q.length && name[idx] == q[i]) {
                if (last >= 0) gaps += idx - last - 1
                last = idx
                i++
            }
        }
        if (i == q.length && q.length >= 2) return (300 - gaps * 8).coerceAtLeast(1)
        return 0
    }

    /** Rango contiguo para resaltar en la etiqueta (o null). */
    fun range(name: String, q: String): IntRange? {
        if (q.isEmpty()) return null
        val i = name.indexOf(q)
        return if (i >= 0) i until i + q.length else null
    }

    private fun wordStart(name: String, q: String): Int {
        var i = name.indexOf(q)
        while (i > 0) {
            val prev = name[i - 1]
            if (prev == ' ' || prev == '-' || prev == '_' || prev == '.') return i
            i = name.indexOf(q, i + 1)
        }
        return -1
    }
}

/** Calculadora mínima para el buscador: + - * / ^ % y paréntesis. Acepta coma decimal. */
object Calc {
    private val ALLOWED = Regex("^[0-9.,+\\-*/x×÷^%() ]+$")

    fun eval(raw: String): String? {
        val s = raw.trim()
        if (s.length < 3 || !ALLOWED.matches(s)) return null
        if (s.none { it.isDigit() } || s.none { it in "+-*/x×÷^%" }) return null
        val expr = s.replace(" ", "").replace(',', '.').replace('x', '*').replace('×', '*').replace('÷', '/')
        return try {
            val p = Parser(expr)
            val v = p.expr()
            if (p.pos != expr.length || v.isNaN() || v.isInfinite()) null else format(v)
        } catch (e: Exception) { null }
    }

    private fun format(v: Double): String {
        if (abs(v) < 1e15 && v == floor(v)) return v.toLong().toString()
        val s = String.format(Locale.US, "%.8f", v).trimEnd('0').trimEnd('.')
        return s.replace('.', ',')
    }

    private class Parser(val s: String) {
        var pos = 0
        fun peek(): Char = if (pos < s.length) s[pos] else '\u0000'

        fun expr(): Double {
            var v = term()
            while (true) {
                when (peek()) {
                    '+' -> { pos++; v += term() }
                    '-' -> { pos++; v -= term() }
                    else -> return v
                }
            }
        }

        fun term(): Double {
            var v = factor()
            while (true) {
                when (peek()) {
                    '*' -> { pos++; v *= factor() }
                    '/' -> { pos++; v /= factor() }
                    '%' -> { pos++; v %= factor() }
                    else -> return v
                }
            }
        }

        fun factor(): Double {
            val base = unary()
            if (peek() == '^') { pos++; return Math.pow(base, factor()) }
            return base
        }

        fun unary(): Double {
            if (peek() == '-') { pos++; return -unary() }
            if (peek() == '+') { pos++; return unary() }
            return primary()
        }

        fun primary(): Double {
            if (peek() == '(') {
                pos++
                val v = expr()
                if (peek() != ')') throw IllegalStateException()
                pos++
                return v
            }
            val start = pos
            while (peek().isDigit() || peek() == '.') pos++
            if (start == pos) throw IllegalStateException()
            return s.substring(start, pos).toDouble()
        }
    }
}
