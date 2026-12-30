package org.id4.studio

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdatesTest {
    private val hash = "a".repeat(64)
    private val tag = "v0.1.0-beta.2"
    private val url = "${Updates.SITE}/download/$tag/ID4-Studio-$tag.apk"
    private val json = """[{"tag_name":"$tag","html_url":"${Updates.SITE}/tag/$tag",
        "draft":false,"prerelease":true,"assets":[{"browser_download_url":"$url",
        "size":4000000,"digest":"sha256:$hash"}]}]"""

    @Test fun channelsAndNetwork() {
        assertNull(Updates.select(100001,false) { json })
        assertNull(Updates.select(100002,true) { json })
        assertNull(Updates.select(100001,true) { json.replace("H1B0B0","other") })
        assertNull(Updates.select(100001,true) { json.replace(hash,"broken") })
        assertNull(Updates.select(100001,true) { json.replace("false","true") })
        assertEquals(100099L, Updates.select(100001,false) {
            json.replace("-beta.2","").replace("true","false")
        }!!.code)
        assertThrows(IOException::class.java) { Updates.select(0,true) { throw IOException() } }
    }
    @Test fun identity() {
        val offer = Updates.select(100001,true) { json }!!
        fun checkUpdate(version: Long = 100002, signer: Byte = 1, digest: String = hash,
                        id: String = "org.id4.studio", current: Long = 100001) =
            Updates.verify(offer,digest,current,version,tag.drop(1),id,byteArrayOf(1),byteArrayOf(signer))
        checkUpdate()
        assertThrows(IllegalStateException::class.java) { checkUpdate(signer = 2) }
        assertThrows(IllegalStateException::class.java) { checkUpdate(current = 100003) }
        assertThrows(IllegalStateException::class.java) { checkUpdate(version = 100001) }
        assertThrows(IllegalStateException::class.java) { checkUpdate(id = "wrong") }
        assertThrows(IllegalStateException::class.java) { checkUpdate(digest = "bad") }
    }
}
