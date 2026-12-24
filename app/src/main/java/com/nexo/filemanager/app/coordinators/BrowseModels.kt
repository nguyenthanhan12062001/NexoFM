package com.nexo.filemanager.app.coordinators

import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.model.ViewMode

internal data class ActiveFolderDisplayState(
    val viewMode: ViewMode = ViewMode.DETAILS,
    val sortSpec: SortSpec = SortSpec(),
    val showHidden: Boolean = false,
)

internal data class ClipboardPayload(
    val paths: List<String>,
    val isMove: Boolean,
    val sourceDir: String,
)
