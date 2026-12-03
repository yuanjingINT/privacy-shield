package org.tuxai.shield

import android.app.Application
import org.tuxai.shield.data.BlocklistRepository
import org.tuxai.shield.data.ShieldPreferences

class ShieldApp : Application() {
    lateinit var prefs: ShieldPreferences
        private set
    lateinit var repository: BlocklistRepository
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = ShieldPreferences(this)
        repository = BlocklistRepository(this, prefs)
    }
}
