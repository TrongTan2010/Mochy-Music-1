package com.mochyy.mochymusic.viewmodels

import androidx.lifecycle.ViewModel
import com.mochyy.mochymusic.importer.SoundCloudSyncManager
import com.mochyy.mochymusic.importer.SoundCloudSyncState
import com.mochyy.mochymusic.modules.ModuleEntry
import com.mochyy.mochymusic.modules.ModuleRegistry
import com.mochyy.mochymusic.modules.SourceModules
import com.mochyy.mochymusic.modules.soundcloud.SoundCloudModule
import com.mochyy.mochymusic.modules.soundcloud.SoundCloudUser
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** ViewModel for Tích hợp tiện ích → SoundCloud and SoundCloud account/sync state. */
@HiltViewModel
class SoundCloudIntegrationViewModel @Inject constructor(
    private val syncManager: SoundCloudSyncManager,
    private val registry: ModuleRegistry,
    private val sourceModules: SourceModules,
) : ViewModel() {

    val syncState: StateFlow<SoundCloudSyncState> = syncManager.state
    val entries: StateFlow<List<ModuleEntry>> = sourceModules.entries
    val order: StateFlow<List<String>> = sourceModules.order

    fun moduleInstance(): SoundCloudModule? =
        registry.module(SoundCloudModule.Id) as? SoundCloudModule

    fun refresh() {
        sourceModules.refresh()
        syncManager.refreshState()
    }

    fun onWebSignInSucceeded() = syncManager.onWebSignInSucceeded()

    fun syncNow() = syncManager.syncNow()

    fun signOut() = syncManager.signOut()

    suspend fun signInWithManualToken(rawToken: String): Result<SoundCloudUser> =
        syncManager.signInWithManualToken(rawToken)

    fun clearMessage() = syncManager.clearMessage()

    fun setEnabled(enabled: Boolean) = sourceModules.setEnabled(SoundCloudModule.Id, enabled)

    fun setVisibleOrder(ids: List<String>) = sourceModules.setVisibleOrder(ids)

    fun setPick(choiceId: String, optionId: String) =
        sourceModules.setPick(SoundCloudModule.Id, choiceId, optionId)
}
