package com.personalassistant

import android.app.Application
import android.content.Context
import com.personalassistant.data.api.ChatRepository
import com.personalassistant.data.api.ProviderClient
import com.personalassistant.data.db.AppDatabase
import com.personalassistant.data.memory.MemoryManager
import com.personalassistant.data.speech.BanglaModelInstaller
import com.personalassistant.data.speech.OfflineBanglaTranscriber
import com.personalassistant.data.prefs.AppPreferences
import com.personalassistant.data.prefs.SecureKeyStore
import com.personalassistant.data.translate.Translator
import com.personalassistant.data.search.BraveSearch
import com.personalassistant.data.search.PublicWebSearch
import com.personalassistant.data.update.UpdateChecker
import com.personalassistant.ui.voice.Speaker
import com.personalassistant.ui.voice.VoiceCapture
import com.personalassistant.ui.voice.GroqTranscriber
import com.personalassistant.ui.voice.VoiceHelper
import com.personalassistant.ui.viewmodels.LiveVoiceViewModel

/**
 * Manual dependency container (no DI framework needed at this size).
 * Everything is created once and shared across ViewModels.
 */
class PersonalAssistantApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        INSTANCE = this
        container = AppContainer(this)
    }

    companion object {
        @Volatile
        private var INSTANCE: PersonalAssistantApp? = null

        fun instance(): PersonalAssistantApp =
            INSTANCE ?: throw IllegalStateException("Application not initialized")
    }
}

class AppContainer(context: Context) {
    val db: AppDatabase = AppDatabase.getInstance(context)
    val keyStore = SecureKeyStore(context)
    val prefs = AppPreferences(context)
    val client = ProviderClient()
    val memory = MemoryManager(db, prefs)
    val translator = Translator()
    val updateChecker = UpdateChecker(context)
    val search = BraveSearch()
    val publicSearch = PublicWebSearch()
    val repository = ChatRepository(client, keyStore, prefs, db, memory, translator, publicSearch)
    val voice = VoiceHelper(context)
    val speaker = Speaker(context)
    // The foreground service and UI share one conversation while the service is alive.
    val banglaModel = BanglaModelInstaller(context)
    val offlineBangla = OfflineBanglaTranscriber(banglaModel)
    val liveVoice = LiveVoiceViewModel(repository, prefs, voice, speaker, keyStore, VoiceCapture(), GroqTranscriber(), offlineBangla)
}
