package pro.mikey.xray.core.mesh;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

public class SectionOutlinerTest {
    private static final int RED = 0xFFFF0000;
    private static final int BLACK = 0xFF000000;

    private record Edge(int x, int y, int z, int axis, int color) {
    }

    private int lines;

    /// Splits the lines back up into the edges of single blocks, failing if any edge is covered twice
    private Set<Edge> flush(SectionOutliner outliner, int originX, int originY, int originZ) {
        Set<Edge> edges = new HashSet<>();
        this.lines = 0;
        outliner.flush(originX, originY, originZ, (x, y, z, axis, length, color) -> {
            this.lines++;
            for (int i = 0; i < length; i++) {
                assertTrue(edges.add(new Edge(axis == 0 ? x + i : x, axis == 1 ? y + i : y, axis == 2 ? z + i : z, axis, color)), "Edge drawn twice");
            }
        });
        return edges;
    }

    /// Every edge of every block on its own, which is what the outliner has to match
    private static void addCube(Set<Edge> edges, int x, int y, int z, int color) {
        for (int a = 0; a <= 1; a++) {
            for (int b = 0; b <= 1; b++) {
                edges.add(new Edge(x, y + a, z + b, 0, color));
                edges.add(new Edge(x + a, y, z + b, 1, color));
                edges.add(new Edge(x + a, y + b, z, 2, color));
            }
        }
    }

    private static int index(int x, int y, int z) {
        return y << 8 | z << 4 | x;
    }

    @Test
    void outlinesSingleBlockWithTwelveLines() {
        var outliner = new SectionOutliner();
        outliner.add(index(3, 5, 7), RED);

        Set<Edge> expected = new HashSet<>();
        addCube(expected, 103, -59, 207, RED);

        assertEquals(expected, flush(outliner, 100, -64, 200));
        assertEquals(12, this.lines);
    }

    @Test
    void joinsBlocksInARow() {
        var outliner = new SectionOutliner();
        for (int x = 0; x < 16; x++) {
            outliner.add(index(x, 0, 15), RED);
        }

        flush(outliner, 0, 0, 0);
        // 4 long lines, and a square of 4 at each of the 17 steps along them
        assertEquals(4 + 17 * 4, this.lines);
    }

    @Test
    void joinsAFullSection() {
        var outliner = new SectionOutliner();
        for (int i = 0; i < 4096; i++) {
            outliner.add(i, RED);
        }

        flush(outliner, 0, 0, 0);
        assertEquals(3 * 17 * 17, this.lines);
    }

    @Test
    void matchesDrawingEveryBlockOnItsOwn() {
        var random = new Random(11);
        var outliner = new SectionOutliner(); // Reused, so anything left over from the last round shows up
        for (int round = 0; round < 300; round++) {
            double density = random.nextDouble() * random.nextDouble();
            int colors = 1 + random.nextInt(20);

            Set<Edge> expected = new HashSet<>();
            for (int i = 0; i < 4096; i++) {
                if (random.nextDouble() < density) {
                    int color = BLACK | random.nextInt(colors);
                    outliner.add(i, color);
                    addCube(expected, 32 + (i & 15), -16 + (i >> 8), -48 + (i >> 4 & 15), color);
                }
            }

            assertEquals(expected, flush(outliner, 32, -16, -48));
            assertTrue(outliner.isEmpty());
        }
    }
}
