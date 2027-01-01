package com.personal.fitlog

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.personal.fitlog.data.BackupManager
import com.personal.fitlog.data.PhotoStorage
import com.personal.fitlog.model.*
import com.personal.fitlog.share.PosterRenderer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class PhotoPosterBackupTest {

    private fun makeTestJpegInCache(color: Int, name: String): File {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val bmp = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        c.drawColor(color)
        val p = android.graphics.Paint().apply { this.color = Color.WHITE; textSize = 48f }
        c.drawText("FitLog Photo Test", 60f, 240f, p)
        val f = File(ctx.cacheDir, name)
        FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return f
    }

    @Test
    fun fullPhotoZipBackupAndRestore_withoutKeyLeak_orOrphans() {
        val targetCtx = InstrumentationRegistry.getInstrumentation().targetContext
        val app = targetCtx.applicationContext as FitApplication
        val repo = app.repo

        // Save original state to restore after test so test never destroys user's state
        val originalState = repo.state.value

        try {
            val raw1 = makeTestJpegInCache(Color.rgb(220, 100, 50), "meal1.jpg")
            val raw2 = makeTestJpegInCache(Color.rgb(40, 170, 90), "meal2.jpg")
            val name1 = PhotoStorage.importFromCacheFile(targetCtx, raw1)
            val name2 = PhotoStorage.importFromCacheFile(targetCtx, raw2)
            assertNotNull(PhotoStorage.decodeBitmap(targetCtx, name1))

            // Orphan photo that should NOT be packed into backup
            val orphanFile = File(PhotoStorage.photosDir(targetCtx), "orphan_should_not_pack.jpg")
            orphanFile.writeBytes(ByteArray(2048) { 1 })

            val ci = CheckInItem(
                id = "ci_test_zip",
                type = "meal",
                date = "2026-12-30",
                timeMs = System.currentTimeMillis(),
                title = "香煎鸡胸肉午餐",
                note = "去皮，米饭一拳",
                photoNames = listOf(name1, name2),
                kcal = 620, proteinG = 45,
                coachFeedback = listOf(CoachFeedback("fb1", "鸡腿皮不要吃", resolved = false))
            )
            val bpRec = BodyPhotoRecord("bp1", "2026-12-30", name2, "正面")

            val testState = AppState(
                plans = SeedDataPlansForTest(),
                history = emptyList(),
                checkIns = listOf(ci),
                bodyPhotoRecords = listOf(bpRec),
                settings = SeedDataSettingsForTest().copy(aiKey = "sk_super_secret_123", baiduSecretKey = "baidu_secret_456", aiVisionKey = "vk_secret_789"),
                userProfile = UserProfile(nickname = "测试备份用户")
            )
            repo.applyRestoredState(testState)

            // Render poster with 2 photos -> check bitmap non-blank
            val bmp = PosterRenderer.renderCheckInPoster(targetCtx, ci, 1)
            assertEquals(1080, bmp.width)
            assertTrue("Poster height reasonable: ${bmp.height}", bmp.height in 680..6800)
            // Sample distinct pixel colors across grid
            val colors = mutableSetOf<Int>()
            for (x in 50 until bmp.width - 50 step 60) {
                for (y in 50 until bmp.height - 50 step 60) {
                    colors.add(bmp.getPixel(x, y))
                }
            }
            assertTrue("Poster should render rich content (>20 colors), got ${colors.size}", colors.size > 20)

            // Build zip and verify:
            val zipBytes = BackupManager.buildZipBytes(targetCtx, repo.state.value)
            val unpacked = BackupManager.readFromBytes(zipBytes)
            assertTrue("Backup must NOT contain plain aiKey!", !unpacked.json.contains("sk_super_secret_123"))
            assertTrue("Backup must NOT contain baidu secret!", !unpacked.json.contains("baidu_secret_456"))
            assertTrue("Backup must NOT contain vision key!", !unpacked.json.contains("vk_secret_789"))
            assertTrue("Referenced photo1 packed", unpacked.photos.containsKey(name1))
            assertTrue("Referenced photo2 packed", unpacked.photos.containsKey(name2))
            assertFalse("Orphan photo must NOT be packed", unpacked.photos.containsKey("orphan_should_not_pack.jpg"))

            // Simulate data wipe on repo state, then overwrite restore from zip:
            val wiped = AppState(plans = SeedDataPlansForTest(), userProfile = UserProfile(nickname = "另一个人"), checkIns = emptyList())
            repo.applyRestoredState(wiped)
            assertEquals(0, repo.state.value.checkIns.size)

            // Delete photo files on disk to simulate lost files -> restoreFromBytes must write them back from zip!
            PhotoStorage.deletePhotos(targetCtx, listOf(name1, name2))
            assertNull(PhotoStorage.decodeBitmap(targetCtx, name1))

            val restoreResult = BackupManager.restoreFromBytes(targetCtx, zipBytes, repo, merge = false)
            assertTrue("Restore should succeed: ${restoreResult.exceptionOrNull()}", restoreResult.isSuccess)
            assertEquals("测试备份用户", repo.state.value.userProfile.nickname)
            assertEquals(1, repo.state.value.checkIns.size)
            assertEquals(1, repo.state.value.bodyPhotoRecords.size)
            assertNotNull("Restored photo bytes should decode!", PhotoStorage.decodeBitmap(targetCtx, name1))
            assertNotNull(PhotoStorage.decodeBitmap(targetCtx, name2))

            // Merge restore should preserve local keys & local bodyPhotoRecords
            repo.updateSettings { it.copy(aiKey = "local_key_keep_me") }
            val mergeResult = BackupManager.restoreFromBytes(targetCtx, zipBytes, repo, merge = true)
            assertTrue(mergeResult.isSuccess)
            assertEquals("local_key_keep_me", repo.state.value.settings.aiKey)
            assertTrue(repo.state.value.bodyPhotoRecords.any { it.id == "bp1" })
        } finally {
            repo.applyRestoredState(originalState)
            File(PhotoStorage.photosDir(targetCtx), "orphan_should_not_pack.jpg").delete()
        }
    }

    private fun SeedDataPlansForTest() = com.personal.fitlog.core.SeedData.genericStarterPlans()
    private fun SeedDataSettingsForTest() = com.personal.fitlog.core.SeedData.defaultSettings()
}
