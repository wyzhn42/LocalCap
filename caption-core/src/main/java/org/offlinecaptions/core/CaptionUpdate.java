package org.offlinecaptions.core;

public record CaptionUpdate(String text, WaitingState waitingState) {
    public enum WaitingState {
        WAITING_FOR_PLAYBACK,
        LISTENING,
        NO_AUDIO
    }
}
