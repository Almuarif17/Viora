package com.snapvault.app.extract

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Serializes operations which read or replace the embedded executable. */
object EngineGate {
    private val lock = Mutex()
    suspend fun <T> withEngine(context: Context, block: () -> T): T = lock.withLock {
        EngineBundle.upgradeStockIfNeeded(context.applicationContext)
        YoutubeDL.init(context.applicationContext)
        block()
    }
}
