package dev.ink.home;

import android.content.*;
import android.content.pm.*;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.media.MediaMetadata;
import android.media.browse.MediaBrowser;
import android.media.session.*;
import android.service.media.MediaBrowserService;
import java.util.*;

/** One foreground-only set of controllers, for the Widgets workspace. */
final class Sources {
    interface Listener {
        void playing(MediaController source, PlaybackState state, MediaMetadata data);
        void anonymous(boolean audible);
    }
    private final Home a;
    private final Listener listener;
    private final AudioManager audio;
    private final List<Watch> controllers = new ArrayList<>();
    private final List<Link> links = new ArrayList<>();
    private Watch current;
    private boolean registered, audible, discovering, generic;
    private int attempt;
    private final Runnable check = this::audioChanged;
    private final Runnable fallback = this::showGeneric;
    private final AudioManager.AudioPlaybackCallback events =
            new AudioManager.AudioPlaybackCallback() {
                @Override
                public void onPlaybackConfigChanged(List<AudioPlaybackConfiguration> streams) {
                    if (!registered || !a.running)
                        return;
                    a.main.removeCallbacks(check);
                    a.main.postDelayed(check, 90);
                }
            };

    Sources(Home a, Listener listener) {
        this.a = a;
        this.listener = listener;
        audio = a.getSystemService(AudioManager.class);
    }

    void start() {
        stop();
        if (!a.running)
            return;
        if (audio != null)
            try {
                audio.registerAudioPlaybackCallback(events, a.main);
                registered = true;
            } catch (RuntimeException ignored) {
            }
        audioChanged();
    }

    void stop() {
        a.main.removeCallbacks(check);
        a.main.removeCallbacks(fallback);
        if (registered)
            try {
                audio.unregisterAudioPlaybackCallback(events);
            } catch (RuntimeException ignored) {
            }
        registered = audible = generic = false;
        disconnect();
        clearControllers();
    }

    private void clearControllers() {
        for (Watch w : controllers) w.release();
        controllers.clear();
        current = null;
    }

    private void watch(MediaController c) {
        if (c == null)
            return;
        try {
            for (Watch w : controllers)
                if (c.getSessionToken().equals(w.controller.getSessionToken()))
                    return;
            Watch w = new Watch(c);
            controllers.add(w);
        } catch (RuntimeException ignored) {
        }
    }

    private final class Watch extends MediaController.Callback {
        final MediaController controller;
        PlaybackState state;

        Watch(MediaController c) {
            controller = c;
            c.registerCallback(this, a.main);
            try {
                state = c.getPlaybackState();
            } catch (RuntimeException e) {
                release();
                throw e;
            }
        }

        void release() {
            try {
                controller.unregisterCallback(this);
            } catch (RuntimeException ignored) {
            }
        }

        @Override
        public void onPlaybackStateChanged(PlaybackState s) {
            if (!controllers.contains(this))
                return;
            boolean controlsChanged =
                    state == null || s == null || state.getActions() != s.getActions();
            state = s;
            choose(controlsChanged && this == current);
        }

        @Override
        public void onMetadataChanged(MediaMetadata m) {
            if (this == current && controllers.contains(this))
                listener.playing(controller, state, m);
        }

        @Override
        public void onSessionDestroyed() {
            if (controllers.remove(this)) {
                release();
                choose(false);
            }
        }
    }

    private void choose(boolean force) {
        Watch best = null;
        for (Watch w : controllers) {
            if (w.state == null || w.state.getState() != PlaybackState.STATE_PLAYING)
                continue;
            if (best == null
                    || w.state.getLastPositionUpdateTime() > best.state.getLastPositionUpdateTime())
                best = w;
        }
        if (best != null) {
            a.main.removeCallbacks(fallback);
            generic = false;
            if (best != current || force) {
                current = best;
                MediaMetadata m = null;
                try {
                    m = best.controller.getMetadata();
                } catch (RuntimeException ignored) {
                }
                listener.playing(best.controller, best.state, m);
            }
        } else {
            if (current != null || (generic && !audible)) {
                current = null;
                generic = false;
                listener.anonymous(false);
            }
            if (audible && !generic) {
                // Give the matching controller time to arrive before showing
                // basic headset controls. Never leave a paused track on screen.
                a.main.removeCallbacks(fallback);
                a.main.postDelayed(fallback, 500);
            }
        }
    }

    private boolean musicActive() {
        if (audio == null)
            return false;
        // isMusicActive can lag behind pause. The active configurations also
        // distinguish music/video from UI sounds, notifications and calls.
        try {
            for (AudioPlaybackConfiguration p : audio.getActivePlaybackConfigurations()) {
                int usage = p.getAudioAttributes().getUsage();
                if (usage == AudioAttributes.USAGE_MEDIA
                        || (usage == AudioAttributes.USAGE_UNKNOWN && audio.isMusicActive()))
                    return true;
            }
            return false;
        } catch (RuntimeException ignored) {
            try {
                return audio.isMusicActive();
            } catch (RuntimeException e) {
                return false;
            }
        }
    }

    private void showGeneric() {
        if (!a.running || current != null || !audible || !musicActive() || generic)
            return;
        generic = true;
        listener.anonymous(true);
    }

    private void audioChanged() {
        a.main.removeCallbacks(check);
        if (!a.running)
            return;
        audible = musicActive();
        if (audible && !discovering && a.option("directMedia", true))
            discover();
        if (!audible && discovering) {
            disconnect();
            clearControllers();
            if (!generic)
                listener.anonymous(false);
        }
        choose(false);
        // Some devices miss the callback when a headset resumes playback.
        // One foreground-only recheck; stop() removes it when Home is hidden.
        a.main.postDelayed(check, 1800);
    }

    void mediaKey(int key) {
        if (audio == null)
            return;
        try {
            audio.dispatchMediaKeyEvent(
                    new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, key));
            audio.dispatchMediaKeyEvent(
                    new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, key));
            a.main.removeCallbacks(check);
            a.main.postDelayed(check, 180);
        } catch (RuntimeException e) {
            a.toast("Player unavailable");
        }
    }

    /**
     * No privileged access: only exported media-browser endpoints may accept a
     * connection. Never request a media library or subscribe to its contents.
     */
    private void discover() {
        discovering = true;
        int request = ++attempt;
        a.worker.execute(() -> {
            Set<ComponentName> names = new LinkedHashSet<>();
            try {
                PackageManager pm = a.getPackageManager();
                Intent query = new Intent(MediaBrowserService.SERVICE_INTERFACE)
                                       .addFlags(Intent.FLAG_EXCLUDE_STOPPED_PACKAGES);
                for (ResolveInfo match : pm.queryIntentServices(query, 0)) {
                    ServiceInfo s = match.serviceInfo;
                    if (s == null || !s.exported || !s.enabled)
                        continue;
                    if (s.permission != null
                            && a.checkSelfPermission(s.permission)
                                    != PackageManager.PERMISSION_GRANTED)
                        continue;
                    if ((s.applicationInfo.flags & ApplicationInfo.FLAG_STOPPED) != 0)
                        continue;
                    if (pm.getLaunchIntentForPackage(s.packageName) == null)
                        continue;
                    names.add(new ComponentName(s.packageName, s.name));
                }
            } catch (RuntimeException ignored) {
            }
            a.main.post(() -> {
                if (request != attempt || !a.running || !audible)
                    return;
                for (ComponentName name : names) try {
                        Link link = new Link(name);
                        links.add(link);
                        link.connect();
                    } catch (RuntimeException ignored) {
                    }
            });
        });
    }

    private void disconnect() {
        discovering = false;
        attempt++;
        for (Link link : links) link.close();
        links.clear();
    }

    private final class Link extends MediaBrowser.ConnectionCallback {
        final MediaBrowser browser;
        final Runnable timeout = this::failed;
        MediaController controller;

        Link(ComponentName name) {
            browser = new MediaBrowser(a, name, this, null);
        }

        void connect() {
            a.main.postDelayed(timeout, 3000);
            try {
                browser.connect();
            } catch (RuntimeException e) {
                failed();
            }
        }

        @Override
        public void onConnected() {
            a.main.removeCallbacks(timeout);
            if (!links.contains(this) || !a.running)
                return;
            try {
                controller = new MediaController(a, browser.getSessionToken());
                watch(controller);
                choose(false);
            } catch (RuntimeException ignored) {
                failed();
            }
        }

        @Override
        public void onConnectionSuspended() {
            failed();
        }

        @Override
        public void onConnectionFailed() {
            failed();
        }

        void close() {
            a.main.removeCallbacks(timeout);
            try {
                browser.disconnect();
            } catch (RuntimeException ignored) {
            }
        }

        void failed() {
            if (!links.remove(this))
                return;
            close();
            if (controller != null) {
                for (Iterator<Watch> it = controllers.iterator(); it.hasNext();) {
                    Watch w = it.next();
                    if (w.controller == controller) {
                        it.remove();
                        w.release();
                    }
                }
                choose(false);
            }
        }
    }
}
