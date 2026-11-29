package com.oscar.orbimusic.domain.models

class PlaylistSummary(
    val id: Long?,
    val name: String,
    val songCount: Int,
    val coverPaths: List<String> = emptyList()
)

sealed interface PlaylistSelection {
    data object Favorites : PlaylistSelection
    data class Real(val id: Long) : PlaylistSelection
    data class Album(val name: String) : PlaylistSelection
}
