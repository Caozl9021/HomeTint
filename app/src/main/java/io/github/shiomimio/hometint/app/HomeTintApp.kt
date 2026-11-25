package io.github.shiomimio.hometint.app

import android.app.Application
import io.github.shiomimio.hometint.app.data.Store

class HomeTintApp : Application() {
    override fun onCreate() {
        super.onCreate()
        UiPrefs.load(this)
        Store.init(this)
        Xposed.init()
    }
}
