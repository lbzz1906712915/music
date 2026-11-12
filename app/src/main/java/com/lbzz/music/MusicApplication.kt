package com.lbzz.music

import android.app.Application
import android.util.Log

/** 只做一件事：把崩溃栈落到本地，下次启动能直接看到，不用连调试线。 */
class MusicApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                getSharedPreferences("music_state", MODE_PRIVATE)
                    .edit()
                    .putString("last_crash", Log.getStackTraceString(error).take(6000))
                    .apply()
            }
            previous?.uncaughtException(thread, error)
        }
    }
}
