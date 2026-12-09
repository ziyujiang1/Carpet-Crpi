package com.crpi.replaybot.tas;

import com.crpi.replaybot.engine.ReplayEngine;
import com.crpi.replaybot.executor.ReplayActor;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * TAS controls bound to one replay engine: savestates, step, stepback,
 * seek, reverse. Savestates capture the player through the snapshot model;
 * the engine position is part of the state.
 */
public final class TasController {
    private final ReplayEngine engine;
    private final ReplayActor actor;
    private final Map<String, PlayerStateSnapshot> savestates = new LinkedHashMap<>();
    private final int limit;

    public TasController(ReplayEngine engine, ReplayActor actor) {
        this(engine, actor, 50);
    }

    public TasController(ReplayEngine engine, ReplayActor actor, int limit) {
        this.engine = engine;
        this.actor = actor;
        this.limit = Math.max(1, limit);
    }

    public boolean save(String name) {
        if (this.savestates.size() >= this.limit) {
            return false;
        }
        this.savestates.put(name, new PlayerStateSnapshot(name, this.actor.handle(), this.engine.tickIndex()));
        return true;
    }

    public boolean load(String name) {
        PlayerStateSnapshot snapshot = this.savestates.get(name);
        if (snapshot == null) {
            return false;
        }
        this.engine.seek(snapshot.tick);
        snapshot.restore(this.actor.handle());
        this.engine.pause();
        return true;
    }

    public boolean delete(String name) {
        return this.savestates.remove(name) != null;
    }

    public List<String> listStates() {
        return new ArrayList<>(this.savestates.keySet());
    }

    public boolean hasState(String name) {
        return this.savestates.containsKey(name);
    }

    public int size() {
        return this.savestates.size();
    }
}
