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
    private Set<Edge> flush(SectionOutliner outliner, int originX, int originY, int originZ, boolean joined) {
        Set<Edge> edges = new HashSet<>();
        this.lines = 0;
        outliner.flush(originX, originY, originZ, joined, (x, y, z, axis, length, color) -> {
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

        assertEquals(expected, flush(outliner, 100, -64, 200, false));
        assertEquals(12, this.lines);
    }

    @Test
    void joinsBlocksInARow() {
        var outliner = new SectionOutliner();
        for (int x = 0; x < 16; x++) {
            outliner.add(index(x, 0, 15), RED);
        }

        flush(outliner, 0, 0, 0, false);
        // 4 long lines, and a square of 4 at each of the 17 steps along them
        assertEquals(4 + 17 * 4, this.lines);
    }

    @Test
    void joinsAFullSection() {
        var outliner = new SectionOutliner();
        for (int i = 0; i < 4096; i++) {
            outliner.add(i, RED);
        }

        flush(outliner, 0, 0, 0, false);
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

            assertEquals(expected, flush(outliner, 32, -16, -48, false));
            assertTrue(outliner.isEmpty());
        }
    }

    @Test
    void joinedOutlinesOnlyFollowTheShape() {
        var outliner = new SectionOutliner();
        for (int i = 0; i < 4096; i++) {
            outliner.add(i, RED);
        }
        flush(outliner, 0, 0, 0, true);
        assertEquals(12, this.lines, "A solid cube is still a cube, however large");

        outliner.add(index(4, 4, 4), RED);
        outliner.add(index(5, 5, 4), RED);
        flush(outliner, 0, 0, 0, true);
        // They share one edge, and 4 pairs of edges carry straight on from one block to the other
        assertEquals(24 - 1 - 4, this.lines, "Blocks only touching along an edge keep it");

        outliner.add(index(4, 4, 4), RED);
        outliner.add(index(5, 4, 4), BLACK);
        flush(outliner, 0, 0, 0, true);
        assertEquals(24, this.lines, "Different colors aren't joined");
    }

    /// Checks each edge against the four blocks around it, one at a time
    @Test
    void joinedOutlinesMatchCheckingEveryEdge() {
        var random = new Random(12);
        var outliner = new SectionOutliner();
        for (int round = 0; round < 300; round++) {
            double density = random.nextDouble();
            int colors = 1 + random.nextInt(4);
            int[] blocks = new int[4096];
            Set<Edge> all = new HashSet<>();
            for (int i = 0; i < 4096; i++) {
                if (random.nextDouble() < density) {
                    blocks[i] = BLACK | random.nextInt(colors);
                    outliner.add(i, blocks[i]);
                    addCube(all, i & 15, i >> 8, i >> 4 & 15, blocks[i]);
                }
            }

            all.removeIf(edge -> {
                // The two directions across the edge
                int[] a = edge.axis == 0 ? new int[]{0, 1, 0} : new int[]{1, 0, 0};
                int[] b = edge.axis == 2 ? new int[]{0, 1, 0} : new int[]{0, 0, 1};
                boolean[] filled = new boolean[4];
                int count = 0;
                for (int i = 0; i < 4; i++) {
                    int da = i & 1;
                    int db = i >> 1;
                    int x = edge.x - a[0] * da - b[0] * db;
                    int y = edge.y - a[1] * da - b[1] * db;
                    int z = edge.z - a[2] * da - b[2] * db;
                    filled[i] = x >= 0 && y >= 0 && z >= 0 && x < 16 && y < 16 && z < 16 && blocks[index(x, y, z)] == edge.color;
                    count += filled[i] ? 1 : 0;
                }
                // Inside the vein, or two blocks side by side
                return count == 4 || count == 2 && filled[0] != filled[3];
            });

            assertEquals(all, flush(outliner, 0, 0, 0, true));
        }
    }
}
