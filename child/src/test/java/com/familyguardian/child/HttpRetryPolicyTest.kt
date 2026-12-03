package com.familyguardian.child

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpRetryPolicyTest {
    @Test fun retriesRequestTimeout() {
        assertTrue(shouldRetryHttpStatus(408))
    }

    @Test fun retriesTooEarlyAndRateLimitedResponses() {
        assertTrue(shouldRetryHttpStatus(425))
        assertTrue(shouldRetryHttpStatus(429))
    }

    @Test fun retriesServerErrors() {
        assertTrue(shouldRetryHttpStatus(500))
        assertTrue(shouldRetryHttpStatus(503))
        assertTrue(shouldRetryHttpStatus(599))
    }

    @Test fun doesNotRetryAuthenticationOrValidationFailures() {
        assertFalse(shouldRetryHttpStatus(400))
        assertFalse(shouldRetryHttpStatus(401))
        assertFalse(shouldRetryHttpStatus(403))
        assertFalse(shouldRetryHttpStatus(404))
    }

    @Test fun doesNotRetrySuccessfulOrUnexpectedStatuses() {
        assertFalse(shouldRetryHttpStatus(200))
        assertFalse(shouldRetryHttpStatus(302))
        assertFalse(shouldRetryHttpStatus(600))
    }
}
