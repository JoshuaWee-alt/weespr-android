package com.joshua.weespr

import android.app.Application
import com.joshua.weespr.data.SettingsStore
import com.joshua.weespr.engine.DictationEngine
import com.joshua.weespr.engine.SherpaDictationEngine

class WeesprApp : Application() {
    val engine: DictationEngine by lazy { SherpaDictationEngine(this, SettingsStore.get(this)) }
}
