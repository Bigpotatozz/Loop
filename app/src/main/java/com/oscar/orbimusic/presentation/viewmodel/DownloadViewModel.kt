package com.oscar.orbimusic.presentation.viewmodel

import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.Log
import androidx.media3.common.util.UnstableApi
import com.oscar.orbimusic.data.audio.DownloadMusicService
import com.oscar.orbimusic.data.audio.DownloadMusicServiceConnection
import com.oscar.orbimusic.data.models.DownloadEvent
import com.oscar.orbimusic.data.models.DownloadQueueItem
import com.oscar.orbimusic.data.models.DownloadRequest
import com.oscar.orbimusic.data.models.DownloadStatus
import com.oscar.orbimusic.data.models.SearchSource
import com.oscar.orbimusic.data.models.YtSearchResult
import com.oscar.orbimusic.di.AppModule
import com.oscar.orbimusic.domain.models.Track
import com.oscar.orbimusic.presentation.ui.components.DownloadRowState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@UnstableApi
class DownloadViewModel(private val context: Context): ViewModel() {

    // Service para descargar la musica
    private var downloadService: DownloadMusicService? = null;
    //Conexion del servicio para descargar la muscia
    private lateinit var serviceConnection: DownloadMusicServiceConnection;
    private val _queue = MutableStateFlow<List<DownloadQueueItem>>(emptyList());
    val rowStates: StateFlow<Map<String, DownloadRowState>> = _queue
        .map { items -> items.associate { it.rowKey to it.status.toRowState() } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap());

    //Variable en caso de error al descargar
    private val _downloadError = MutableStateFlow<String?>(null);
    val downloadError: StateFlow<String?> = _downloadError.asStateFlow();

    //Resultados de la ultima busqueda en YouTube
    private val _searchResults = MutableStateFlow<List<YtSearchResult>>(emptyList());
    val searchResults: StateFlow<List<YtSearchResult>> = _searchResults.asStateFlow();

    //Indica si hay una busqueda en curso
    private val _isSearching = MutableStateFlow(false);
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow();

    //Fuente elegida por el usuario.
    private val _searchSource = MutableStateFlow(SearchSource.YT_MUSIC);
    val searchSource: StateFlow<SearchSource> = _searchSource.asStateFlow();

    //La fuente que quedo vacia y obligo a reintentar en la otra.
    private val _searchNotice = MutableStateFlow<SearchSource?>(null);
    val searchNotice: StateFlow<SearchSource?> = _searchNotice.asStateFlow();

    //Referencia a la busqueda en curso para poder cancelarla cuando llega otra.
    private var searchJob: Job? = null;

    //El ultimo texto buscado.
    private var lastQuery: String = "";

    //Las suscripciones al servicio, para poder cortarlas si se desconecta
    private var queueJob: Job? = null;
    private var eventsJob: Job? = null;

    //Cuando se construye la opantalla se conecta automaticamente al servicio de descargas
    init {
        connectToDownloadService();
    }



    //Funcion de conexion al servicio de descargas
    private fun connectToDownloadService() {
        serviceConnection = DownloadMusicServiceConnection { service ->
            downloadService = service

            //Puede llegar un reenlace tras una desconexion: se cortan las
            //suscripciones viejas para no quedarse con dos colectores
            queueJob?.cancel();
            eventsJob?.cancel();

            //El estado de la cola vive en el servicio; aqui solo se refleja
            queueJob = viewModelScope.launch {
                service.queueState.collect { _queue.value = it }
            }

            //Lo puntual, lo que no se puede leer del estado: escanear al terminar
            //y enseñar el motivo al fallar
            eventsJob = viewModelScope.launch {
                service.events.collect { event ->
                    when (event) {
                        is DownloadEvent.Completed -> AppModule.scanMusicFiles(context)
                        is DownloadEvent.Failed -> _downloadError.value = event.message
                    }
                }
            }
        }

        val intent = Intent(context, DownloadMusicService::class.java)
        context.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
    }

    override fun onCleared() {
        super.onCleared()
        context.unbindService(serviceConnection)
    }

    //Lanza la busqueda en la fuente seleccionada. El servicio devuelve el
    //SearchOutcome, que ademas de los resultados dice si hubo cambio de fuente.
    fun search(query: String){
        //Si ya habia una busqueda corriendo, se descarta: gana siempre la ultima
        searchJob?.cancel();

        if(query.isBlank()){
            clearSearch();
            return;
        }

        val service = downloadService;
        if(service == null){
            Log.d("DOWNLOADVIEWMODEL", "Busqueda ignorada: el servicio aun no se enlaza");
            return;
        }

        lastQuery = query;

        searchJob = viewModelScope.launch {
            _isSearching.value = true;
            //El aviso viejo se limpia al arrancar y no al terminar, para que no
            //se quede un banner de la busqueda anterior encima de los resultados nuevos
            _searchNotice.value = null;
            val outcome = service.searchOnYt(query, _searchSource.value);
            _searchResults.value = outcome.results;
            _searchNotice.value = outcome.fallbackFrom;
            _isSearching.value = false;
        }
    }

    //Cambia de fuente
    fun toggleSearchSource(){
        _searchSource.value = _searchSource.value.other();

        if(lastQuery.isNotBlank()){
            //search() ya cancela la busqueda anterior en su primera linea
            search(lastQuery);
        }
    }

    //La pantalla lo llama despues de enseñar el error. Sin esto el StateFlow se
    //queda con el ultimo mensaje y el Snackbar vuelve a salir en cada recomposicion.
    fun clearDownloadError(){
        _downloadError.value = null;
    }

    //Limpia los resultados para que la pantalla vuelva a mostrar los widgets
    fun clearSearch(){
        searchJob?.cancel();
        _searchResults.value = emptyList();
        _isSearching.value = false;
        //Las palomitas ya no se borran aqui: ese estado vive en la cola del
        //servicio, asi que sobrevive a salir y volver a la pantalla
        _searchNotice.value = null;
        lastQuery = "";
    }

    fun downloadFromUrl(url: String) {
        if (url.isBlank()) return
        val videoId = Regex("""[?&]v=([a-zA-Z0-9_-]{11})""")
            .find(url)?.groupValues?.get(1)
            ?: Regex("""youtu\.be/([a-zA-Z0-9_-]{11})""")
                .find(url)?.groupValues?.get(1)
            ?: url
        DownloadSong(videoId, url, "URL")
    }

    //Encola una cancion que ya tiene url: resultados de busqueda y URL pegada.
    //La fila se identifica por el propio videoId.
    fun DownloadSong(videoId: String, url: String, title: String){
        //Antes era downloadService!!, que tiraba NPE si se tocaba un boton
        //antes de que el servicio terminara de enlazarse
        val service = downloadService ?: return;

        service.enqueue(DownloadRequest.Direct(videoId, title, videoId, url));
    }

    //Clave de fila para una cancion de Deezer. La pantalla la usa para consultar
    //su estado en rowStates.
    fun deezerRowKey(trackId: Long): String = "deezer:$trackId";

    //Encola una cancion de Deezer. La busqueda en YouTube la hace el servicio
    //cuando le toca el turno: hacerla aqui lanzaba una por cada toque en
    //paralelo y el orden de la cola dependia de cual terminara primero.
    fun downloadDeezerTrack(trackId: Long, artist: String, title: String){
        val service = downloadService ?: return;

        service.enqueue(DownloadRequest.Deezer(deezerRowKey(trackId), title, artist));
    }
    fun downloadDeezerTracks(tracks: List<Track>){
        val service = downloadService ?: return;

        val done = _queue.value
            .filter { it.status == DownloadStatus.Done }
            .map { it.rowKey }
            .toSet();

        tracks.filterNot { deezerRowKey(it.id) in done }.forEach { track ->
            service.enqueue(
                DownloadRequest.Deezer(deezerRowKey(track.id), track.title, track.artistName)
            );
        }
    }

}


//El estado de la cola traducido a lo que pinta el boton. Failed no tiene fila
//propia a proposito: vuelve a Idle para poder reintentar con otro toque, y el
//motivo sale en el Snackbar.
private fun DownloadStatus.toRowState(): DownloadRowState = when (this) {
    DownloadStatus.Queued -> DownloadRowState.Queued
    DownloadStatus.Resolving -> DownloadRowState.Starting
    is DownloadStatus.Running ->
        if (percent < 0) DownloadRowState.Starting else DownloadRowState.Running(percent)
    DownloadStatus.Done -> DownloadRowState.Done
    is DownloadStatus.Failed -> DownloadRowState.Idle
}