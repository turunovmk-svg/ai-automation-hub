package com.minis.aiautomationhub.integration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TikTokPublisherPolicyTest {
    @Test
    fun uploadUrlMustBeHttpsAndInsideTikTokApiDomain() {
        assertTrue(isAllowedTikTokUploadUrl("https://open-upload.tiktokapis.com/video/?upload_id=abc&upload_token=secret"))
        assertFalse(isAllowedTikTokUploadUrl("http://open-upload.tiktokapis.com/video/"))
        assertFalse(isAllowedTikTokUploadUrl("https://tiktokapis.com.evil.example/upload"))
        assertFalse(isAllowedTikTokUploadUrl("https://evil.tiktokapis.com/upload"))
        assertFalse(isAllowedTikTokUploadUrl("https://tiktokapis.com/upload"))
        assertFalse(isAllowedTikTokUploadUrl("https://evil.example@open-upload.tiktokapis.com/upload"))
        assertFalse(isAllowedTikTokUploadUrl("https://open-upload.tiktokapis.com:8443/upload"))
        assertFalse(isAllowedTikTokUploadUrl("https://127.0.0.1/upload"))
    }

    @Test
    fun uploadChunkPlanHonorsBoundsAndSmallFiles() {
        assertNull(tikTokUploadChunkSize(0))
        assertNull(tikTokUploadChunkSize(513L * 1024L * 1024L))
        assertEquals(1024, tikTokUploadChunkSize(1024))
        assertEquals(5 * 1024 * 1024, tikTokUploadChunkSize(8L * 1024L * 1024L))
        assertEquals(2, tikTokUploadChunkCount(8L * 1024L * 1024L, 5 * 1024 * 1024))
        assertNull(tikTokUploadChunkCount(1, 0))
    }
}
