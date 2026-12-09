package com.crpi.carpet.recorder;

import java.util.List;

/**
 * One tick of recorded player state.
 *
 * @param x      feet X
 * @param y      feet Y
 * @param z      feet Z
 * @param yaw    body yaw
 * @param pitch  head pitch
 * @param sneak  sneaking state
 * @param sprint sprinting state
 * @param slot   selected hotbar slot
 * @param actions actions performed during this tick (may be empty)
 */
public record RecordingFrame(
    double x,
    double y,
    double z,
    float yaw,
    float pitch,
    boolean sneak,
    boolean sprint,
    int slot,
    List<ActionEvent> actions
) {
}
