package com.crpi.replaybot.record;

import com.crpi.replaybot.event.ReplayEvent;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

/**
 * The product of a recording session: an ordered event timeline plus file
 * metadata. The public events list remains mutable for the file readers, while
 * its mutations invalidate a lazily-built tick index used during playback.
 */
public final class ReplayTimeline {
    public String name;
    public String author;
    public long created;
    public String gameMode;
    public final List<ReplayEvent> events = new IndexedEventList();

    private long indexedVersion = -1;
    private long mutationVersion;
    private long durationTicks;
    private NavigableMap<Long, List<ReplayEvent>> eventsByTick = new TreeMap<>();

    public ReplayTimeline(String name, String author, String gameMode) {
        this.name = name;
        this.author = author;
        this.gameMode = gameMode;
        this.created = System.currentTimeMillis();
    }

    public long durationTicks() {
        ensureIndex();
        return this.durationTicks;
    }

    public int size() {
        return this.events.size();
    }

    public boolean isEmpty() {
        return this.events.isEmpty();
    }

    /** Events at exactly {@code tick}, in original insertion order. */
    public List<ReplayEvent> eventsAt(long tick) {
        ensureIndex();
        return this.eventsByTick.getOrDefault(tick, List.of());
    }

    private void invalidateIndex() {
        this.mutationVersion++;
    }

    private void ensureIndex() {
        if (this.indexedVersion == this.mutationVersion) {
            return;
        }
        NavigableMap<Long, List<ReplayEvent>> rebuilt = new TreeMap<>();
        long maxTick = 0;
        for (ReplayEvent event : this.events) {
            if (event == null) {
                continue;
            }
            rebuilt.computeIfAbsent(event.tick(), ignored -> new ArrayList<>()).add(event);
            maxTick = Math.max(maxTick, event.tick());
        }
        rebuilt.replaceAll((tick, values) -> List.copyOf(values));
        this.eventsByTick = rebuilt;
        this.durationTicks = rebuilt.isEmpty() ? 0 : maxTick;
        this.indexedVersion = this.mutationVersion;
    }

    private final class IndexedEventList extends AbstractList<ReplayEvent> {
        private final ArrayList<ReplayEvent> delegate = new ArrayList<>();

        @Override
        public ReplayEvent get(int index) {
            return this.delegate.get(index);
        }

        @Override
        public int size() {
            return this.delegate.size();
        }

        @Override
        public ReplayEvent set(int index, ReplayEvent element) {
            ReplayEvent previous = this.delegate.set(index, element);
            invalidateIndex();
            return previous;
        }

        @Override
        public void add(int index, ReplayEvent element) {
            this.delegate.add(index, element);
            invalidateIndex();
        }

        @Override
        public ReplayEvent remove(int index) {
            ReplayEvent removed = this.delegate.remove(index);
            invalidateIndex();
            return removed;
        }

        @Override
        protected void removeRange(int fromIndex, int toIndex) {
            if (fromIndex != toIndex) {
                this.delegate.subList(fromIndex, toIndex).clear();
                invalidateIndex();
            }
        }

        @Override
        public void clear() {
            if (!this.delegate.isEmpty()) {
                this.delegate.clear();
                invalidateIndex();
            }
        }
    }
}
