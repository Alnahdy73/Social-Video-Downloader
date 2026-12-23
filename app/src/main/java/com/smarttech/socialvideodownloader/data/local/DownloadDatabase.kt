package com.smarttech.socialvideodownloader.data.local

/**
 * Alias preserving the Phase 3 naming contract while keeping a single unified Room database file
 * across Phases 1, 2, and 3 (no duplicate SQLite instances or lost migrations).
 */
typealias DownloadDatabase = AppDatabase
