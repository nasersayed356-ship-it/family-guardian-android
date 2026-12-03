package com.familyguardian.child

/**
 * HTTP responses that are normally temporary and safe for WorkManager retry.
 * Authentication/validation failures must not be retried indefinitely.
 */
internal fun shouldRetryHttpStatus(statusCode: Int): Boolean =
    statusCode == 408 || statusCode == 425 || statusCode == 429 || statusCode in 500..599
