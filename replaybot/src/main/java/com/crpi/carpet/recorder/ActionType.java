package com.crpi.carpet.recorder;

/** Recorded player action types. */
public enum ActionType {
    /** Holding left click against a block (mining). */
    DIG,
    /** Right click against a block (place / use / open container). */
    USE,
    /** Right click in the air (use held item). */
    USE_ITEM,
    /** Left click against an entity (attack). */
    ATTACK,
    /** Click inside an opened container GUI (take/put items). */
    GUI_CLICK,
    /** Releasing a held-use item (bow/trident/spear draw, elytra). */
    USE_RELEASE,
    /** Closing an opened container GUI (E key). */
    CLOSE_GUI,
    /** Dropping the selected item (Q key). */
    DROP_ITEM,
    /** Right-click interacting with an entity (villager trade, animal feed...). */
    INTERACT_ENTITY
}
