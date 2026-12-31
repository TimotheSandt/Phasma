package android.media;

/** Signatures d'AOSP 15 à 17, sans corps : voir volume-api-cachees/build.gradle.kts. */
public final class AudioFocusInfo {
    private AudioFocusInfo() {}

    public int getClientUid() {
        throw new UnsupportedOperationException();
    }

    public String getClientId() {
        throw new UnsupportedOperationException();
    }

    public int getGainRequest() {
        throw new UnsupportedOperationException();
    }
}
