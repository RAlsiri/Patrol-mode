package com.patrolmode.data

import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent

/**
 * Big-button control for whatever music or radio app is playing
 * (Spotify, Anghami, YouTube Music...). Uses standard media keys, so no special permission.
 */
object Media {
    private fun am(ctx: Context) = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun key(ctx: Context, code: Int) {
        val a = am(ctx)
        a.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        a.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    fun playPause(ctx: Context) = key(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    fun next(ctx: Context) = key(ctx, KeyEvent.KEYCODE_MEDIA_NEXT)
    fun previous(ctx: Context) = key(ctx, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
    fun volumeUp(ctx: Context) = am(ctx).adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
    fun volumeDown(ctx: Context) = am(ctx).adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
    fun isPlaying(ctx: Context) = am(ctx).isMusicActive
}
