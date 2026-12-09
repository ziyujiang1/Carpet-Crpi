package com.crpi.replaybot.executor;

import com.crpi.fakeplayer.fakeplayer.FakePlayerHandle;
import com.crpi.fakeplayer.navigation.NavigationManager;

/**
 * The only execution surface ReplayBot may use. Implementations translate
 * replay actions into CRPI-FakePlayer API calls.
 */
public interface ReplayActor {

    /** Executes one action immediately (server thread). */
    void execute(ReplayAction action);

    /** Navigation engine of the actor's fake player. */
    NavigationManager navigation();

    /** The underlying fake player handle. */
    FakePlayerHandle handle();

    /** Releases inputs / cancels tasks (called on stop/pause). */
    void reset();
}
