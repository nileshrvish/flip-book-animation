package com.flipbookstudio.app.ai


import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/** Picture filters that turn an AI picture into a drawing medium. */
enum class StyleFilter { NONE, PIXEL, CEL, COMIC, FLAT, PAPER, WATERCOLOR, CHALK, GOLD_LINE, GLOW_LINE, LOW_POLY }

/**
 * Non-photorealistic filters on ARGB pixels (no Android classes, so they also run in tests).
 * Sizes here are for a picture about 1188×2112.
 */
object Stylize {

    fun apply(f: StyleFilter, px: IntArray, w: Int, h: Int, seed: Int = 1): IntArray = when (f) {
        StyleFilter.NONE -> px
        StyleFilter.PIXEL -> pixel(enhance(px, 1.3f), w, h, 9)
        StyleFilter.CEL -> cel(enhance(px, 1.3f), w, h, colors = 10, ink = 0.22f, halftone = false)
        StyleFilter.COMIC -> cel(enhance(px, 1.5f), w, h, colors = 8, ink = 0.18f, halftone = true)
        StyleFilter.FLAT -> flat(enhance(px, 1.35f), w, h)
        StyleFilter.PAPER -> paper(enhance(px, 1.35f), w, h, seed)
        StyleFilter.WATERCOLOR -> watercolor(enhance(px, 1.2f), w, h, seed)
        StyleFilter.CHALK -> chalk(enhance(px, 1.2f), w, h, seed)
        StyleFilter.GOLD_LINE -> lineArt(px, w, h, glow = false, seed = seed)
        StyleFilter.GLOW_LINE -> lineArt(px, w, h, glow = true, seed = seed)
        StyleFilter.LOW_POLY -> lowPoly(px, w, h, seed)
    }

    // ---------------- basics ----------------

    private fun r(c: Int) = c shr 16 and 255
    private fun g(c: Int) = c shr 8 and 255
    private fun b(c: Int) = c and 255
    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
    private fun rgbF(r: Float, g: Float, b: Float) = rgb(r.toInt(), g.toInt(), b.toInt())
    private fun luma(c: Int) = (0.299f * r(c) + 0.587f * g(c) + 0.114f * b(c)) / 255f
    private fun mix(a: Int, b2: Int, t: Float) = rgbF(r(a) + (r(b2) - r(a)) * t, g(a) + (g(b2) - g(a)) * t, b(a) + (b(b2) - b(a)) * t)

    /** Separable box blur, applied twice (close to a Gaussian). */
    fun blur(px: IntArray, w: Int, h: Int, radius: Int): IntArray {
        if (radius <= 0) return px.copyOf()
        var src = px
        repeat(2) {
            val tmp = IntArray(w * h)
            val out = IntArray(w * h)
            val n = radius * 2 + 1
            for (y in 0 until h) {
                var sr = 0; var sg = 0; var sb = 0
                for (k in -radius..radius) { val c = src[y * w + k.coerceIn(0, w - 1)]; sr += r(c); sg += g(c); sb += b(c) }
                for (x in 0 until w) {
                    tmp[y * w + x] = rgb(sr / n, sg / n, sb / n)
                    val a = src[y * w + (x - radius).coerceIn(0, w - 1)]; val c = src[y * w + (x + radius + 1).coerceIn(0, w - 1)]
                    sr += r(c) - r(a); sg += g(c) - g(a); sb += b(c) - b(a)
                }
            }
            for (x in 0 until w) {
                var sr = 0; var sg = 0; var sb = 0
                for (k in -radius..radius) { val c = tmp[k.coerceIn(0, h - 1) * w + x]; sr += r(c); sg += g(c); sb += b(c) }
                for (y in 0 until h) {
                    out[y * w + x] = rgb(sr / n, sg / n, sb / n)
                    val a = tmp[(y - radius).coerceIn(0, h - 1) * w + x]; val c = tmp[(y + radius + 1).coerceIn(0, h - 1) * w + x]
                    sr += r(c) - r(a); sg += g(c) - g(a); sb += b(c) - b(a)
                }
            }
            src = out
        }
        return src
    }

    /** Edge strength 0..~1 (Sobel on brightness). */
    fun edges(px: IntArray, w: Int, h: Int): FloatArray {
        val l = FloatArray(w * h) { luma(px[it]) }
        val e = FloatArray(w * h)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val gx = l[i - w + 1] + 2 * l[i + 1] + l[i + w + 1] - l[i - w - 1] - 2 * l[i - 1] - l[i + w - 1]
            val gy = l[i + w - 1] + 2 * l[i + w] + l[i + w + 1] - l[i - w - 1] - 2 * l[i - w] - l[i - w + 1]
            e[i] = sqrt(gx * gx + gy * gy)
        }
        return e
    }

    /**
     * Stretches the brightness so the darkest 2 % become black and the brightest 2 % white, then
     * boosts colour by [sat]. Dark or misty AI pictures otherwise turn grey in the flat-colour styles.
     */
    fun enhance(px: IntArray, sat: Float): IntArray {
        val hist = IntArray(256)
        for (c in px) hist[(luma(c) * 255).toInt().coerceIn(0, 255)]++
        fun pct(p: Float): Int { var acc = 0; val target = px.size * p; for (v in 0..255) { acc += hist[v]; if (acc >= target) return v }; return 255 }
        val lo = pct(0.02f); val hi = max(lo + 40, pct(0.98f))
        val k = 255f / (hi - lo)
        return IntArray(px.size) { i ->
            val c = px[i]
            val rr = (r(c) - lo) * k; val gg = (g(c) - lo) * k; val bb = (b(c) - lo) * k
            val l = 0.299f * rr + 0.587f * gg + 0.114f * bb
            rgbF(l + (rr - l) * sat, l + (gg - l) * sat, l + (bb - l) * sat)
        }
    }

    private fun saturate(px: IntArray, k: Float) = IntArray(px.size) { i ->
        val c = px[i]; val l = luma(c) * 255
        rgbF(l + (r(c) - l) * k, l + (g(c) - l) * k, l + (b(c) - l) * k)
    }

    /** A palette of [k] colours found with k-means on a sample of the picture. */
    private fun palette(px: IntArray, k: Int, seed: Int = 3): IntArray {
        val rnd = Random(seed)
        val sample = IntArray(min(px.size, 12000)) { px[rnd.nextInt(px.size)] }
        val cr = FloatArray(k); val cg = FloatArray(k); val cb = FloatArray(k)
        // start from colours spread over brightness
        val sorted = sample.sortedBy { luma(it) }
        for (j in 0 until k) { val c = sorted[(j + 0.5f).times(sorted.size / k.toFloat()).toInt().coerceAtMost(sorted.size - 1)]; cr[j] = r(c).toFloat(); cg[j] = g(c).toFloat(); cb[j] = b(c).toFloat() }
        repeat(8) {
            val sr = FloatArray(k); val sg = FloatArray(k); val sb = FloatArray(k); val n = IntArray(k)
            for (c in sample) {
                val j = nearest(c, cr, cg, cb)
                sr[j] += r(c).toFloat(); sg[j] += g(c).toFloat(); sb[j] += b(c).toFloat(); n[j]++
            }
            for (j in 0 until k) if (n[j] > 0) { cr[j] = sr[j] / n[j]; cg[j] = sg[j] / n[j]; cb[j] = sb[j] / n[j] }
        }
        return IntArray(k) { rgbF(cr[it], cg[it], cb[it]) }
    }

    private fun nearest(c: Int, cr: FloatArray, cg: FloatArray, cb: FloatArray): Int {
        var best = 0; var bd = Float.MAX_VALUE
        val rr = r(c); val gg = g(c); val bb = b(c)
        for (j in cr.indices) {
            val dr = rr - cr[j]; val dg = gg - cg[j]; val db = bb - cb[j]
            val d = dr * dr * 0.3f + dg * dg * 0.59f + db * db * 0.11f
            if (d < bd) { bd = d; best = j }
        }
        return best
    }

    /** Index of the palette colour of every pixel. */
    private fun quantize(px: IntArray, pal: IntArray): IntArray {
        val cr = FloatArray(pal.size) { r(pal[it]).toFloat() }; val cg = FloatArray(pal.size) { g(pal[it]).toFloat() }; val cb = FloatArray(pal.size) { b(pal[it]).toFloat() }
        return IntArray(px.size) { nearest(px[it], cr, cg, cb) }
    }

    private fun grain(w: Int, h: Int, seed: Int, cell: Int): FloatArray {
        // smooth value noise for paper and board textures, -1..1
        val gw = w / cell + 2; val gh = h / cell + 2
        val rnd = Random(seed)
        val grid = FloatArray(gw * gh) { rnd.nextFloat() * 2 - 1 }
        return FloatArray(w * h) { i ->
            val x = (i % w).toFloat() / cell; val y = (i / w).toFloat() / cell
            val x0 = x.toInt(); val y0 = y.toInt(); val fx = x - x0; val fy = y - y0
            val a = grid[y0 * gw + x0]; val b2 = grid[y0 * gw + x0 + 1]; val c = grid[(y0 + 1) * gw + x0]; val d = grid[(y0 + 1) * gw + x0 + 1]
            (a + (b2 - a) * fx) * (1 - fy) + (c + (d - c) * fx) * fy
        }
    }

    // ---------------- styles ----------------

    fun pixel(px: IntArray, w: Int, h: Int, block: Int): IntArray {
        val out = IntArray(w * h)
        for (by in 0 until h step block) for (bx in 0 until w step block) {
            var sr = 0; var sg = 0; var sb = 0; var n = 0
            for (y in by until min(h, by + block)) for (x in bx until min(w, bx + block)) { val c = px[y * w + x]; sr += r(c); sg += g(c); sb += b(c); n++ }
            fun q(v: Int) = ((v / n * 4 + 127) / 255) * 255 / 4
            val c = rgb(q(sr), q(sg), q(sb))
            for (y in by until min(h, by + block)) for (x in bx until min(w, bx + block)) out[y * w + x] = c
        }
        return out
    }

    /** Flat colour areas with black ink outlines (2D hand drawn, rotoscope, comic). */
    private fun cel(px: IntArray, w: Int, h: Int, colors: Int, ink: Float, halftone: Boolean): IntArray {
        val smooth = blur(px, w, h, 3)
        val pal = palette(smooth, colors)
        val idx = quantize(smooth, pal)
        val e = edges(blur(px, w, h, 1), w, h)
        val out = IntArray(w * h)
        for (i in out.indices) {
            var c = pal[idx[i]]
            val x = i % w; val y = i / w
            // outlines: strong edges, plus borders between colour areas
            val border = (x + 1 < w && idx[i + 1] != idx[i]) || (y + 1 < h && idx[i + w] != idx[i])
            if (e[i] > ink * 2.2f || (border && e[i] > ink * 0.6f)) c = rgb(28, 22, 30)
            else if (halftone && luma(c) < 0.42f) {
                // halftone dots in the shadows
                val cx = (x % 10) - 5; val cy = (y % 10) - 5
                val rad = (0.42f - luma(c)) * 14f
                if (cx * cx + cy * cy < rad * rad) c = mix(c, rgb(20, 15, 25), 0.6f)
            }
            out[i] = c
        }
        return out
    }

    /** Clean flat shapes, no outlines (premium flat vector). */
    private fun flat(px: IntArray, w: Int, h: Int): IntArray {
        val smooth = blur(px, w, h, 6)
        val pal = palette(saturate(smooth, 1.15f), 7)
        val idx = quantize(smooth, pal)
        return IntArray(w * h) { pal[idx[it]] }
    }

    /** Layers of coloured paper with soft drop shadows. */
    private fun paper(px: IntArray, w: Int, h: Int, seed: Int): IntArray {
        val smooth = blur(px, w, h, 7)
        val pal = palette(smooth, 6).sortedBy { luma(it) }.toIntArray()
        val idx = quantize(smooth, pal)
        val tex = grain(w, h, seed, 6)
        val off = 7
        return IntArray(w * h) { i ->
            val x = i % w; val y = i / w
            var c = pal[idx[i]]
            // a lighter layer above and to the left casts a shadow onto this one
            val sx = x - off; val sy = y - off
            if (sx >= 0 && sy >= 0 && idx[sy * w + sx] > idx[i]) c = mix(c, rgb(0, 0, 0), 0.28f)
            val n = tex[i] * 10f
            rgbF(r(c) + n, g(c) + n, b(c) + n)
        }
    }

    /** Soft washes, darker pigment at the edges of colour areas, paper texture. */
    private fun watercolor(px: IntArray, w: Int, h: Int, seed: Int): IntArray {
        val base = blur(px, w, h, 4)
        val pal = palette(base, 12)
        val idx = quantize(base, pal)
        val soft = blur(IntArray(w * h) { mix(pal[idx[it]], base[it], 0.35f) }, w, h, 2)
        val e = edges(soft, w, h)
        val tex = grain(w, h, seed, 5); val tex2 = grain(w, h, seed + 1, 40)
        return IntArray(w * h) { i ->
            var c = mix(soft[i], rgb(255, 252, 245), 0.18f)          // washed out, like thin paint
            c = mix(c, rgb(60, 40, 50), (e[i] * 1.6f).coerceAtMost(0.35f))   // pigment gathers at the edges
            val n = tex[i] * 7f + tex2[i] * 9f
            rgbF(r(c) + n, g(c) + n, b(c) + n)
        }
    }

    /** Coloured chalk lines and light shading on a green board. */
    private fun chalk(px: IntArray, w: Int, h: Int, seed: Int): IntArray {
        val e = edges(blur(px, w, h, 1), w, h)
        val tex = grain(w, h, seed, 30)
        val rnd = Random(seed)
        return IntArray(w * h) { i ->
            val boardN = tex[i] * 10f
            var c = rgbF(46f + boardN, 84f + boardN, 66f + boardN)
            val src = px[i]
            val chalkCol = mix(src, rgb(255, 255, 255), 0.7f)
            val line = ((e[i] - 0.05f) * 6f).coerceIn(0f, 1f)
            val shade = (luma(src) - 0.3f).coerceIn(0f, 1f) * 0.7f
            val dust = if (rnd.nextFloat() < 0.3f) 0.6f else 1f
            c = mix(c, chalkCol, max(line, shade) * dust)
            c
        }
    }

    /** Thin gold lines (or glowing light lines) on a dark navy background. */
    private fun lineArt(px: IntArray, w: Int, h: Int, glow: Boolean, seed: Int): IntArray {
        val e = edges(blur(px, w, h, 1), w, h)
        val line = FloatArray(w * h) { ((e[it] - 0.07f) * 4f).coerceIn(0f, 1f) }
        val halo = if (glow) {
            val asColor = IntArray(w * h) { val v = (line[it] * 255).toInt(); rgb(v, v, v) }
            val bl = blur(asColor, w, h, 9)
            FloatArray(w * h) { r(bl[it]) / 255f }
        } else null
        val rnd = Random(seed)
        return IntArray(w * h) { i ->
            val y = i / w
            val bgTop = if (glow) rgb(10, 8, 30) else rgb(12, 22, 48)
            val bgBottom = if (glow) rgb(28, 14, 50) else rgb(6, 12, 28)
            var c = mix(bgTop, bgBottom, y.toFloat() / h)
            val gold = mix(rgb(196, 150, 60), rgb(250, 228, 160), luma(px[i]))
            if (halo != null) c = mix(c, rgb(255, 210, 120), (halo[i] * 2.2f).coerceAtMost(0.8f))
            c = mix(c, if (glow) mix(gold, rgb(255, 255, 240), 0.5f) else gold, line[i])
            if (glow && rnd.nextFloat() < 0.0006f) c = rgb(255, 250, 220)   // sparkles
            c
        }
    }

    /** Flat-shaded triangles, like early 3D games. */
    private fun lowPoly(px: IntArray, w: Int, h: Int, seed: Int): IntArray {
        val cell = 44
        val gw = w / cell + 2; val gh = h / cell + 2
        val rnd = Random(seed)
        val vx = FloatArray(gw * gh); val vy = FloatArray(gw * gh)
        for (j in 0 until gh) for (i in 0 until gw) {
            val k = j * gw + i
            vx[k] = (i * cell + (rnd.nextFloat() - 0.5f) * cell * 0.7f).coerceIn(0f, w.toFloat())
            vy[k] = (j * cell + (rnd.nextFloat() - 0.5f) * cell * 0.7f).coerceIn(0f, h.toFloat())
        }
        val out = px.copyOf()
        val smooth = blur(px, w, h, 2)
        fun tri(a: Int, b2: Int, c: Int) {
            val minX = max(0, minOf(vx[a], vx[b2], vx[c]).toInt()); val maxX = min(w - 1, maxOf(vx[a], vx[b2], vx[c]).toInt() + 1)
            val minY = max(0, minOf(vy[a], vy[b2], vy[c]).toInt()); val maxY = min(h - 1, maxOf(vy[a], vy[b2], vy[c]).toInt() + 1)
            val cx = ((vx[a] + vx[b2] + vx[c]) / 3).toInt().coerceIn(0, w - 1); val cy = ((vy[a] + vy[b2] + vy[c]) / 3).toInt().coerceIn(0, h - 1)
            val col = smooth[cy * w + cx]
            fun side(px1: Float, py1: Float, x1: Float, y1: Float, x2: Float, y2: Float) = (px1 - x2) * (y1 - y2) - (x1 - x2) * (py1 - y2)
            for (y in minY..maxY) for (x in minX..maxX) {
                val fx = x + 0.5f; val fy = y + 0.5f
                val d1 = side(fx, fy, vx[a], vy[a], vx[b2], vy[b2]); val d2 = side(fx, fy, vx[b2], vy[b2], vx[c], vy[c]); val d3 = side(fx, fy, vx[c], vy[c], vx[a], vy[a])
                val neg = d1 < 0 || d2 < 0 || d3 < 0; val pos = d1 > 0 || d2 > 0 || d3 > 0
                if (!(neg && pos)) out[y * w + x] = col
            }
        }
        for (j in 0 until gh - 1) for (i in 0 until gw - 1) {
            val a = j * gw + i; val b2 = a + 1; val c = a + gw; val d = c + 1
            if ((i + j) % 2 == 0) { tri(a, b2, d); tri(a, d, c) } else { tri(a, b2, c); tri(b2, d, c) }
        }
        return out
    }

}
