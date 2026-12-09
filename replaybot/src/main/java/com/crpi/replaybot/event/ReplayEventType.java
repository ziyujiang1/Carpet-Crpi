package com.crpi.replaybot.event;

/**
 * All event kinds a recording can contain. Execution of every action event
 * is delegated to CRPI-FakePlayer.
 */
public enum ReplayEventType {
    MOVE,
    LOOK,
    ATTACK,
    DIG,
    USE,
    USE_ITEM,
    USE_RELEASE,
    INTERACT_ENTITY,
    GUI_CLICK,
    CLOSE_GUI,
    DROP_ITEM,
    JUMP,
    SNEAK,
    SPRINT,
    NAVIGATION,
    INVENTORY_CHANGE,
    CHAT,
    COMMAND;

    public static ReplayEventType parse(String name) {
        try {
            return valueOf(name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
