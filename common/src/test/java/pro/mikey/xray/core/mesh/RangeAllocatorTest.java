package pro.mikey.xray.core.mesh;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

public class RangeAllocatorTest {
    @Test
    void failsWhenFullUntilGrown() {
        var allocator = new RangeAllocator(10);
        assertEquals(0, allocator.allocate(8));
        assertEquals(-1, allocator.allocate(4));

        allocator.grow(20);
        assertEquals(8, allocator.allocate(12));
        assertEquals(20, allocator.used());
    }

    @Test
    void joinsReleasedRanges() {
        var allocator = new RangeAllocator(30);
        for (int i = 0; i < 3; i++) {
            assertEquals(i * 10, allocator.allocate(10));
        }

        allocator.release(0, 10);
        allocator.release(20, 10);
        assertEquals(-1, allocator.allocate(30));
        allocator.release(10, 10);
        assertEquals(0, allocator.allocate(30));
    }

    @Test
    void neverHandsOutOverlappingRanges() {
        var random = new Random(11);
        var allocator = new RangeAllocator(1000);
        List<int[]> ranges = new ArrayList<>();
        boolean[] taken = new boolean[1 << 16];

        for (int i = 0; i < 20_000; i++) {
            if (!ranges.isEmpty() && random.nextInt(100) < 48) {
                int[] range = ranges.remove(random.nextInt(ranges.size()));
                allocator.release(range[0], range[1]);
                for (int j = 0; j < range[1]; j++) {
                    taken[range[0] + j] = false;
                }
                continue;
            }

            int size = 1 + random.nextInt(60);
            int start = allocator.allocate(size);
            while (start < 0) {
                allocator.grow(allocator.capacity() * 2);
                start = allocator.allocate(size);
            }

            for (int j = 0; j < size; j++) {
                assertFalse(taken[start + j]);
                taken[start + j] = true;
            }
            assertTrue(start + size <= allocator.capacity());
            ranges.add(new int[]{start, size});
        }

        ranges.forEach(range -> allocator.release(range[0], range[1]));
        assertEquals(0, allocator.used());
        assertEquals(0, allocator.allocate(allocator.capacity()), "Everything should be free again as one range");
    }
}
