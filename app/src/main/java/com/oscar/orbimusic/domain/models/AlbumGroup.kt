package com.oscar.orbimusic.domain.models
class AlbumGroup(
    val name: String,
    val isYoutube: Boolean,
    val coverPaths: List<String>,
    val songs: List<Song>
)

const val YOUTUBE_ALBUM_NAME = "Made by Youtube"
