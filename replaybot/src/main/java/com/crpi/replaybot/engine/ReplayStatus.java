package com.crpi.replaybot.engine;

/**
 * Playback state machine.
 */
public enum ReplayStatus {
    LOADED,
    RUNNING,
    PAUSED,
    REVERSING,
    FINISHED
}
