package io.github.ezoushen.blur

import android.os.SystemClock
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicLongArray

/** Debug-port-only aggregate metrics; no per-frame logging or event retention. */
object DebugBlurMetrics {
    private const val HISTOGRAM_BUCKETS = 256
    private val measurementStartedNs = AtomicLong(SystemClock.elapsedRealtimeNanos())
    private val requests = AtomicLong(); private val successes = AtomicLong(); private val failures = AtomicLong(); private val skipped = AtomicLong(); private val latencyTotalNs = AtomicLong()
    private val latencyHistogram = AtomicLongArray(HISTOGRAM_BUCKETS)
    private val blurViewsCreated = AtomicLong(); private val blurViewsDestroyed = AtomicLong(); private val attached = AtomicLong(); private val detached = AtomicLong(); private val captureStarted = AtomicLong(); private val captureStopped = AtomicLong(); private val frameCallbacks = AtomicLong(); private val renderedFrames = AtomicLong(); private val renderFailures = AtomicLong(); private val eglCreated = AtomicLong(); private val eglDestroyed = AtomicLong(); private val outputSurfacesCreated = AtomicLong(); private val outputSurfacesDestroyed = AtomicLong(); private val controllersCreated = AtomicLong(); private val controllersReleased = AtomicLong()
    private val activeBlurViews = AtomicLong(); private val activeCaptureLoops = AtomicLong(); private val activeEglContexts = AtomicLong(); private val activeOutputSurfaces = AtomicLong(); private val activeControllers = AtomicLong(); private val instrumentationErrors = AtomicLong()

    fun reset() {
        measurementStartedNs.set(SystemClock.elapsedRealtimeNanos())
        listOf(requests, successes, failures, skipped, latencyTotalNs, blurViewsCreated, blurViewsDestroyed, attached, detached, captureStarted, captureStopped, frameCallbacks, renderedFrames, renderFailures, eglCreated, eglDestroyed, outputSurfacesCreated, outputSurfacesDestroyed, controllersCreated, controllersReleased, instrumentationErrors).forEach { it.set(0) }
        for (index in 0 until HISTOGRAM_BUCKETS) latencyHistogram.set(index, 0)
    }

    fun request(): Long = SystemClock.elapsedRealtimeNanos().also { requests.incrementAndGet() }
    fun result(startNs: Long, success: Boolean) {
        val latencyNs = (SystemClock.elapsedRealtimeNanos() - startNs).coerceAtLeast(0)
        latencyTotalNs.addAndGet(latencyNs)
        latencyHistogram.incrementAndGet((latencyNs / 1_000_000L).coerceAtMost((HISTOGRAM_BUCKETS - 1).toLong()).toInt())
        if (success) successes.incrementAndGet() else failures.incrementAndGet()
    }
    fun skippedCapture() = skipped.incrementAndGet()
    fun blurViewCreated() = blurViewsCreated.incrementAndGet()
    fun blurViewDestroyed() = blurViewsDestroyed.incrementAndGet()
    fun attached() { attached.incrementAndGet(); activeBlurViews.incrementAndGet() }
    fun detached() { detached.incrementAndGet(); decrement(activeBlurViews) }
    fun captureStarted() { captureStarted.incrementAndGet(); activeCaptureLoops.incrementAndGet() }
    fun captureStopped() { captureStopped.incrementAndGet(); decrement(activeCaptureLoops) }
    fun frameCallback() = frameCallbacks.incrementAndGet()
    fun renderedFrame() = renderedFrames.incrementAndGet()
    fun renderFailure() = renderFailures.incrementAndGet()
    fun eglCreated() { eglCreated.incrementAndGet(); activeEglContexts.incrementAndGet() }
    fun eglDestroyed() { eglDestroyed.incrementAndGet(); decrement(activeEglContexts) }
    fun outputSurfaceCreated() { outputSurfacesCreated.incrementAndGet(); activeOutputSurfaces.incrementAndGet() }
    fun outputSurfaceDestroyed() { outputSurfacesDestroyed.incrementAndGet(); decrement(activeOutputSurfaces) }
    fun controllerCreated() { controllersCreated.incrementAndGet(); activeControllers.incrementAndGet() }
    fun controllerReleased() { controllersReleased.incrementAndGet(); decrement(activeControllers) }
    fun instrumentationError() = instrumentationErrors.incrementAndGet()

    fun snapshotJson(state: String, memoryJson: String): String {
        val elapsedNs = (SystemClock.elapsedRealtimeNanos() - measurementStartedNs.get()).coerceAtLeast(0)
        val elapsedSeconds = elapsedNs / 1_000_000_000.0
        val requestCount = requests.get(); val successCount = successes.get()
        return """{"schemaVersion":1,"state":"$state","elapsedMs":${elapsedNs / 1_000_000L},"pixelCopy":{"requests":$requestCount,"successes":$successCount,"failures":${failures.get()},"skipped":${skipped.get()},"averageLatencyMs":${decimal(if (requestCount == 0L) 0.0 else latencyTotalNs.get().toDouble() / requestCount / 1_000_000.0)},"p50LatencyMs":${percentile(0.50)},"p90LatencyMs":${percentile(0.90)},"p95LatencyMs":${percentile(0.95)},"requestsPerSecond":${decimal(rate(requestCount, elapsedSeconds))},"successesPerSecond":${decimal(rate(successCount, elapsedSeconds))}},"blur":{"frameCallbacks":${frameCallbacks.get()},"renderedFrames":${renderedFrames.get()},"renderFailures":${renderFailures.get()}},"lifecycle":{"blurViewsCreated":${blurViewsCreated.get()},"blurViewsDestroyed":${blurViewsDestroyed.get()},"attached":${attached.get()},"detached":${detached.get()},"captureStarted":${captureStarted.get()},"captureStopped":${captureStopped.get()},"eglCreated":${eglCreated.get()},"eglDestroyed":${eglDestroyed.get()},"outputSurfacesCreated":${outputSurfacesCreated.get()},"outputSurfacesDestroyed":${outputSurfacesDestroyed.get()},"controllersCreated":${controllersCreated.get()},"controllersReleased":${controllersReleased.get()}},"active":{"blurViews":${activeBlurViews.get()},"captureLoops":${activeCaptureLoops.get()},"eglContexts":${activeEglContexts.get()},"outputSurfaces":${activeOutputSurfaces.get()},"controllers":${activeControllers.get()}},"instrumentationErrors":${instrumentationErrors.get()},"memory":$memoryJson}"""
    }

    private fun percentile(target: Double): Long { val total = successes.get() + failures.get(); if (total == 0L) return 0; val rank = kotlin.math.ceil(total * target).toLong().coerceAtLeast(1); var cumulative = 0L; for (index in 0 until HISTOGRAM_BUCKETS) { cumulative += latencyHistogram.get(index); if (cumulative >= rank) return index.toLong() }; return (HISTOGRAM_BUCKETS - 1).toLong() }
    private fun rate(count: Long, seconds: Double): Double = if (seconds <= 0.0) 0.0 else count / seconds
    private fun decimal(value: Double): String = "%.3f".format(java.util.Locale.US, value)
    private fun decrement(counter: AtomicLong) { counter.updateAndGet { value -> (value - 1L).coerceAtLeast(0L) } }
}
