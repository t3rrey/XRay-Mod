package pro.mikey.xray.core.mesh;

/// Lines for the GPU to draw as lines, always a pixel wide. In the layout of POSITION_COLOR.
///
/// The game's own lines are quads, as that's the only way to make them wider. At one pixel both look the same, but these
/// are a third of the size, half the vertices and don't need an index buffer.
public final class EdgeBuffer extends MeshBuffer {
    // Position and color
    private static final int VERTEX_INTS = 4;
    public static final int VERTICES_PER_LINE = 2;
    private static final int LINE_INTS = VERTEX_INTS * VERTICES_PER_LINE;
    public static final int LINE_BYTES = LINE_INTS * Integer.BYTES;

    public EdgeBuffer(int initialLines) {
        super(initialLines, LINE_INTS);
    }

    @Override
    public void add(float x, float y, float z, int axis, float length, int argb) {
        int index = this.addLine();
        int[] data = this.data;
        int color = toVertexColor(argb);

        data[index] = Float.floatToRawIntBits(x);
        data[index + 1] = Float.floatToRawIntBits(y);
        data[index + 2] = Float.floatToRawIntBits(z);
        data[index + 3] = color;
        data[index + 4] = Float.floatToRawIntBits(axis == 0 ? x + length : x);
        data[index + 5] = Float.floatToRawIntBits(axis == 1 ? y + length : y);
        data[index + 6] = Float.floatToRawIntBits(axis == 2 ? z + length : z);
        data[index + 7] = color;
    }
}
