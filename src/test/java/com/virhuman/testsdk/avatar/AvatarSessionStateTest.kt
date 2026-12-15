package com.virhuman.testsdk.avatar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AvatarSessionStateTest {

    @Test
    fun `sealed state flags reflect session readiness and recording accurately`() {
        assertFalse(AvatarSessionState.Idle.isSessionReady)
        assertTrue(AvatarSessionState.InitializingSdk.isConnectingOrInitializing)
        assertTrue(AvatarSessionState.ConnectingStream(1).isConnectingOrInitializing)

        val ready = AvatarSessionState.Ready()
        assertTrue(ready.isSessionReady)
        assertFalse(ready.isRecordingActive)

        val recording = AvatarSessionState.Recording
        assertTrue(recording.isSessionReady)
        assertTrue(recording.isRecordingActive)

        val speaking = AvatarSessionState.Speaking()
        assertTrue(speaking.isSessionReady)
        assertFalse(speaking.isRecordingActive)
    }

    @Test
    fun `retryable error codes transition to Retrying until MAX_RETRY_COUNT is reached`() {
        val attempt1 = AvatarRetryPolicy.resolveErrorTransition(0, "700003", "stream timeout")
        assertTrue(attempt1 is AvatarSessionState.Retrying)
        assertEquals(1, (attempt1 as AvatarSessionState.Retrying).attempt)
        assertEquals(1000L, AvatarRetryPolicy.computeBackoffMs(attempt1.attempt))

        val attempt3 = AvatarRetryPolicy.resolveErrorTransition(2, "10170", "session invalid")
        assertTrue(attempt3 is AvatarSessionState.Retrying)
        assertEquals(3, (attempt3 as AvatarSessionState.Retrying).attempt)
        assertEquals(3000L, AvatarRetryPolicy.computeBackoffMs(attempt3.attempt))

        val exhausted = AvatarRetryPolicy.resolveErrorTransition(3, "11203", "auth error")
        assertTrue(exhausted is AvatarSessionState.Error)
        assertFalse((exhausted as AvatarSessionState.Error).recoverable)
    }

    @Test
    fun `non-retryable error code fails immediately without retry`() {
        val state = AvatarRetryPolicy.resolveErrorTransition(0, "10001", "invalid param")
        assertTrue(state is AvatarSessionState.Error)
        assertEquals("10001", (state as AvatarSessionState.Error).errorCode)
    }
}
