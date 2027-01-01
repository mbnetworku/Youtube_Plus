package app.local.design;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;
import android.view.Surface;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Plays saved files. There is only one at a time for the whole app, so that a song goes on when its page is closed or
 * the screen is off. Headphones, the lock screen and the notification can control it too. Only used on the main thread.
 */
final class Playback {
    /** Hears when something has changed: another file, play or pause, or that all is over. */
    interface Watcher {
        /** Something has changed. {@link Playback#now()} tells what there is. */
        void playbackChanged();
    }

    /** Files from this length on go on where the user stopped last time, but not when that was close to one of the ends. */
    private static final int LONG_MS = 10 * 60 * 1000, EDGE_MS = 15 * 1000;
    /** "Previous" first goes back to the beginning, when more than this was heard. */
    private static final int BEGINNING_MS = 5000;
    private static final int COVER_WIDTH = 1280;

    private static final Set<Watcher> WATCHERS = new LinkedHashSet<>();
    private static Playback now;

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<SavedFile> files;
    private final AudioManager sound;
    private final AudioAttributes kind;
    private final AudioFocusRequest focus;
    private final MediaSession session;
    private final BroadcastReceiver unplugged = new BroadcastReceiver() {
        /** The headphones were taken out: the rest should not be heard by everybody. */
        @Override public void onReceive(Context context, Intent intent) {
            pause();
        }
    };
    private int index;
    private MediaPlayer player;
    private Surface surface;
    /** ready: the file is open. wanted: the user wants to hear it. later: it goes on after a phone call. */
    private boolean ready, wanted, later, ended, broken, gone;
    /** True while a song opens that nobody has chosen: it came because the one before was over. */
    private boolean byItself;
    private int startAt, width, height;
    private Bitmap cover;

    /** Gets everything ready for a list of files. Nothing is opened yet. */
    private Playback(Context context, List<SavedFile> files, int index) {
        this.context = context;
        this.files = new ArrayList<>(files);
        this.index = index;
        sound = context.getSystemService(AudioManager.class);
        kind = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(isSound() ? AudioAttributes.CONTENT_TYPE_MUSIC : AudioAttributes.CONTENT_TYPE_MOVIE).build();
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(kind).setOnAudioFocusChangeListener(this::focusChanged, main).build();
        session = new MediaSession(context, Setup.TAG);
        session.setCallback(new Buttons(), main);
        context.registerReceiver(unplugged, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
    }

    /** What is open at the moment, or null. */
    static Playback now() {
        return now;
    }

    /** Opens one of these files. When it is open already, as a song that is playing, it simply goes on. */
    static Playback open(Context context, List<SavedFile> files, int index, boolean play) {
        SavedFile file = files.get(index);
        if (now != null && now.file().key.equals(file.key)) {
            now.files.clear();
            now.files.addAll(files);
            now.index = index;
            if (play && !now.wanted) now.play();
            return now;
        }
        if (now != null && now.isSound() == file.isSound()) {
            // The same player goes on with another file, so that the notification stays.
            now.noteStop();
            now.files.clear();
            now.files.addAll(files);
            now.byItself = false;
        } else {
            close();
            now = new Playback(context.getApplicationContext(), files, index);
        }
        now.load(index, now.lastStop(file), play);
        return now;
    }

    /** Ends everything and gives the sound back to the other apps. */
    static void close() {
        if (now == null) return;
        Playback old = now;
        old.noteStop();
        old.giveBack();
        old.sound.abandonAudioFocusRequest(old.focus);
        old.context.unregisterReceiver(old.unplugged);
        old.session.release();
        now = null;
        PlayService.refresh(old.context);
        tellWatchers();
    }

    /** From now on this one hears about changes. */
    static void watch(Watcher watcher) {
        WATCHERS.add(watcher);
    }

    /** No longer. */
    static void unwatch(Watcher watcher) {
        WATCHERS.remove(watcher);
    }

    /** Tells everybody who listens. */
    private static void tellWatchers() {
        for (Watcher watcher : new ArrayList<>(WATCHERS)) watcher.playbackChanged();
    }

    /** Called before a file is renamed, gets a picture or is deleted: closes it if it is playing, but keeps the place. */
    static void letGo(SavedFile file) {
        if (now == null || !now.file().key.equals(file.key)) return;
        now.startAt = now.position();
        now.giveBack();
    }

    /** Called after such a change: a playing file goes on at its place. Null means that the file is deleted. */
    static void takeBack(SavedFile old, SavedFile changed) {
        if (now == null) return;
        int place = 0;
        while (place < now.files.size() && !now.files.get(place).key.equals(old.key)) place++;
        if (place == now.files.size()) return;
        if (place == now.index) {
            if (changed == null) {
                close();
                return;
            }
            now.files.set(place, changed);
            now.load(place, now.startAt, now.wanted);
        } else if (changed != null) {
            now.files.set(place, changed);
        } else {
            now.files.remove(place);
            if (place < now.index) now.index--;
        }
    }

    /** Opens a file of the list, and plays it from this place on as soon as it is ready. */
    private void load(int number, int place, boolean play) {
        giveBack();
        index = number;
        startAt = place;
        wanted = false;
        ended = broken = gone = false;
        width = height = 0;
        MediaPlayer made = player = new MediaPlayer();
        made.setAudioAttributes(kind);
        made.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK);
        made.setOnPreparedListener(opened -> opened());
        made.setOnCompletionListener(over -> ended());
        made.setOnErrorListener((failed, what, extra) -> {
            fail("error " + what + ", " + extra, null);
            return true;
        });
        made.setOnVideoSizeChangedListener((film, wide, high) -> {
            width = wide;
            height = high;
            tellWatchers();
        });
        if (surface != null) made.setSurface(surface);
        cover = null;
        describe();
        SavedFile file = file();
        if (isSound()) Pictures.get(context, file, COVER_WIDTH, picture -> {
            if (now != this || file() != file) return;
            cover = picture;
            describe();
            PlayService.refresh(context);
        });
        try {
            made.setDataSource(context, file.uri);
            made.prepareAsync();
        } catch (IOException | RuntimeException e) {
            fail("could not open it", e);
            return;
        }
        if (play) play();
        else tellAll();
    }

    /** The file is open now. */
    private void opened() {
        ready = true;
        byItself = false;
        if (startAt > 0) player.seekTo(startAt, MediaPlayer.SEEK_CLOSEST);
        if (wanted) player.start();
        describe();
        tellAll();
    }

    /** The end of the file: a song is followed by the next one, a video stays at its end. */
    private void ended() {
        if (isSound() && hasNext()) {
            byItself = true;
            load(index + 1, 0, true);
            return;
        }
        ended = true;
        wanted = false;
        noteStop();
        tellAll();
    }

    /** The phone cannot play this file. */
    private void fail(String why, Exception reason) {
        Log.e(Setup.TAG, "cannot play " + file().name + ": " + why, reason);
        giveBack();
        if (byItself && hasNext()) {
            // Nobody has asked for just this song, so it is left out.
            main.post(() -> {
                if (now == this && byItself) load(index + 1, 0, true);
            });
            return;
        }
        broken = true;
        gone = !SavedFiles.isThere(context, file());
        wanted = false;
        tellAll();
    }

    /** Closes the open file. */
    private void giveBack() {
        if (player != null) player.release();
        player = null;
        ready = false;
    }

    /** Plays. Other apps become silent, also YouTube itself. */
    void play() {
        // For example during a phone call the answer is no.
        if (sound.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return;
        wanted = true;
        later = false;
        session.setActive(true);
        if (player == null) {
            load(index, startAt, true);
            return;
        }
        if (ready) {
            if (ended) player.seekTo(0);
            ended = false;
            player.start();
        }
        tellAll();
    }

    /** Waits. */
    void pause() {
        wanted = later = false;
        if (ready && player.isPlaying()) player.pause();
        noteStop();
        tellAll();
    }

    /** What the big button does. */
    void toggle() {
        if (wanted) pause();
        else play();
    }

    /** Goes to the next file (1) or to the one before (-1). */
    void step(int by) {
        if (by < 0 && (index == 0 || position() > BEGINNING_MS)) seek(0, true);
        else if (index + by < files.size()) {
            noteStop();
            byItself = false;
            load(index + by, 0, true);
        }
    }

    /** Goes to a place. A rough jump shows the nearest whole picture at once, which is good while the finger moves. */
    void seek(int place, boolean exact) {
        place = Math.max(0, Math.min(length(), place));
        if (!ready) startAt = place;
        else {
            ended = false;
            player.seekTo(place, exact ? MediaPlayer.SEEK_CLOSEST : MediaPlayer.SEEK_CLOSEST_SYNC);
        }
        tellAll();
    }

    /** Where the pictures of a video are shown. Null for nowhere. */
    void showOn(Surface surface) {
        this.surface = surface;
        if (player != null) player.setSurface(surface);
    }

    /** Another app wants to be heard, or has finished. */
    private void focusChanged(int change) {
        if (change == AudioManager.AUDIOFOCUS_GAIN) {
            if (later) play();
        } else if (change == AudioManager.AUDIOFOCUS_LOSS) {
            pause();
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT && wanted) {
            pause();
            later = true;
        }
    }

    /** Where a long file goes on, in milliseconds. */
    private int lastStop(SavedFile file) {
        return file.length >= LONG_MS ? SavedFiles.lastStop(context, file) : 0;
    }

    /** Notes the place in a long file for the next time. */
    private void noteStop() {
        if (!ready || length() < LONG_MS) return;
        SavedFile file = file();
        int place = position(), stop = place < EDGE_MS || place > length() - EDGE_MS ? 0 : place;
        new Thread(() -> SavedFiles.noteStop(context, file, stop), "place").start();
    }

    /** Writes what is playing, for the lock screen and the notification. */
    private void describe() {
        SavedFile file = file();
        session.setMetadata(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, file.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, file.channel)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, length())
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cover).build());
    }

    /** Tells the lock screen, the notification and the open page what there is now. */
    private void tellAll() {
        long can = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SEEK_TO
                | PlaybackState.ACTION_STOP | PlaybackState.ACTION_SKIP_TO_PREVIOUS | (hasNext() ? PlaybackState.ACTION_SKIP_TO_NEXT : 0);
        int state = broken ? PlaybackState.STATE_ERROR : !wanted ? PlaybackState.STATE_PAUSED : ready ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_BUFFERING;
        session.setPlaybackState(new PlaybackState.Builder().setActions(can).setState(state, position(), state == PlaybackState.STATE_PLAYING ? 1 : 0).build());
        PlayService.refresh(context);
        tellWatchers();
    }

    /** The open file. */
    SavedFile file() {
        return files.get(index);
    }

    /** True for a song, false for a video. */
    boolean isSound() {
        return file().isSound();
    }

    /** True while it plays, or will as soon as the file is open. */
    boolean isWanted() {
        return wanted;
    }

    /** True when the phone cannot play the file. */
    boolean isBroken() {
        return broken;
    }

    /** True when it cannot be played because it is no longer there. */
    boolean isGone() {
        return gone;
    }

    /** True when there is a file after this one. */
    boolean hasNext() {
        return index + 1 < files.size();
    }

    /** The place in milliseconds. */
    int position() {
        return !ready ? startAt : ended ? length() : player.getCurrentPosition();
    }

    /** The length in milliseconds. */
    int length() {
        return ready && player.getDuration() > 0 ? player.getDuration() : (int) file().length;
    }

    /** The shape of a video, width divided by height. 0 while it is not known. */
    float shape() {
        return width > 0 && height > 0 ? width / (float) height : 0;
    }

    /** The cover of the song for the notification, or null. */
    Bitmap cover() {
        return cover;
    }

    /** What the notification needs to belong to this player. */
    MediaSession.Token token() {
        return session.getSessionToken();
    }

    /** The buttons of headphones, of the lock screen, of a car or a watch. */
    private final class Buttons extends MediaSession.Callback {
        /** Play. */
        @Override public void onPlay() {
            play();
        }

        /** Pause. */
        @Override public void onPause() {
            pause();
        }

        /** The next file. */
        @Override public void onSkipToNext() {
            step(1);
        }

        /** The beginning, or the file before. */
        @Override public void onSkipToPrevious() {
            step(-1);
        }

        /** The line in the notification was moved. */
        @Override public void onSeekTo(long place) {
            seek((int) place, true);
        }

        /** Stop. */
        @Override public void onStop() {
            close();
        }
    }
}
