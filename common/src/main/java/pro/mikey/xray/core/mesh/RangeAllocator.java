package pro.mikey.xray.core.mesh;

import java.util.Map;
import java.util.TreeMap;

/// First fit allocator over a growable range, used to hand out space in the shared vertex buffer
public final class RangeAllocator {
    // Free ranges by start, never touching each other
    private final TreeMap<Integer, Integer> free = new TreeMap<>();
    private int capacity;
    private int used;

    public RangeAllocator(int capacity) {
        this.capacity = capacity;
        this.free.put(0, capacity);
    }

    /// @return the start of the range, or -1 when nothing is large enough
    public int allocate(int size) {
        if (size <= 0) {
            throw new IllegalArgumentException("Size must be positive: " + size);
        }

        for (Map.Entry<Integer, Integer> range : this.free.entrySet()) {
            int length = range.getValue();
            if (length < size) {
                continue;
            }

            int start = range.getKey();
            this.free.remove(start);
            if (length > size) {
                this.free.put(start + size, length - size);
            }

            this.used += size;
            return start;
        }

        return -1;
    }

    public void release(int start, int size) {
        this.used -= size;
        this.addFree(start, size);
    }

    public void grow(int newCapacity) {
        if (newCapacity <= this.capacity) {
            throw new IllegalArgumentException("Can't grow from " + this.capacity + " to " + newCapacity);
        }

        int added = newCapacity - this.capacity;
        int start = this.capacity;
        this.capacity = newCapacity;
        this.addFree(start, added);
    }

    public int capacity() {
        return this.capacity;
    }

    public int used() {
        return this.used;
    }

    private void addFree(int start, int size) {
        Map.Entry<Integer, Integer> before = this.free.floorEntry(start);
        if (before != null && before.getKey() + before.getValue() == start) {
            start = before.getKey();
            size += before.getValue();
        }

        Integer after = this.free.remove(start + size);
        if (after != null) {
            size += after;
        }

        this.free.put(start, size);
    }
}
