package com.duospace.filemanager.domain.model

enum class SortField { NAME, SIZE, DATE }

data class SortOption(
    val field: SortField = SortField.NAME,
    val ascending: Boolean = true,
)
