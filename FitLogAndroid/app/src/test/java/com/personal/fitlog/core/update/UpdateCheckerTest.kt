package com.personal.fitlog.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UpdateCheckerTest {

    // 与服务器 server/update.json 的 fitlog.update/v1 结构保持一致
    private val manifestJson = """
    {
      "schema": "fitlog.update/v1",
      "channel": "stable",
      "updatedAt": "2027-01-01T00:00:00+08:00",
      "latest": {
        "versionCode": 9,
        "versionName": "2.3.4",
        "minSupportVersionCode": 8,
        "force": false,
        "releaseNotes": ["新增应用内更新器", "修复若干问题"],
        "editions": {
          "owner": {
            "fileName": "FitLog-v2.3.4-owner.apk",
            "apkPath": "apk/FitLog-v2.3.4-owner.apk",
            "sha256": "AAAA1111",
            "sizeBytes": 20600000
          },
          "friend": {
            "fileName": "FitLog-v2.3.4-friend.apk",
            "apkPath": "apk/FitLog-v2.3.4-friend.apk",
            "sha256": "BBBB2222",
            "sizeBytes": 20600100
          }
        }
      }
    }
    """.trimIndent()

    @Test
    fun parse_readsLatestAndEditions() {
        val m = UpdateChecker.parse(manifestJson)
        assertEquals(9, m.latest?.versionCode)
        assertEquals("2.3.4", m.latest?.versionName)
        assertEquals(2, m.latest?.editions?.size)
        assertEquals("apk/FitLog-v2.3.4-owner.apk", m.latest?.editions?.get("owner")?.apkPath)
        assertEquals(listOf("新增应用内更新器", "修复若干问题"), m.latest?.releaseNotes)
    }

    @Test
    fun selectUpdate_ownerOnOlderBuild_returnsOwnerEdition() {
        val m = UpdateChecker.parse(manifestJson)
        val picked = UpdateChecker.selectUpdate(m, edition = "owner", currentVersionCode = 8)
        assertNotNull(picked)
        assertEquals(9, picked!!.first.versionCode)
        assertEquals("FitLog-v2.3.4-owner.apk", picked.second.fileName)
        assertEquals("AAAA1111", picked.second.sha256)
    }

    @Test
    fun selectUpdate_friendEdition() {
        val m = UpdateChecker.parse(manifestJson)
        val picked = UpdateChecker.selectUpdate(m, "friend", 8)
        assertEquals("FitLog-v2.3.4-friend.apk", picked!!.second.fileName)
    }

    @Test
    fun selectUpdate_sameOrNewerVersion_returnsNull() {
        val m = UpdateChecker.parse(manifestJson)
        assertNull(UpdateChecker.selectUpdate(m, "owner", 9))
        assertNull(UpdateChecker.selectUpdate(m, "owner", 10))
    }

    @Test
    fun selectUpdate_unknownEdition_fallsBackToOwnerThenAny() {
        val m = UpdateChecker.parse(manifestJson)
        // 未知渠道回退 owner
        assertEquals("owner", UpdateChecker.selectUpdate(m, "weird", 8)!!.second.fileName.substringAfterLast('-').substringBefore('.'))
        // 只有 friend 渠道时，未知渠道回退到任意可用渠道
        val friendOnly = manifestJson.replace("\"owner\"", "\"ownerX\"")
            .replace("FitLog-v2.3.4-owner.apk", "x.apk")
        // ownerX 仍存在但 key 不是 owner；select 先找 weird 找不到 owner，再 firstOrNull 任意
        val parsed = UpdateChecker.parse(friendOnly)
        assertNotNull(UpdateChecker.selectUpdate(parsed, "weird", 8))
    }

    @Test
    fun selectUpdate_missingLatestOrBlankPackage_returnsNull() {
        assertNull(UpdateChecker.selectUpdate(UpdateManifest(), "owner", 1))
        val noPkg = UpdateChecker.parse(manifestJson.replace("\"apkPath\": \"apk/FitLog-v2.3.4-owner.apk\"", "\"apkPath\": \"\""))
        // owner 包路径为空，但 friend 仍有效；owner 渠道精确匹配到空包 -> 该渠道无效，不应回退到 friend（精确渠道存在但坏）
        // 这里断言整体行为：owner 精确项无效时返回 null（避免装错渠道包）
        assertNull(UpdateChecker.selectUpdate(noPkg, "owner", 8))
    }

    @Test
    fun sha256_knownVector_emptyFile() {
        val f = File.createTempFile("empty", ".bin")
        f.writeBytes(ByteArray(0))
        try {
            // 空字节的 SHA-256 是标准已知值
            assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", UpdateChecker.sha256(f))
            assertTrue(UpdateChecker.hashEquals("  E3B0C44298FC1C149AFBF4C8996FB92427AE41E4649B934CA495991B7852B855 ", UpdateChecker.sha256(f)))
        } finally {
            f.delete()
        }
    }

    @Test
    fun parse_ignoresUnknownFields() {
        val withExtra = """
        {
          "schema": "fitlog.update/v1",
          "extraTop": 123,
          "future": { "a": 1 },
          "latest": {
            "versionCode": 9,
            "versionName": "2.3.4",
            "unknownReleaseField": "x",
            "editions": {
              "owner": { "fileName": "a.apk", "apkPath": "apk/a.apk", "sha256": "S", "sizeBytes": 1, "extra": true }
            }
          }
        }
        """.trimIndent()
        val m = UpdateChecker.parse(withExtra)
        assertEquals(9, m.latest?.versionCode)
        assertEquals("apk/a.apk", m.latest?.editions?.get("owner")?.apkPath)
    }
}
