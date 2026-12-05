package com.lemonsquarexl.autoskillex.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import com.lemonsquarexl.autoskillex.state.RotationRepository
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class AutoSkillexAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        RotationRepository.init(applicationContext)
        RotationRepository.setAccessibilityConnected(true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // No window package filtering required.
    }

    override fun onInterrupt() {
        // No ongoing speech/feedback to interrupt.
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        RotationRepository.setAccessibilityConnected(false)
        super.onDestroy()
    }

    /**
     * Dispatches a single-point touch down -> hold [holdMs] -> touch up gesture at raw screen
     * coordinates ([x], [y]), suspending until GestureResultCallback completes or cancels.
     */
    suspend fun tapAt(x: Float, y: Float, holdMs: Long): Boolean {
        val safeX = x.coerceAtLeast(1f)
        val safeY = y.coerceAtLeast(1f)
        val path = Path().apply {
            moveTo(safeX, safeY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, holdMs.coerceAtLeast(1L))
        val gesture = GestureDescription.Builder()
            .addStroke(stroke)
            .build()

        return suspendCancellableCoroutine { continuation ->
            val dispatchRunnable = Runnable {
                if (!continuation.isActive) return@Runnable
                val dispatched = dispatchGesture(
                    gesture,
                    object : GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            if (continuation.isActive) continuation.resume(true)
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            if (continuation.isActive) continuation.resume(false)
                        }
                    },
                    mainHandler
                )
                if (!dispatched && continuation.isActive) {
                    continuation.resume(false)
                }
            }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                dispatchRunnable.run()
            } else {
                mainHandler.post(dispatchRunnable)
            }
        }
    }

    companion object {
        @Volatile
        var instance: AutoSkillexAccessibilityService? = null
            private set
    }
}
