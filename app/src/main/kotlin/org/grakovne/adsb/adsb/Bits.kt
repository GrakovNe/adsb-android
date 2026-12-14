package org.grakovne.adsb.adsb

/**
 * 112-bit Mode S word helpers. MSG bit numbering is 1-based and counts from the most
 * significant bit, exactly like the tables in Junzi Sun's "The 1090 Megahertz Riddle":
 * bits 1-5 DF, 6-8 CA, 9-32 ICAO, 33-88 ME, 89-112 PI.
 */
object Bits {
  fun toBits(word: String): IntArray {
    val bits = IntArray(word.length * 4)
    for (i in word.indices) {
      val nibble = word[i].digitToIntOrNull(16) ?: error("not a hex word: $word")
      for (b in 0..3) bits[i * 4 + b] = (nibble shr (3 - b)) and 1
    }
    return bits
  }

  /** [start] is 1-based, like the book's field tables. */
  fun take(
    bits: IntArray,
    start: Int,
    n: Int,
  ): Long {
    var v = 0L
    for (i in start until start + n) v = (v shl 1) or bits[i - 1].toLong()
    return v
  }

  /** Python-style modulo: the result always has the sign of [m], never negative. */
  fun mod(
    a: Long,
    m: Long,
  ): Long = ((a % m) + m) % m
}
