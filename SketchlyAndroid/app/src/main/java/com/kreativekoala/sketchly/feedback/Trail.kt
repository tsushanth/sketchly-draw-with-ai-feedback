package com.kreativekoala.sketchly.feedback

import com.kreativekoala.enjoy.SessionTrail
import java.io.FileNotFoundException
import java.io.IOException

/**
 * Sketchly's glue for RatingKit-Android's [SessionTrail]: what the person just did rides on an "Enjoying Sketchly?" Yes / No
 * (via `Enjoy.setContextProvider` in SketchlyApplication, and [ReasonsSink] for the server copy). Without it a plain No arrives
 * with placement only and says nothing about what went wrong (same gap as SurfSense h-db7886b2b1).
 *
 * Action ids, outcomes, short codes and timings only: never a file path, a drawing, typed text or an exception message.
 * Memory only, like [SessionTrail.record]: no disk, no network.
 */
object Trail {
    /** Save the canvas (the "get feedback" tap saves first). */
    const val SAVE_DRAWING = "save_drawing"
    /** On-device feedback on a saved drawing. */
    const val AI_FEEDBACK = "ai_feedback"
    /** Reopen a drawing from the gallery to keep drawing. */
    const val OPEN_DRAWING = "open_drawing"

    private val CODE_CHARS = Regex("[^A-Za-z0-9_.:-]")

    /** Where records go. Tests swap it; the app always uses [SessionTrail.record]. */
    @Volatile internal var sink: (action: String, outcome: String, durationMs: Long, code: String?) -> Unit =
        { a, o, d, c -> SessionTrail.record(a, o, d, c) }

    /** A short, stable code for [t]: `no_file`, `io`, `out_of_memory`, or the class name. Never the message. */
    fun code(t: Throwable?): String {
        if (t == null) return "error"
        val raw = when (t) {
            is FileNotFoundException -> "no_file"
            is IOException -> "io"
            is OutOfMemoryError -> "out_of_memory"
            else -> t.javaClass.simpleName.ifEmpty { "error" }
        }
        return sanitize(raw)
    }

    internal fun sanitize(raw: String): String = raw.replace(CODE_CHARS, "_").take(40).ifEmpty { "error" }

    fun ok(action: String, durationMs: Long) = record(action, SessionTrail.OK, durationMs, null)

    fun failed(action: String, durationMs: Long, code: String) = record(action, SessionTrail.FAILED, durationMs, sanitize(code))

    fun failed(action: String, durationMs: Long, error: Throwable?) = failed(action, durationMs, code(error))

    /** Stopped without a failure (free daily feedback used up): cancelled, with a short reason code. */
    fun cancelled(action: String, durationMs: Long, code: String? = null) =
        record(action, SessionTrail.CANCELLED, durationMs, code?.let { sanitize(it) })

    private fun record(action: String, outcome: String, durationMs: Long, code: String?) {
        try { sink(action, outcome, durationMs.coerceAtLeast(0L), code) } catch (_: Throwable) {}
    }
}
