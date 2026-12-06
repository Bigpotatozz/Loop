package com.oscar.orbimusic.data.audio

import android.app.PendingIntent
import android.content.Intent
import android.os.Handler
import android.os.Looper
import com.oscar.orbimusic.MainActivity
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.oscar.orbimusic.data.preferences.PlaybackPreferences

private val musicAudioAttributes: AudioAttributes = AudioAttributes.Builder()
    .setUsage(C.USAGE_MEDIA)
    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
    .build()


private const val POSITION_SAVE_INTERVAL_MS = 10_000L

class AudioPlayerService : MediaSessionService() {

    private lateinit var player: ExoPlayer
    private lateinit var mediaSession: MediaSession

    //Guarda el servicio y no el ViewModel: la musica sigue sonando con la app
    //cerrada y el ViewModel ya no existe para enterarse de los cambios de pista
    private lateinit var playbackPreferences: PlaybackPreferences
    private val handler = Handler(Looper.getMainLooper())

    private val savePositionTask = object : Runnable {
        override fun run() {
            if (player.mediaItemCount > 0) {
                playbackPreferences.savePosition(player.currentMediaItemIndex, player.currentPosition)
            }
            handler.postDelayed(this, POSITION_SAVE_INTERVAL_MS)
        }
    }

    private val persistListener = object : Player.Listener {
        override fun onTimelineChanged(timeline: Timeline, reason: Int) = saveAll()
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = saveAll()
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = saveAll()
        override fun onRepeatModeChanged(repeatMode: Int) = saveAll()

        //Seeks: sin esto, adelantar la cancion y que mate el proceso antes
        //del siguiente guardado periodico dejaria la posicion de antes del salto
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) = saveAll()

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            handler.removeCallbacks(savePositionTask)
            if (isPlaying) {
                handler.postDelayed(savePositionTask, POSITION_SAVE_INTERVAL_MS)
            } else {
                //Al pausar se guarda el segundo exacto
                saveAll()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        playbackPreferences = PlaybackPreferences(this)
        player = ExoPlayer.Builder(this)
            //handleAudioFocus = true: pide el foco al sonar (pausa a otras apps)
            //y se pausa solo cuando otra app lo pide. Sin esto se enciman.
            .setAudioAttributes(musicAudioAttributes, true)
            //Pausa al desconectar audifonos en vez de seguir por la bocina
            .setHandleAudioBecomingNoisy(true)
            .build()
        player.addListener(persistListener)
        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivityIntent())
            .build()
    }

    private fun saveAll() {
        //Con el player vacio no se guarda: borraria la ultima sesion buena
        if (player.mediaItemCount == 0) return

        val ids = (0 until player.mediaItemCount).mapNotNull {
            player.getMediaItemAt(it).mediaId.toLongOrNull()
        }
        if (ids.size != player.mediaItemCount) return

        playbackPreferences.save(
            queueIds = ids,
            index = player.currentMediaItemIndex,
            positionMs = player.currentPosition,
            shuffle = player.shuffleModeEnabled,
            repeatMode = player.repeatMode
        )
    }

    //Lo que abre tocar la notificacion.
    private fun sessionActivityIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    //Por aqui entra el MediaController del ViewModel. Sustituye a onBind/Binder.
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = mediaSession

    //Sin esto la notificacion se queda pegada al cerrar la app desde recientes
    override fun onTaskRemoved(rootIntent: Intent?) {
        saveAll()
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(savePositionTask)
        //Antes de soltar el player: despues ya no hay posicion que leer
        saveAll()
        player.removeListener(persistListener)
        //Hay que soltar las dos cosas: la sesion y el player que envuelve
        mediaSession.run {
            player.release()
            release()
        }
        super.onDestroy()
    }
}
