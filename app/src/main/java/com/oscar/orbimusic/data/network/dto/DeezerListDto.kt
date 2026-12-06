package com.oscar.orbimusic.data.network.dto

// Envoltorio de la response de deezer
data class DeezerListDto<T>(
    val data: List<T>?,
    val total: Int?,
    val next: String?,
    val error: DeezerErrorDto? = null
)

data class DeezerErrorDto(
    val type: String?,
    val message: String?,
    val code: Int?
) {
    companion object {
        const val QUOTA_EXCEEDED = 4
    }
}
