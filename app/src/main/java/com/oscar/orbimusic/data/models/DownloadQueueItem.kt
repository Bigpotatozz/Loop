package com.oscar.orbimusic.data.models

//Un elemento de la cola de descargas, tal como lo necesita la UI. La cola vive en
//DownloadMusicService: aqui solo esta lo que se publica hacia afuera.
data class DownloadQueueItem(
    //Clave de fila. Para una descarga directa es el videoId de YouTube; para una
    //cancion de Deezer es "deezer:<id>", porque el videoId no se conoce hasta
    //despues de la busqueda y la fila necesita identificarse desde el primer toque.
    val rowKey: String,
    val title: String,
    val status: DownloadStatus
)

sealed interface DownloadStatus {
    //Esperando turno: hay otra descarga corriendo
    data object Queued : DownloadStatus
    //Buscando en YouTube la cancion de Deezer. Solo pasa por aqui DownloadRequest.Deezer
    data object Resolving : DownloadStatus
    //percent vale -1 mientras yt-dlp todavia no reporta nada util
    data class Running(val percent: Int) : DownloadStatus
    data object Done : DownloadStatus
    data class Failed(val message: String) : DownloadStatus

    //Si sigue ocupando un lugar en la cola. Los terminados se quedan en la lista
    //para que la fila conserve su palomita, pero ya no cuentan como trabajo.
    val isActive: Boolean
        get() = this is Queued || this is Resolving || this is Running
}

//Lo que se encola. Direct ya sabe que bajar; Deezer hay que resolverlo primero.
sealed interface DownloadRequest {
    val rowKey: String
    val title: String

    data class Direct(
        override val rowKey: String,
        override val title: String,
        val videoId: String,
        val url: String
    ) : DownloadRequest

    data class Deezer(
        override val rowKey: String,
        override val title: String,
        val artist: String
    ) : DownloadRequest
}

//Lo puntual, lo que no es estado: el ViewModel escanea la carpeta al completar y
//enseña el Snackbar al fallar. Si esto viviera en el StateFlow habria que
//diferenciar listas para saber que acaba de pasar.
sealed interface DownloadEvent {
    data class Completed(val rowKey: String) : DownloadEvent
    data class Failed(val rowKey: String, val message: String) : DownloadEvent
}
