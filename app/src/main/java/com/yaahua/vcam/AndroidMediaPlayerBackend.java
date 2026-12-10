package com.yaahua.vcam;

import android.media.MediaPlayer;
import android.view.Surface;

/** Local playback backend. A new player instance is used for every source change. */
public final class AndroidMediaPlayerBackend implements SurfacePlayerBackend {
    private MediaPlayer player;
    private Surface outputSurface;
    private Listener listener;
    private boolean looping = true;
    private float volume = 0f;
    private MediaSourceDescriptor currentSource;

    public AndroidMediaPlayerBackend() {
        player = new MediaPlayer();
    }

    @Override
    public synchronized void setOutputSurface(Surface surface) {
        outputSurface = surface;
        if (player != null) {
            try { player.setSurface(surface); } catch (IllegalStateException ignored) {}
        }
    }

    @Override
    public synchronized void open(MediaSourceDescriptor source) {
        if (source == null || !source.isValid()) {
            notifyError("invalid media source", null);
            return;
        }
        currentSource = source;
        releasePlayer();
        player = new MediaPlayer();
        final MediaPlayer active = player;
        try {
            active.setLooping(looping);
            active.setVolume(volume, volume);
            if (outputSurface != null) active.setSurface(outputSurface);
            active.setOnPreparedListener(mp -> {
                try {
                    mp.start();
                    if (listener != null) listener.onReady();
                } catch (Exception e) {
                    notifyError("start failed", e);
                }
            });
            active.setOnCompletionListener(mp -> {
                if (listener != null) listener.onCompletion();
            });
            active.setOnErrorListener((mp, what, extra) -> {
                notifyError("MediaPlayer error " + what + "/" + extra, null);
                return true;
            });
            active.setDataSource(source.localPath);
            active.prepareAsync();
        } catch (Exception e) {
            notifyError("open failed", e);
            releasePlayer();
        }
    }

    @Override
    public synchronized void restart() {
        MediaSourceDescriptor source = currentSource;
        if (source != null) open(source);
    }

    @Override public synchronized void stop() {
        if (player != null) {
            try { if (player.isPlaying()) player.stop(); } catch (Exception ignored) {}
        }
    }

    @Override public synchronized void release() {
        releasePlayer();
        currentSource = null;
    }

    private void releasePlayer() {
        MediaPlayer old = player;
        player = null;
        if (old != null) {
            try { old.setOnPreparedListener(null); } catch (Exception ignored) {}
            try { old.setOnCompletionListener(null); } catch (Exception ignored) {}
            try { old.setOnErrorListener(null); } catch (Exception ignored) {}
            try { old.stop(); } catch (Exception ignored) {}
            try { old.reset(); } catch (Exception ignored) {}
            try { old.release(); } catch (Exception ignored) {}
        }
    }

    private void notifyError(String message, Throwable error) {
        if (listener != null) listener.onError(message, error);
    }

    @Override public synchronized boolean isPlaying() {
        try { return player != null && player.isPlaying(); } catch (Exception e) { return false; }
    }
    @Override public synchronized long getCurrentPositionMs() {
        try { return player != null ? player.getCurrentPosition() : 0; } catch (Exception e) { return 0; }
    }
    @Override public synchronized long getDurationMs() {
        try { return player != null ? player.getDuration() : 0; } catch (Exception e) { return 0; }
    }
    @Override public synchronized void setLooping(boolean value) {
        looping = value;
        if (player != null) try { player.setLooping(value); } catch (Exception ignored) {}
    }
    @Override public synchronized void setVolume(float value) {
        volume = value;
        if (player != null) try { player.setVolume(value, value); } catch (Exception ignored) {}
    }
    @Override public void setListener(Listener value) { listener = value; }
    public synchronized MediaPlayer getRawPlayer() { return player; }
}
