package com.minis.aiautomationhub.ui

/**
 * Respect Android's system animator scale, including the system "Remove animations"
 * accessibility setting. Zero-duration transitions retain state changes without motion.
 */
internal fun hubMotionDuration(durationMillis: Int): Int =
    if (android.animation.ValueAnimator.areAnimatorsEnabled()) durationMillis.coerceAtLeast(0) else 0
