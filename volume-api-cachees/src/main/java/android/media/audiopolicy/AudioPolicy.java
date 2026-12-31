package android.media.audiopolicy;

import android.media.AudioFocusInfo;

/** Signatures d'AOSP 15 à 17, sans corps : voir volume-api-cachees/build.gradle.kts. */
public class AudioPolicy {
    private AudioPolicy() {}

    public abstract static class AudioPolicyFocusListener {
        public void onAudioFocusRequest(AudioFocusInfo afi, int requestResult) {}

        public void onAudioFocusAbandon(AudioFocusInfo afi) {}
    }
}
