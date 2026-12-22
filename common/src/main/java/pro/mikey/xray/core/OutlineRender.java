package pro.mikey.xray.core;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryStack;
import pro.mikey.xray.XRay;
import pro.mikey.xray.core.loot.LootTracker;
import pro.mikey.xray.core.mesh.EdgeBuffer;
import pro.mikey.xray.core.mesh.LineBuffer;

import java.util.*;

public class OutlineRender {
	// Outlines are drawn over everything else, so none of these have a depth test. This one mimics the vanilla lines
	// pipeline, for loot as it's thicker than a pixel, and for everything when there's a shader pack.
	public static final RenderPipeline LINES_PIPELINE = RenderPipeline.builder()
			.withLocation(XRay.id("pipeline/xray_lines"))
			.withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
			.withUniform("Projection", UniformType.UNIFORM_BUFFER)
			.withUniform("Fog", UniformType.UNIFORM_BUFFER)
			.withUniform("Globals", UniformType.UNIFORM_BUFFER)
			.withVertexShader("core/rendertype_lines")
			.withFragmentShader("core/rendertype_lines")
			.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
			.withCull(false)
			.withVertexFormat(DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH, VertexFormat.Mode.LINES)
			.withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, false))
			.build();

	// Without blending the GPU doesn't have to read back what's already there, and can skip pixels that end up covered
	public static final RenderPipeline EDGES_PIPELINE = edges("pipeline/xray_edges", ColorTargetState.DEFAULT);
	public static final RenderPipeline TRANSLUCENT_EDGES_PIPELINE = edges("pipeline/xray_translucent_edges", new ColorTargetState(BlendFunction.TRANSLUCENT));

	// Keeps the index buffer for quads small enough for 16 bit indices, larger draws are split up
	private static final int MAX_QUADS_PER_DRAW = (1 << 16) / LineBuffer.VERTICES_PER_LINE;

	private static final Vector4f WHITE = new Vector4f(1.0F, 1.0F, 1.0F, 1.0F);
	private static final Vector3f NO_OFFSET = new Vector3f();
	private static final Matrix4f IDENTITY = new Matrix4f();

	private static final OutlineArena ARENA = new OutlineArena();

	// Kept in the order they're in the buffer, so outlines next to each other can go in the same draw
	private static final List<Outline> OUTLINES = new ArrayList<>();
	private static final Comparator<Outline> BUFFER_ORDER = Comparator.<Outline>comparingInt(outline -> outline.slot.page().order).thenComparingInt(outline -> outline.slot.start());
	private static boolean outlinesUnsorted = false;

	// First line and line count of each draw, and the page it's in. Reused between frames.
	private static int[] draws = new int[64];
	private static OutlineArena.Page[] drawPages = new OutlineArena.Page[32];

	@Nullable
	private static GpuBuffer noFogBuffer = null;

	private static RenderPipeline edges(String name, ColorTargetState target) {
		return RenderPipeline.builder()
				.withLocation(XRay.id(name))
				.withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
				.withUniform("Projection", UniformType.UNIFORM_BUFFER)
				.withVertexShader(XRay.id("core/edges"))
				.withFragmentShader(XRay.id("core/edges"))
				.withColorTargetState(target)
				.withCull(false)
				.withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.DEBUG_LINES)
				.withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, false))
				.build();
	}

	public static void renderBlocks() {
		ScanController controller = ScanController.INSTANCE;
		if (!controller.isActive()) {
			return;
		}

		controller.processFinished();

		ScanSession session = controller.session();
		if (session == null) {
			return;
		}

		LootTracker.Mesh loot = controller.loot.mesh(session.originX(), session.originZ());
		int drawCount = collectVisible();
		if (drawCount == 0 && loot == null) {
			return;
		}

		// We use the camera position instead of the player as freecam mods might move the camera but not the player.
		// The offset is worked out in double precision before narrowing to float.
		Vec3 cameraPos = Minecraft.getInstance().gameRenderer.getMainCamera().position();
		Matrix4f transform = new Matrix4f(RenderSystem.getModelViewStack()).translate(
				(float) (SectionPos.sectionToBlockCoord(session.originX()) - cameraPos.x()),
				(float) -cameraPos.y(),
				(float) (SectionPos.sectionToBlockCoord(session.originZ()) - cameraPos.z())
		);
		GpuBufferSlice transformSlice = RenderSystem.getDynamicUniforms().writeTransform(transform, WHITE, NO_OFFSET, IDENTITY);

		int largestQuadDraw = loot == null ? 0 : loot.lines();
		if (session.quads()) {
			for (int i = 0; i < drawCount; i++) {
				largestQuadDraw = Math.max(largestQuadDraw, Math.min(draws[i * 2 + 1], MAX_QUADS_PER_DRAW));
			}
		}

		// Getting this can grow the buffer, which isn't possible during the render pass
		RenderSystem.AutoStorageIndexBuffer quadIndices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.LINES);
		GpuBuffer quadIndexBuffer = largestQuadDraw == 0 ? null : quadIndices.getBuffer(largestQuadDraw * LineBuffer.INDICES_PER_LINE);

		GpuTextureView colorTextureView = Minecraft.getInstance().getMainRenderTarget().getColorTextureView();
		GpuTextureView depthTextureView = Minecraft.getInstance().getMainRenderTarget().getDepthTextureView();

		try (RenderPass renderPass = RenderSystem.getDevice()
				.createCommandEncoder()
				.createRenderPass(() -> "xray", colorTextureView, OptionalInt.empty(), depthTextureView, OptionalDouble.empty())) {

			if (drawCount > 0 && !session.quads()) {
				renderPass.setPipeline(session.table().isTranslucent() ? TRANSLUCENT_EDGES_PIPELINE : EDGES_PIPELINE);
				RenderSystem.bindDefaultUniforms(renderPass);
				renderPass.setUniform("DynamicTransforms", transformSlice);
				drawOutlines(renderPass, drawCount, false);
			}

			if (quadIndexBuffer != null) {
				renderPass.setPipeline(LINES_PIPELINE);
				RenderSystem.bindDefaultUniforms(renderPass);
				// Outlines stay fully visible however far into the fog they are
				renderPass.setUniform("Fog", noFog());
				renderPass.setUniform("DynamicTransforms", transformSlice);
				renderPass.setIndexBuffer(quadIndexBuffer, quadIndices.type());

				if (session.quads()) {
					drawOutlines(renderPass, drawCount, true);
				}

				// Last, so loot shows over everything else
				if (loot != null) {
					renderPass.setVertexBuffer(0, loot.buffer());
					renderPass.drawIndexed(0, 0, loot.lines() * LineBuffer.INDICES_PER_LINE, 1);
				}
			}
		}
	}

	private static void drawOutlines(RenderPass renderPass, int drawCount, boolean quads) {
		OutlineArena.Page page = null;
		for (int i = 0; i < drawCount; i++) {
			if (drawPages[i] != page) {
				page = drawPages[i];
				renderPass.setVertexBuffer(0, page.buffer);
			}

			int start = draws[i * 2];
			int lines = draws[i * 2 + 1];
			if (!quads) {
				renderPass.draw(start * EdgeBuffer.VERTICES_PER_LINE, lines * EdgeBuffer.VERTICES_PER_LINE);
				continue;
			}

			for (int done = 0; done < lines; done += MAX_QUADS_PER_DRAW) {
				int count = Math.min(lines - done, MAX_QUADS_PER_DRAW);
				renderPass.drawIndexed((start + done) * LineBuffer.VERTICES_PER_LINE, 0, count * LineBuffer.INDICES_PER_LINE, 1);
			}
		}
	}

	/// Works out the draws needed for the outlines on screen
	private static int collectVisible() {
		if (OUTLINES.isEmpty()) {
			return 0;
		}

		if (outlinesUnsorted) {
			OUTLINES.sort(BUFFER_ORDER);
			outlinesUnsorted = false;
		}

		Frustum frustum = Minecraft.getInstance().gameRenderer.getGameRenderState().levelRenderState.cameraRenderState.cullFrustum;
		int count = 0;
		int end = -1;
		OutlineArena.Page page = null;

		for (Outline outline : OUTLINES) {
			if (!frustum.isVisible(outline.bounds)) {
				continue;
			}

			for (Part part : outline.parts) {
				// With only the one it's the same as what was just checked
				if (outline.parts.length > 1 && !frustum.isVisible(part.bounds)) {
					continue;
				}

				if (part.start == end && outline.slot.page() == page) {
					// Carry on with the previous draw when this follows straight on from it
					draws[count * 2 - 1] += part.lines;
				} else {
					if (count * 2 == draws.length) {
						draws = Arrays.copyOf(draws, draws.length * 2);
						drawPages = Arrays.copyOf(drawPages, drawPages.length * 2);
					}

					draws[count * 2] = part.start;
					draws[count * 2 + 1] = part.lines;
					drawPages[count] = outline.slot.page();
					count++;
				}

				end = part.start + part.lines;
				page = outline.slot.page();
			}
		}

		return count;
	}

	/// A fog uniform that never fogs anything
	private static GpuBufferSlice noFog() {
		if (noFogBuffer == null) {
			try (MemoryStack stack = MemoryStack.stackPush()) {
				Std140Builder builder = Std140Builder.onStack(stack, FogRenderer.FOG_UBO_SIZE).putVec4(0, 0, 0, 0);
				for (int i = 0; i < 6; i++) {
					builder.putFloat(Float.MAX_VALUE);
				}

				noFogBuffer = RenderSystem.getDevice().createBuffer(() -> "Xray no fog", GpuBuffer.USAGE_UNIFORM, builder.get());
			}
		}

		return noFogBuffer.slice(0, FogRenderer.FOG_UBO_SIZE);
	}

	/// Swaps a chunk's outlines for the ones from a finished scan
	static void replace(ScanController.TrackedChunk chunk, ChunkScanTask.Result result) {
		remove(chunk);

		if (result.mesh() == null) {
			return;
		}

		int blockX = SectionPos.sectionToBlockCoord(chunk.x);
		int blockZ = SectionPos.sectionToBlockCoord(chunk.z);
		OutlineArena.Slot slot = ARENA.upload(result.mesh());

		// Only as tall as the outlines inside them, so culling can skip whatever is off screen
		Part[] parts = new Part[result.slices().size()];
		for (int i = 0; i < parts.length; i++) {
			ChunkScanTask.Slice slice = result.slices().get(i);
			AABB bounds = new AABB(blockX, slice.minY(), blockZ, blockX + 16, slice.maxY(), blockZ + 16);
			parts[i] = new Part(slot.start() + slice.start(), slice.lines(), bounds);
		}

		chunk.outline = new Outline(slot, parts, parts[0].bounds.minmax(parts[parts.length - 1].bounds));
		OUTLINES.add(chunk.outline);
		outlinesUnsorted = true;
	}

	static void remove(ScanController.TrackedChunk chunk) {
		if (chunk.outline != null) {
			ARENA.release(chunk.outline.slot);
			OUTLINES.remove(chunk.outline);
			chunk.outline = null;
		}
	}

	/// Only when there aren't any outlines
	static void setFormat(boolean quads) {
		ARENA.setLineBytes(quads ? LineBuffer.LINE_BYTES : EdgeBuffer.LINE_BYTES);
	}

	static void clear() {
		OUTLINES.clear();
		Arrays.fill(drawPages, null);
		ARENA.close();
	}

	/// Lines the vertex buffers have room for
	public static int lineCapacity() {
		return ARENA.capacity();
	}

	/// Lines currently in the vertex buffers, whether they're on screen or not
	public static int lineCount() {
		return ARENA.usedLines();
	}

	/// Where a chunk's lines are in the shared vertex buffers
	///
	/// @param parts lowest first, following on from each other in the buffer
	record Outline(OutlineArena.Slot slot, Part[] parts, AABB bounds) {
	}

	/// @param start first line in the page
	private record Part(int start, int lines, AABB bounds) {
	}
}
