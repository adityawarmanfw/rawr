package com.rawr.camera.settings.architecture

import com.rawr.camera.settings.model.*

/** Edits of the look library and of the look in use. */
internal fun reduceLookLibrary(state: SettingsUiState, action: SettingsApplicationAction): SettingsUiState {
    val v = state.values.withLookLibraryReady()
    val library = v.lookLibrary
    val next: SettingsValues = when (action) {
        is SelectLook -> v.selectingLook(action.id)
        is SaveLookAsNew -> {
            val look = v.effectiveLook()
            val id = LookLibrary.newId()
            v.copy(lookLibrary = library.add(action.name, look, id), look = look, activeLookId = id)
        }
        SaveActiveLook -> v.activeSavedLook()?.let { v.copy(lookLibrary = library.save(it.id, v.effectiveLook())) } ?: v
        RevertLook -> v.activeLookId?.let(v::selectingLook) ?: v
        is AddLookToLibrary -> v.copy(lookLibrary = library.add(action.name, action.look))
        is DuplicateLook -> v.copy(lookLibrary = library.duplicate(action.id))
        is RenameLook -> v.copy(lookLibrary = library.rename(action.id, action.name))
        is DeleteLook -> v.withLookLibrary(library.delete(action.id))
        is MoveLook -> v.copy(lookLibrary = library.move(action.from, action.to))
        is SetLookEnabled -> v.withLookLibrary(library.setEnabled(action.id, action.enabled))
        else -> v
    }
    return state.withValues(next)
}
