package app.screenclock.domain.desk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperCatalogTest {
    @Test
    fun curatedCatalogContainsOnlyVerifiedHttpsPublicDomainOrCc0Items() {
        assertTrue(OnlineWallpaperCatalog.items.size >= 5)
        val ids = OnlineWallpaperCatalog.items.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
        for (item in OnlineWallpaperCatalog.items) {
            assertTrue(item.license == WallpaperLicense.PublicDomain || item.license == WallpaperLicense.CC0)
            val parsed = validateOnlineWallpaperUrl(item.url)
            assertTrue("Curated URL must pass validation: ${item.url}", parsed.isSuccess)
            assertEquals(WallpaperMediaKind.Image, parsed.getOrThrow().second)
            assertNotNull(OnlineWallpaperCatalog.byId(item.id))
        }
    }

    @Test
    fun urlValidatorEnforcesHttpsAndBlocksLocalHosts() {
        assertTrue(validateOnlineWallpaperUrl("").isFailure)
        assertTrue(validateOnlineWallpaperUrl("http://example.com/a.jpg").isFailure)
        assertTrue(validateOnlineWallpaperUrl("https://localhost/a.png").isFailure)
        assertTrue(validateOnlineWallpaperUrl("https://127.0.0.1/a.png").isFailure)
        assertTrue(validateOnlineWallpaperUrl("https://192.168.1.2/a.mp4").isFailure)
        assertTrue(validateOnlineWallpaperUrl("https://10.0.0.5/a.jpg").isFailure)
        assertTrue(validateOnlineWallpaperUrl("https://172.16.0.1/a.jpg").isFailure)
        assertTrue(validateOnlineWallpaperUrl("https://169.254.169.254/latest/meta-data").isFailure)
        assertTrue(validateOnlineWallpaperUrl("https://[::1]/a.png").isFailure)
        assertTrue(validateOnlineWallpaperUrl("https://user:pass@example.com/a.jpg").isFailure)

        val img = validateOnlineWallpaperUrl("https://images-assets.nasa.gov/image/PIA25433/PIA25433~medium.jpg")
        assertTrue(img.isSuccess)
        assertEquals(WallpaperMediaKind.Image, img.getOrThrow().second)

        val video = validateOnlineWallpaperUrl("https://cdn.example.org/loops/rain-night.mp4")
        assertTrue(video.isSuccess)
        assertEquals(WallpaperMediaKind.Video, video.getOrThrow().second)
    }
}
