package kz.docflow.app

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class UpdatesTest {
    private fun json(url: String, digest: String) =
        """{"tag_name":"v0.10","assets":[{"name":"DocFlow-0.10.apk","size":5,"digest":"$digest","browser_download_url":"$url"}]}"""
    private val good = "https://github.com/MarlenGO/DocFlow/releases/download/v0.10/DocFlow-0.10.apk"
    private val hash = "a".repeat(64)

    @Test fun comparesNumbersNotText() {
        assertTrue(Updates.newer("0.10", "0.9")); assertTrue(Updates.newer("1.0", "0.9.9"))
        assertFalse(Updates.newer("0.2", "0.2")); assertFalse(Updates.newer("0.2", "0.2.1"))
    }
    @Test fun readsRelease() = assertEquals(Release("0.10", good, 5, hash), Updates.parse(json(good, "sha256:$hash")))
    @Test fun rejectsForeignLinkAndMissingHash() {
        assertNull(Updates.parse(json("https://example.com/x.apk", "sha256:$hash"))); assertNull(Updates.parse(json(good, "")))
    }
}
