package app.dinle.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Modifier

class SherpaProgressCallbackTest {
    // sherpa-onnx's JNI resolves the callback with GetMethodID(cls, "invoke", "([F)Ljava/lang/Integer;").
    @Test
    fun declaresTheExactMethodJniLooksUp() {
        val method = SherpaProgressCallback::class.java.getDeclaredMethod("invoke", FloatArray::class.java)
        assertEquals(java.lang.Integer::class.java, method.returnType)
        assertTrue(Modifier.isPublic(method.modifiers))
        assertFalse(Modifier.isStatic(method.modifiers))
    }

    @Test
    fun continuesUntilCancelledThenStops() {
        var cancelled = false
        val callback = SherpaProgressCallback { cancelled }
        assertEquals(1, callback(FloatArray(0)))
        cancelled = true
        assertEquals(0, callback(FloatArray(0)))
    }
}
