package com.smarttech.socialvideodownloader

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.MainActivity
import com.smarttech.socialvideodownloader.data.local.AppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MainActivityStartupTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `main activity launches and navigates across all four tabs and top settings without crashing`() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("supported_platforms_strip").assertDoesNotExist()
        composeRule.onNodeWithTag("nav_settings").assertDoesNotExist()
        composeRule.onNodeWithTag("url_input_field").assertIsDisplayed()
        composeRule.onNodeWithTag("home_recent_downloads_section").assertIsDisplayed()
        composeRule.onNodeWithTag("empty_state_card").performScrollTo().assertIsDisplayed()

        // Downloads -> Queue & History sub-tab
        composeRule.onNodeWithTag("nav_downloads").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dl_filter_all").assertIsDisplayed()
        composeRule.onNodeWithTag("top_settings_button").assertIsDisplayed()
        composeRule.onNodeWithTag("downloads_subtab_history").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("history_search_input").assertIsDisplayed()

        // Library -> Videos/Audio/Favorites + Storage Management open/back
        composeRule.onNodeWithTag("nav_library").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("library_tab_videos").assertIsDisplayed()
        composeRule.onNodeWithTag("top_settings_button").assertIsDisplayed()
        composeRule.onNodeWithTag("library_storage_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("storage_management_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("storage_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("library_search_input").assertIsDisplayed()

        // Favorites -> open Settings from top gear -> back
        composeRule.onNodeWithTag("nav_favorites").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("favorites_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("top_settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("favorites_search_input").assertIsDisplayed()

        // Return Home
        composeRule.onNodeWithTag("nav_home").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("url_input_field").assertIsDisplayed()
    }

    @Test
    fun `settings screen opens from top gear and switches language to Arabic without crashing`() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("top_settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_hero_card").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_list")
            .performScrollToNode(hasTestTag("settings_language_row"))
        composeRule.onNodeWithTag("settings_language_row").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lang_arabic_option").assertIsDisplayed()
        composeRule.onNodeWithTag("lang_arabic_option").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_screen").assertIsDisplayed()
    }

    @Test
    fun `settings screen displays share app row and opens developer info dialog`() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("top_settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_list")
            .performScrollToNode(hasTestTag("settings_share_app_row"))
        composeRule.onNodeWithTag("settings_share_app_row").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_list")
            .performScrollToNode(hasTestTag("settings_developer_row"))
        composeRule.onNodeWithTag("settings_developer_row").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("developer_info_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("developer_share_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("developer_store_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("developer_dialog_close_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_screen").assertIsDisplayed()
    }

    @Test
    fun `diagnostic report sheet opens from settings without crashing`() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("top_settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_list")
            .performScrollToNode(hasTestTag("settings_diag_report_row"))
        composeRule.onNodeWithTag("settings_diag_report_row").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("diagnostic_report_sheet").assertIsDisplayed()
    }

    @Test
    fun `room migration 1 to 4 upgrades existing phase 1 database cleanly`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_test_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        // Create a real Phase 1 (v1) SQLite database matching Room v1 download_history schema
        val v1Db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        v1Db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `download_history` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `sanitizedSourceUrl` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `extractor` TEXT NOT NULL,
                `thumbnailUrl` TEXT,
                `durationSeconds` INTEGER,
                `selectedFormatId` TEXT,
                `selectedExt` TEXT,
                `localOutputPath` TEXT,
                `status` TEXT NOT NULL,
                `createdAtEpochMs` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        v1Db.execSQL(
            "INSERT INTO `download_history` (`sanitizedSourceUrl`, `title`, `extractor`, `status`, `createdAtEpochMs`) " +
                "VALUES ('https://example.com', 'Sample', 'Example', 'EXTRACTED', 12345)"
        )
        v1Db.version = 1
        v1Db.close()

        val upgraded = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4
            )
            .allowMainThreadQueries()
            .build()

        try {
            val history = upgraded.downloadHistoryDao().observeRecent().first()
            assertEquals(1, history.size)
            assertEquals("Sample", history.first().title)

            val tasks = upgraded.downloadTaskDao().observeAllTasks().first()
            assertTrue(tasks.isEmpty())

            val downloads = upgraded.downloadDao().observeAll().first()
            assertTrue(downloads.isEmpty())

            val diagnostics = upgraded.diagnosticDao().getRecent()
            assertTrue(diagnostics.isEmpty())
        } finally {
            upgraded.close()
            dbFile.delete()
        }
    }
}
