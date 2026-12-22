package pro.mikey.xray.core.mesh;

/// Lines of any width, in the layout of POSITION_COLOR_NORMAL_LINE_WIDTH. An [EdgeBuffer] is a lot less to draw if they're
/// a pixel wide, but this is the only kind of line shader packs know what to do with.
public final class LineBuffer extends MeshBuffer {
    // Position, color, normal and width
    private static final int VERTEX_INTS = 6;
    // The line shader widens each line into a quad, so both ends are in there twice
    public static final int VERTICES_PER_LINE = 4;
    private static final int LINE_INTS = VERTEX_INTS * VERTICES_PER_LINE;
    public static final int LINE_BYTES = LINE_INTS * Integer.BYTES;
    public static final int INDICES_PER_LINE = 6;

    public LineBuffer(int initialLines) {
        super(initialLines, LINE_INTS);
    }

    @Override
    public void add(float x, float y, float z, int axis, float length, int argb) {
        this.axisLine(x, y, z, axis, length, argb, 1);
    }

    public void box(float minX, float minY, float minZ, float maxX, float maxY, float maxZ, int argb, float width) {
        for (int i = 0; i < 4; i++) {
            float a = (i & 1) == 0 ? 0 : 1;
            float b = (i & 2) == 0 ? 0 : 1;

            this.axisLine(minX, minY + a * (maxY - minY), minZ + b * (maxZ - minZ), 0, maxX - minX, argb, width);
            this.axisLine(minX + a * (maxX - minX), minY, minZ + b * (maxZ - minZ), 1, maxY - minY, argb, width);
            this.axisLine(minX + a * (maxX - minX), minY + b * (maxY - minY), minZ, 2, maxZ - minZ, argb, width);
        }
    }

    private void axisLine(float x, float y, float z, int axis, float length, int argb, float width) {
        int index = this.addLine();
        int normal = 127 << (LITTLE_ENDIAN ? axis * 8 : 24 - axis * 8);
        int color = toVertexColor(argb);

        this.vertex(index, x, y, z, color, normal, width);
        this.vertex(index + VERTEX_INTS, x, y, z, color, normal, width);

        x += axis == 0 ? length : 0;
        y += axis == 1 ? length : 0;
        z += axis == 2 ? length : 0;
        this.vertex(index + VERTEX_INTS * 2, x, y, z, color, normal, width);
        this.vertex(index + VERTEX_INTS * 3, x, y, z, color, normal, width);
    }

    private void vertex(int index, float x, float y, float z, int color, int normal, float width) {
        this.data[index] = Float.floatToRawIntBits(x);
        this.data[index + 1] = Float.floatToRawIntBits(y);
        this.data[index + 2] = Float.floatToRawIntBits(z);
        this.data[index + 3] = color;
        this.data[index + 4] = normal;
        this.data[index + 5] = Float.floatToRawIntBits(width);
    }
}
