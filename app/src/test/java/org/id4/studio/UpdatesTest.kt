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

    private val lab = Updates.Channel.LAB
    private val labTag = "lab-v0.1.0-beta.5"
    private val labName = "0.1.0-beta.5-lab"
    private val labAsset = "ID4-Studio-Lab-0.1.0-beta.5.apk"
    private val labUrl = Updates.SITE + "/download/$labTag/$labAsset"
    private val labJson = """[{"tag_name":"$labTag","html_url":"${Updates.SITE}/tag/$labTag",
        "draft":false,"prerelease":true,"assets":[{"browser_download_url":"$labUrl",
        "name":"$labAsset","size":4000000,"digest":"sha256:$hash"}]}]"""

    @Test fun installedChannelIsBoundToBuild() {
        val debug = android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE
        assertEquals(lab, Updates.channel("org.id4.studio.lab", 0, labName, 100005))
        assertEquals(Updates.Channel.PRODUCTION, Updates.channel("org.id4.studio", 0, tag.drop(1), 100002))
        assertNull(Updates.channel(lab.id, debug, labName, 100005))
        assertNull(Updates.channel(lab.id, 0, "0.1.0-beta.4-lab", 100004))
        assertNull(Updates.channel(lab.id, 0, "0.1.0-lab", 100099))
        assertNull(Updates.channel(lab.id, 0, labName, 100006))
        assertNull(Updates.channel(lab.id, 0, labName.removeSuffix("-lab"), 100005))
        assertNull(Updates.channel("other.lab", 0, labName, 100005))
    }

    @Test fun labReleaseSelectionIsStrict() {
        fun choose(body: String, current: Long = 100004) = Updates.select(current, true, lab) { body }
        val offer = requireNotNull(choose(labJson))
        assertEquals(labTag, offer.tag)
        assertEquals(labUrl, offer.url)
        assertEquals(100005L, offer.code)
        assertEquals(hash, offer.hash)
        val newer = labJson.replace("beta.5", "beta.6")
        assertEquals(100006L, choose(newer, 100005)!!.code)
        val mixed = newer.dropLast(1) + "," + labJson.drop(1)
        assertEquals(100006L, choose(mixed)!!.code)
        assertNull(choose(labJson, 100005))
        assertNull(choose(labJson, 100006))
        assertNull(choose(labJson.replace("beta.5", "beta.4"), 0))
        assertNull(choose(labJson.replace("-beta.5", "").replace("true", "false")))
        assertNull(choose(labJson.replace("beta.5", "beta.05")))
        assertNull(choose(labJson.replace("lab-v", "v")))
        assertNull(choose(labJson.replace("true", "false")))
        assertNull(choose(labJson.replace("false", "true")))
        assertNull(choose(labJson.replace("H1B0B0", "mirror")))
        assertNull(choose(labJson.replace(labUrl, url)))
        assertNull(choose(labJson.replace("\"name\":\"$labAsset\"", "\"name\":\"wrong.apk\"")))
        assertNull(choose(labJson.replace("4000000", "40000000")))
        assertNull(choose(labJson.replace(hash, "invalid")))
        assertNull(choose(json, 0))
        assertNull(Updates.select(0, true) { labJson })
        assertNull(Updates.select(0, false, lab) { labJson })
        assertThrows(IOException::class.java) { Updates.select(100005, true, lab) { throw IOException() } }
    }

    @Test fun labArchiveMustMatchOfferAndInstalledSigner() {
        val offer = Updates.select(100004, true, lab) { labJson }!!
        fun verifyLab(candidate: Updates.Offer = offer, name: String = labName,
                      id: String = "org.id4.studio.lab", signer: Byte = 1, digest: String = hash,
                      flags: Int = 0, version: Long = 100005, current: Long = 100004) =
            Updates.verify(candidate, digest, current, version, name, id, byteArrayOf(1),
                byteArrayOf(signer), lab, flags)
        verifyLab()
        val next = Updates.select(100005, true, lab) { labJson.replace("beta.5", "beta.6") }!!
        verifyLab(next, "0.1.0-beta.6-lab", version = 100006, current = 100005)
        assertThrows(IllegalStateException::class.java) { verifyLab(signer = 2) }
        assertThrows(IllegalStateException::class.java) { verifyLab(current = 100005) }
        assertThrows(IllegalStateException::class.java) { verifyLab(current = 100006) }
        assertThrows(IllegalStateException::class.java) { verifyLab(version = 100006) }
        assertThrows(IllegalStateException::class.java) { verifyLab(id = "org.id4.studio") }
        assertThrows(IllegalStateException::class.java) { verifyLab(name = "0.1.0-beta.5") }
        assertThrows(IllegalStateException::class.java) { verifyLab(digest = "b".repeat(64)) }
        assertThrows(IllegalStateException::class.java) { verifyLab(offer.copy(url = url)) }
        assertThrows(IllegalStateException::class.java) { verifyLab(offer.copy(size = 0)) }
        assertThrows(IllegalStateException::class.java) {
            verifyLab(flags = android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)
        }
    }

    @Test fun debugIsBlockedAtBothEntryPoints() {
        val debug = object : android.content.ContextWrapper(org.robolectric.RuntimeEnvironment.getApplication()) {
            override fun getApplicationInfo() = android.content.pm.ApplicationInfo(super.getApplicationInfo()).apply {
                flags = flags or android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE
            }
            override fun getSystemService(name: String): Any? = throw AssertionError("Unexpected service request: $name")
        }
        val offer = Updates.select(100004, true, lab) { labJson }!!
        assertThrows(IllegalStateException::class.java) { Updates.query(debug) }
        assertThrows(IllegalStateException::class.java) { Updates.download(debug, offer) }
    }
}
