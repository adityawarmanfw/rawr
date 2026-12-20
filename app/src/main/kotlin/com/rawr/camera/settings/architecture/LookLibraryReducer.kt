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
            // The new look is judged on the same pictures as the one it came from.
            val refs = v.activeLookId?.let { v.referencesOf(it) }.orEmpty()
            v.copy(lookLibrary = library.add(action.name, look, id), look = look, activeLookId = id,
                lookReferences = if (refs.isEmpty()) v.lookReferences else v.lookReferences + (id to refs))
        }
        SaveActiveLook -> v.activeSavedLook()?.let { v.copy(lookLibrary = library.save(it.id, v.effectiveLook())) } ?: v
        RevertLook -> v.activeLookId?.let(v::selectingLook) ?: v
        is AddLookToLibrary -> v.copy(lookLibrary = library.add(action.name, action.look))
        is DuplicateLook -> {
            val copied = library.duplicate(action.id)
            val newId = copied.looks.map { it.id }.firstOrNull { id -> library.byId(id) == null }
            val refs = v.referencesOf(action.id)
            v.copy(lookLibrary = copied, lookReferences =
                if (newId != null && refs.isNotEmpty()) v.lookReferences + (newId to refs) else v.lookReferences)
        }
        is RenameLook -> v.copy(lookLibrary = library.rename(action.id, action.name))
        is DeleteLook -> v.withLookLibrary(library.delete(action.id)).withLookReferencesPruned()
        is MoveLook -> v.copy(lookLibrary = library.move(action.from, action.to))
        is SetLookEnabled -> v.withLookLibrary(library.setEnabled(action.id, action.enabled))
        is SetLookReferences ->
            if (library.byId(action.id) == null) v
            else v.copy(lookReferences = v.lookReferences - action.id +
                LookReference.tidy(action.references).let { if (it.isEmpty()) emptyMap() else mapOf(action.id to it) })
        else -> v
    }
    return state.withValues(next)
}
