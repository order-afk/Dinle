package app.dinle.tts

/**
 * The progress callback handed to `OfflineTts.generateWithConfigAndCallback`; returning 0 stops generation.
 *
 * Why a named class and not a lambda: sherpa-onnx's JNI looks the callback up with
 * `GetMethodID(cls, "invoke", "([F)Ljava/lang/Integer;")`. Kotlin 2.x compiles lambdas through invokedynamic
 * into `$$ExternalSyntheticLambda` classes that only have the erased `invoke(Object): Object`, so the lookup
 * fails and the app aborts with a pending NoSuchMethodError. Overriding the generic `Function1.invoke` with a
 * concrete `FloatArray` parameter makes kotlinc emit `invoke([F)Ljava/lang/Integer;` (boxed return, because it
 * overrides a generic return type) plus the erased bridge. Kept by name in proguard-rules.pro.
 */
class SherpaProgressCallback(private val isCancelled: () -> Boolean) : Function1<FloatArray, Int> {
    override fun invoke(samples: FloatArray): Int = if (isCancelled()) STOP else CONTINUE

    private companion object {
        const val STOP = 0
        const val CONTINUE = 1
    }
}
