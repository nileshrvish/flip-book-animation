package com.flipbookstudio.app.ai

import android.content.Context
import android.graphics.Bitmap
import com.flipbookstudio.app.anime.Beat
import com.flipbookstudio.app.anime.Look
import com.flipbookstudio.app.anime.StoryPictures
import java.io.File
import java.io.IOException

enum class AiEngine { ONLINE, ON_PHONE }

/** Paints one AI picture per sentence of the story and saves them for the video. */
class AiScenes(
    private val ctx: Context, private val engine: AiEngine, private val online: OnlineSettings?,
    private val style: ArtStyle = ArtStyle.ANIME,
) {

    class Cancelled : Exception("Cancelled")

    @Volatile var cancelled = false
        set(v) { field = v; pipeline?.cancelled = v }
    @Volatile private var pipeline: LcmPipeline? = null

    companion object {
        /** On-phone picture size (a multiple of 8, close to 9:16). */
        const val PHONE_W = 448
        const val PHONE_H = 768
        const val PHONE_STEPS = 4
    }

    /**
     * Makes the pictures for [beats] into [outDir] (001.jpg, 002.jpg…). [english] holds the English
     * sentence for each beat when there is one. [onProgress] gets 0..1 and a message.
     */
    fun make(
        beats: List<Beat>, hero: Look, english: List<String>?, seed: Int, outDir: File,
        onProgress: (Float, String) -> Unit,
    ): List<File> {
        outDir.deleteRecursively(); outDir.mkdirs()
        val short = engine == AiEngine.ON_PHONE
        val prompts = beats.mapIndexed { i, b -> ScenePrompts.build(b, hero, english?.getOrNull(i), short, style) }
        val seeds = beats.indices.map { seed.toLong() * 1000 + it }
        val files = beats.indices.map { File(outDir, "%03d.jpg".format(it + 1)) }
        fun save(i: Int, b: Bitmap) {
            val cover = StoryPictures.cover(b, StoryPictures.W, StoryPictures.H)
            // online services paint the style themselves; pixel art still gets crisp pixels
            val filter = if (engine == AiEngine.ON_PHONE || style.filter == StyleFilter.PIXEL) style.filter else StyleFilter.NONE
            if (filter != StyleFilter.NONE) {
                val w = cover.width; val h = cover.height
                val px = IntArray(w * h).also { cover.getPixels(it, 0, w, 0, 0, w, h) }
                cover.setPixels(Stylize.apply(filter, px, w, h, seed + i), 0, w, 0, 0, w, h)
            }
            files[i].outputStream().use { cover.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            cover.recycle(); b.recycle()
        }
        when (engine) {
            AiEngine.ONLINE -> {
                val client = OnlineImages(online ?: throw IOException("Set up online AI first"))
                for ((i, p) in prompts.withIndex()) {
                    if (cancelled) throw Cancelled()
                    onProgress(i.toFloat() / prompts.size, "Painting scene ${i + 1} of ${prompts.size} online")
                    val pic = try { client.generate(p, seeds[i]) } catch (e: OnlineImages.ServiceError) { throw e } catch (e: IOException) {
                        // one retry for a dropped connection
                        if (cancelled) throw Cancelled()
                        client.generate(p, seeds[i])
                    }
                    save(i, pic)
                }
            }
            AiEngine.ON_PHONE -> {
                if (!ImageModel.isReady(ctx)) throw IOException("Download the AI model first (AI settings)")
                // the picture model needs the memory the voice model was using
                com.flipbookstudio.app.TtsEngine.release()
                System.gc()
                val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
                val lcm = LcmPipeline(ImageModel.dir(ctx), threads).also { pipeline = it; it.cancelled = cancelled }
                try {
                    lcm.generate(prompts, PHONE_W, PHONE_H, PHONE_STEPS, seeds, onProgress) { i, px ->
                        save(i, Bitmap.createBitmap(px, PHONE_W, PHONE_H, Bitmap.Config.ARGB_8888))
                    }
                } catch (e: LcmPipeline.Cancelled) {
                    throw Cancelled()
                } finally {
                    pipeline = null
                }
            }
        }
        onProgress(1f, "All scenes painted")
        return files
    }

}
