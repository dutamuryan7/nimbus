package com.nimbusmod.client.render;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.nimbusmod.client.compat.NimbusIrisCompat;
import com.nimbusmod.client.config.NimbusConfig;
import com.nimbusmod.client.config.NimbusConfigFile;
import com.nimbusmod.client.mixin.ClientLevelAccessor;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.CompletableFuture;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Nimbus clouds for 26.2. The coverage comes from Nimbus' own noise, a 256 x 256 cell pattern that
 * repeats across the sky. The mesh is that pattern cut into 16 x 16 cell tiles, each built once
 * (face shading and the vertical gradient baked into the vertex colours) and then only moved: the
 * cloud colour, the fade with distance and each tile's position are uniforms (shaders/core/cloud).
 * So walking, flying, dusk and night rebuild nothing; a tile is only rebuilt when the pattern, the
 * coverage (1% steps) or the cloud's shape settings change, a few tiles a frame.
 *
 * Replaces CloudRenderer.render (see CloudRendererMixin); draws into the same target vanilla's
 * clouds would use.
 */
public final class NimbusClouds {
	/** Size of the noise pattern in cells, like vanilla clouds.png (256 x 256). */
	private static final int PATTERN = 256;
	/** Cells along one side of a mesh tile. */
	private static final int TILE = 16;
	private static final int TILES = PATTERN / TILE;
	/** Time per frame, all layers together, for (re)building tile meshes; the rest wait for the next frame. */
	private static final long BUILD_BUDGET_NS = 2_000_000L;
	/** System.nanoTime() after which no more tiles are built this frame (set at the start of drawLayers). */
	private static long buildDeadline;
	/** Vanilla base speed: 0.03 blocks per tick. */
	private static final double BASE_SPEED = 0.03;
	/** GpuBuffer usage for a vertex buffer (as SkyRenderer). */
	private static final int VERTEX_USAGE = 32;
	/** Vanilla's CloudInfo block: vec4 colour, vec3 offset of cell (0, 0), vec3 cell size. */
	private static final int CLOUD_INFO_SIZE = new Std140SizeCalculator().putVec4().putVec3().putVec3().get();
	/** CloudFaces flags, as CloudRenderer. */
	private static final int FLAG_INSIDE_FACE = 16;
	private static final int FLAG_USE_TOP_COLOR = 32;

	private static final Layer[] LAYERS = new Layer[4];
	/** Blocks over which the inside-cloud fog thickens after entering a cloud. */
	private static final float FOG_RAMP = 3f;

	/** Inside-cloud fog 0..1 and its colour, set while drawing the clouds; read by the next frame's fog and screen layer. */
	private static float fogAmount;
	private static float[] fogRgb = {1f, 1f, 1f};
	private static long fogStamp;
	private static float fogShown;
	private static float[] fogShownRgb = fogRgb;

	/** Inside-cloud fog 0..1; 0 when the clouds haven't been drawn lately (clouds switched off, menus). */
	public static float inCloudFog() {
		return System.nanoTime() - fogStamp < 200_000_000L ? fogAmount : 0f;
	}

	public static float[] inCloudFogColor() {
		return fogRgb;
	}

	private NimbusClouds() {
	}

	/** @return false when vanilla clouds should be drawn instead (vanilla mode, or a shaderpack with that choice). */
	public static boolean render(int skyColor, CloudStatus status, Vec3 camera, long gameTime, float partialTicks) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return false;
		}
		NimbusConfigFile.reloadIfChanged();
		NimbusConfig config = NimbusConfigFile.active();
		boolean shaderPack = NimbusIrisCompat.isShaderPackInUse();
		// The clouds' own fog uses last frame's value, like vanilla fog (set up before the clouds are drawn).
		fogShown = inCloudFog();
		fogShownRgb = fogRgb;
		fogAmount = 0f;
		fogStamp = System.nanoTime();
		if (config.useVanillaClouds || shaderPack && config.shaderMode == NimbusConfig.ShaderMode.VANILLA) {
			return false;
		}
		// Camera sealed off from the sky (caves, mines): no cloud could be seen.
		if (level.getBrightness(LightLayer.SKY, BlockPos.containing(camera.x, camera.y, camera.z)) == 0) {
			return true;
		}
		Matrix4f view = new Matrix4f(RenderSystem.getModelViewMatrix());
		if (shaderPack && config.shaderMode == NimbusConfig.ShaderMode.NIMBUS) {
			// Drawn later, onto the finished image (renderOverlay) - the shaderpack would otherwise restyle them.
			Matrix4f projection = NimbusIrisCompat.levelProjection();
			if (projection != null) {
				pending = new Pending(skyColor, status, camera, gameTime, partialTicks, view, toReverseZ(projection));
				return true;
			}
		}
		if (!shaderPack) {
			// Distant Horizons' far terrain isn't in the depth buffer the clouds test against: put it there first.
			RenderTarget clouds = mc.levelRenderer.getCloudsTarget();
			com.nimbusmod.client.compat.NimbusDhDepth.mergeNative(clouds != null ? clouds : mc.getMainRenderTarget(),
					com.nimbusmod.client.compat.NimbusDhDepth.frame);
		}
		com.nimbusmod.client.compat.NimbusDhDepth.frame++;
		drawLayers(mc, level, config, skyColor, status, camera, gameTime, partialTicks, view, shaderPack, null);
		return true;
	}

	/** A frame's clouds waiting for the shaderpack overlay (see renderOverlay). */
	private record Pending(int skyColor, CloudStatus status, Vec3 camera, long gameTime, float partialTicks, Matrix4f view,
			Matrix4f projection) {
	}

	private static @Nullable Pending pending;

	/**
	 * Iris' gbufferProjection is forward depth, but what Iris leaves in the main depth buffer at AfterLevel is
	 * vanilla's reversed depth (sky = 0, nearer = greater). Same projection with near and
	 * far swapped, the way vanilla's Projection builds it; x/y (fov, any jitter) untouched.
	 */
	public static Matrix4f toReverseZ(Matrix4f forward) {
		// 26.1.2 has no reversed depth: the projection is used as it is.
		return new Matrix4f(forward);
	}

	private static @Nullable MappableRingBuffer overlayProjection;

	/**
	 * Blaze3D skips GL calls its state cache thinks are already done. Under a shaderpack, Distant Horizons 3.4
	 * changes depth/cull/blend state behind that cache, so e.g. the body depth pass wrote nothing and the outline
	 * shell showed over the whole cloud. Toggling each state through the cache ends with cache = real GL state.
	 */
	private static void syncGlState() {
		boolean mask = org.lwjgl.opengl.GL11.glGetBoolean(org.lwjgl.opengl.GL11.GL_DEPTH_WRITEMASK);
		com.mojang.blaze3d.opengl.GlStateManager._depthMask(!mask);
		com.mojang.blaze3d.opengl.GlStateManager._depthMask(mask);
		int func = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_DEPTH_FUNC);
		com.mojang.blaze3d.opengl.GlStateManager._depthFunc(func == org.lwjgl.opengl.GL11.GL_ALWAYS ? org.lwjgl.opengl.GL11.GL_NEVER : org.lwjgl.opengl.GL11.GL_ALWAYS);
		com.mojang.blaze3d.opengl.GlStateManager._depthFunc(func);
		if (org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_DEPTH_TEST)) {
			com.mojang.blaze3d.opengl.GlStateManager._disableDepthTest();
			com.mojang.blaze3d.opengl.GlStateManager._enableDepthTest();
		} else {
			com.mojang.blaze3d.opengl.GlStateManager._enableDepthTest();
			com.mojang.blaze3d.opengl.GlStateManager._disableDepthTest();
		}
		if (org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_CULL_FACE)) {
			com.mojang.blaze3d.opengl.GlStateManager._disableCull();
			com.mojang.blaze3d.opengl.GlStateManager._enableCull();
		} else {
			com.mojang.blaze3d.opengl.GlStateManager._enableCull();
			com.mojang.blaze3d.opengl.GlStateManager._disableCull();
		}
		if (org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_BLEND)) {
			com.mojang.blaze3d.opengl.GlStateManager._disableBlend();
			com.mojang.blaze3d.opengl.GlStateManager._enableBlend();
		} else {
			com.mojang.blaze3d.opengl.GlStateManager._enableBlend();
			com.mojang.blaze3d.opengl.GlStateManager._disableBlend();
		}
	}

	/**
	 * Shaderpack + Nimbus style: called right after the level is drawn (RenderLevelStageEvent.AfterLevel), when
	 * Iris has already written its final image to the main target but the scene depth is still in the main
	 * depth buffer (vanilla reversed depth; see toReverseZ). The clouds go on top with their own colours and
	 * outline, hidden behind terrain by that depth; the shaderpack's lighting and fog don't touch them.
	 */
	public static void renderOverlay() {
		Pending p = pending;
		pending = null;
		Minecraft mc = Minecraft.getInstance();
		if (p == null || mc.level == null) {
			return;
		}
		if (overlayProjection == null) {
			overlayProjection = new MappableRingBuffer(() -> "Nimbus overlay projection", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE,
					new Std140SizeCalculator().putMat4f().get());
		}
		GpuBuffer projection = overlayProjection.currentBuffer();
		try (GpuBuffer.MappedView view = RenderSystem.getDevice().createCommandEncoder().mapBuffer(projection, false, true)) {
			Std140Builder.intoBuffer(view.data()).putMat4f(p.projection());
		}
		syncGlState();
		// Distant Horizons' far terrain isn't in the main depth buffer under a shaderpack: put it there first.
		com.nimbusmod.client.compat.NimbusDhDepth.mergeInto(mc.getMainRenderTarget(), p.projection());
		drawLayers(mc, mc.level, NimbusConfigFile.active(), p.skyColor(), p.status(), p.camera(), p.gameTime(), p.partialTicks(), p.view(),
				false, projection);
		overlayProjection.rotate();
	}

	/**
	 * All enabled layers. shaderPack: through vanilla's cloud pipeline for the shaderpack (drawForShader);
	 * projection set: the overlay pass set with this projection; otherwise the normal passes.
	 * Layers are drawn in their own order (1 to 4), each writing depth: a nearer layer hides the ones behind it.
	 */
	private static void drawLayers(Minecraft mc, ClientLevel level, NimbusConfig config, int skyColor, CloudStatus status, Vec3 camera,
			long gameTime, float partialTicks, Matrix4f view, boolean shaderPack, @Nullable GpuBuffer projection) {
		buildDeadline = System.nanoTime() + BUILD_BUDGET_NS;
		nowTick = gameTime;
		NimbusPipelines.Passes pipelines = projection != null ? NimbusPipelines.OVERLAY : NimbusPipelines.LEVEL;
		boolean fancy = status == CloudStatus.FANCY;
		float rain = level.getRainLevel(partialTicks);
		Vec3 sky = new Vec3(ARGB.red(skyColor) / 255.0, ARGB.green(skyColor) / 255.0, ARGB.blue(skyColor) / 255.0);
		float[] body = cloudColor(config, sky, rain);
		// Dawn and dusk: towards vanilla's sunrise colour (its alpha = how strong the sunrise is right now).
		int sunrise = level.environmentAttributes().getValue(EnvironmentAttributes.SUNRISE_SUNSET_COLOR, camera);
		float warm = Mth.clamp(config.sunsetTint, 0f, 1f) * ARGB.alpha(sunrise) / 255f * (1f - rain);
		// Lightning: the clouds flash towards white for as long as the sky does.
		float flash = ((ClientLevelAccessor) level).nimbus$skyFlashTime() > 0 ? 0.6f : 0f;
		int[] sunriseRgb = {ARGB.red(sunrise), ARGB.green(sunrise), ARGB.blue(sunrise)};
		for (int i = 0; i < 3; i++) {
			body[i] = Mth.lerp(flash, Mth.lerp(warm, body[i], sunriseRgb[i] / 255f), 1f);
		}
		Vector3f sun = sunOrMoon(level, camera);
		Vector3f light = new Vector3f(sun).mul(0.5f * Mth.clamp(config.sunLight, 0f, 1f) * (1f - rain));
		// Sun Glow: white, towards the sunrise colour at dawn/dusk, dimmer by moonlight.
		Vector3f rim = new Vector3f(sun).mul(Mth.clamp(config.rimLight, 0f, 1f) * (1f - rain));
		float rimWarm = ARGB.alpha(sunrise) / 255f * (1f - rain);
		float rimBright = sun.y >= 0f ? 1f : 0.6f;
		Vector3f rimColor = new Vector3f(Mth.lerp(rimWarm, 1f, sunriseRgb[0] / 255f), Mth.lerp(rimWarm, 1f, sunriseRgb[1] / 255f),
				Mth.lerp(rimWarm, 1f, sunriseRgb[2] / 255f)).mul(rimBright);
		boolean outlineOn = fancy && config.outlineEnabled;
		// Sky blend: the sky colour as one float (r*65536 + g*256 + b; exact, under 2^24) - no free uniform slots left.
		float skyBlend = fancy ? Mth.clamp(config.skyBlend, 0f, 1f) : 0f;
		float skyPacked = level.environmentAttributes().getValue(EnvironmentAttributes.SKY_COLOR, camera) & 0xFFFFFF;
		// Glow: strength above 1 is split over up to 3 additive passes.
		int glowPasses = config.outlineGlow ? Mth.clamp(Mth.ceil(config.outlineStrength), 1, 3) : 0;
		Frustum frustum = viewFrustum(mc, view);
		double cloudTicks = com.nimbusmod.client.NimbusPreview.cloudTicks(gameTime, partialTicks);
		int previewSpeed = com.nimbusmod.client.NimbusPreview.active ? Math.max(1, com.nimbusmod.client.NimbusPreview.speed) : 1;
		morphStepTicks = config.cloudChange > 0f ? Math.max(1L, Math.round(MORPH_TICKS / MORPH_STEPS / config.cloudChange / previewSpeed)) : 1L;
		NimbusConfig.Layer first = config.layers[0];
		for (int i = 0; i < config.layers.length; i++) {
			NimbusConfig.Layer settings = config.layers[i];
			if (!settings.enabled) {
				if (LAYERS[i] != null) {
					LAYERS[i].freeTiles();
				}
				continue;
			}
			if (LAYERS[i] == null) {
				LAYERS[i] = new Layer();
			}
			Layer layer = LAYERS[i];
			boolean follows = i > 0;
			float baseCoverage = follows && settings.followCoverage ? first.coverage : settings.coverage;
			int scale = follows && settings.followScale ? first.scale : settings.scale;
			int seed = follows && settings.followSeed ? first.seed : settings.seed;
			int size = follows && settings.followCellSize ? first.cellSize : settings.cellSize;
			float thickness = follows && settings.followThickness ? first.thickness : settings.thickness;
			float coverage = Mth.clamp(baseCoverage + rain * config.rainDensityBoost, 0f, 1f);
			// Each layer its own speed and direction when the spreads are used (parallax between decks).
			double distance = cloudTicks * BASE_SPEED * config.speed * NimbusConfig.SPEED_UNIT * (1.0 + i * config.layerSpeedSpread);
			double angle = Math.toRadians(config.windDirectionDegrees + i * config.layerDirectionSpread);
			// Where the camera is in the layer's pattern, in cells.
			double px = (camera.x + distance * Math.cos(angle)) / size;
			double pz = (camera.z + distance * Math.sin(angle)) / size;
			float ty = (float) (settings.height - camera.y);
			float[] layerBody = {body[0], body[1], body[2], body[3] * settings.opacity};
			Vector4f bodyColor = new Vector4f(layerBody);
			Vector4f outlineColor = outlineColor(config, sky, layerBody, glowPasses);
			if (shaderPack) {
				int anchorX = Mth.floor(px);
				int anchorZ = Mth.floor(pz);
				if (!layer.refreshPattern(scale, seed, coverage, morphPhase(config, cloudTicks, i))) {
					continue;
				}
				float h = fancy ? Math.max(thickness, 0.01f) : 1f;
				CameraSide side = ty + h < 0f ? CameraSide.ABOVE : ty > 0f ? CameraSide.BELOW : CameraSide.INSIDE;
				addFog(layer, px, pz, size, -ty, h, layerBody);
				layer.buildFaces(anchorX, anchorZ, config.renderDistance, fancy, side);
				drawForShader(mc, layer, layerBody, (float) ((anchorX - px) * size), ty, (float) ((anchorZ - pz) * size), size, h, fancy);
				continue;
			}
			// Flat Shading: every face the same brightness.
			boolean flat = config.flatShading;
			Style style = new Style(size, fancy ? thickness : 0f, config.verticalShade, flat ? 1f : config.shadeTop, flat ? 1f : config.shadeBottom,
					flat ? 1f : config.shadeSide, outlineOn, config.outlineWidth);
			if (!layer.prepare(scale, seed, coverage, style, morphPhase(config, cloudTicks, i))) {
				continue;
			}
			addFog(layer, px, pz, size, -ty, layer.top(Mth.floor(px), Mth.floor(pz), style), layerBody);
			float reach = config.renderDistance * size;
			float grow = outlineOn ? Math.max(0.01f, config.outlineWidth) : 0f;
			float width = TILE * size;
			// Camera inside a cloud: the outline shell's wall is right in front of it and would cover the screen.
			boolean showOutline = outlineOn && !(config.outlineHideInside && layer.filled(Mth.floor(px), Mth.floor(pz))
					&& -ty >= 0f && -ty <= layer.top(Mth.floor(px), Mth.floor(pz), style));
			// TextureMat for cloud.vsh (layout there); the outline gets no light and no rim.
			float[] fogColor = fogShownRgb;
			Matrix4f outlineParams = new Matrix4f().m00(reach).m01(fogShown).m11(0f).m22(0f).m13(fogColor[0]).m23(fogColor[1]).m33(fogColor[2]);
			Matrix4f bodyParams = new Matrix4f(outlineParams).m02(skyBlend).m03(skyPacked).m10(light.x).m11(light.y).m12(light.z).m20(rim.x).m21(rim.y).m22(rim.z)
					.m30(rimColor.x).m31(rimColor.y).m32(rimColor.z);
			List<Tile> visible = new ArrayList<>();
			List<GpuBufferSlice> bodyAt = new ArrayList<>();
			List<GpuBufferSlice> outlineAt = new ArrayList<>();
			// Tiles in reach and in view, nearest first: the per-frame build budget goes to the ones overhead.
			List<float[]> inView = new ArrayList<>();
			for (int tz = 0; tz < TILES; tz++) {
				for (int tx = 0; tx < TILES; tx++) {
					float ox = tileOffset(tx, px, size);
					float oz = tileOffset(tz, pz, size);
					float nearX = Mth.clamp(0f, ox, ox + width);
					float nearZ = Mth.clamp(0f, oz, oz + width);
					float near = nearX * nearX + nearZ * nearZ;
					if (near >= reach * reach) {
						layer.free(tx, tz);
						continue;
					}
					if (frustum.isVisible(new AABB(ox - grow, ty - grow, oz - grow, ox + width + grow, ty + style.height() + grow,
							oz + width + grow))) {
						inView.add(new float[] {near, tx, tz, ox, oz});
					}
				}
			}
			inView.sort((a, b) -> Float.compare(a[0], b[0]));
			for (float[] t : inView) {
				Tile tile = layer.tile((int) t[1], (int) t[2]);
				if (tile.body == null && tile.outline == null) {
					continue;
				}
				Vector3f offset = new Vector3f(t[3], ty, t[4]);
				visible.add(tile);
				bodyAt.add(RenderSystem.getDynamicUniforms().writeTransform(view, bodyColor, offset, bodyParams));
				if (showOutline) {
					outlineAt.add(RenderSystem.getDynamicUniforms().writeTransform(view, outlineColor, offset, outlineParams));
				}
			}
			if (!visible.isEmpty()) {
				draw(mc, visible, bodyAt, outlineAt, fancy, glowPasses, pipelines, projection);
			}
		}
	}

	/**
	 * Where the light comes from, its length = how strong (1 = full sun): the sun while it is up and a
	 * little after it sets (clouds are high), then the moon, weaker. Same rotation as SkyRenderer.
	 */
	private static Vector3f sunOrMoon(ClientLevel level, Vec3 camera) {
		float angle = level.environmentAttributes().getValue(EnvironmentAttributes.SUN_ANGLE, camera) * Mth.DEG_TO_RAD;
		Vector3f sun = new Vector3f(0f, 1f, 0f).rotateX(angle).rotateY(-Mth.HALF_PI);
		float day = smooth(-0.15f, 0f, sun.y);
		float night = 0.4f * (1f - smooth(-0.3f, -0.15f, sun.y));
		return sun.mul(day - night);
	}

	/**
	 * Camera inside this layer's cloud: fog that thickens over the first FOG_RAMP blocks in (from the
	 * top, bottom or an open side), coloured like the cloud. y = camera height above the layer's base.
	 */
	private static void addFog(Layer layer, double px, double pz, int size, float y, float top, float[] color) {
		int cx = Mth.floor(px);
		int cz = Mth.floor(pz);
		if (top <= 0f || y < 0f || y > top || !layer.filled(cx, cz)) {
			return;
		}
		float fx = (float) (px - cx) * size;
		float fz = (float) (pz - cz) * size;
		float depth = Math.min(y, top - y);
		if (!layer.filled(cx - 1, cz)) depth = Math.min(depth, fx);
		if (!layer.filled(cx + 1, cz)) depth = Math.min(depth, size - fx);
		if (!layer.filled(cx, cz - 1)) depth = Math.min(depth, fz);
		if (!layer.filled(cx, cz + 1)) depth = Math.min(depth, size - fz);
		float amount = smooth(0f, Math.min(FOG_RAMP, Math.min(top, size) / 2f), depth);
		if (amount > fogAmount) {
			fogAmount = amount;
			fogRgb = new float[] {color[0], color[1], color[2]};
		}
	}

	private static float smooth(float from, float to, float x) {
		float t = Mth.clamp((x - from) / (to - from), 0f, 1f);
		return t * t * (3f - 2f * t);
	}

	/**
	 * Camera-relative position (blocks) of a tile's low edge along one axis: of all the repeats of the
	 * pattern, the one nearest the camera. camera = the camera's place in the pattern, in cells.
	 * The range is capped (NimbusConfig) so that no second repeat of a tile can be in reach.
	 */
	private static float tileOffset(int tile, double camera, int size) {
		double centre = tile * TILE + TILE / 2.0 - camera;
		centre -= PATTERN * Math.rint(centre / PATTERN);
		return (float) ((centre - TILE / 2.0) * size);
	}

	/**
	 * A frustum in camera-relative coordinates, from the current view rotation and a perspective a
	 * little wider than the player's FOV (FOV effects, sprinting) so nothing at the edges pops.
	 */
	private static Frustum viewFrustum(Minecraft mc, Matrix4f view) {
		float fov = (float) Math.toRadians(Math.min(170.0, mc.options.fov().get() * 1.35));
		float aspect = (float) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight());
		Matrix4f projection = new Matrix4f().perspective(fov, aspect, 0.05F, 100000.0F);
		Frustum frustum = new Frustum(view, projection);
		frustum.prepare(0.0, 0.0, 0.0);
		return frustum;
	}

	/** Where the camera is relative to a layer's slab (picks top/bottom faces in the shaderpack path). */
	private enum CameraSide {
		ABOVE,
		INSIDE,
		BELOW
	}

	/**
	 * Shaderpack path: one layer drawn with vanilla's cloud pipeline and its CloudInfo/CloudFaces inputs,
	 * which Iris hands to the shaderpack's gbuffers_clouds. Shape, coverage, height, thickness, movement
	 * and colour carry over; outline, glow and Nimbus' own shading don't - the shaderpack shades.
	 */
	private static void drawForShader(Minecraft mc, Layer layer, float[] body, float tx, float ty, float tz, float size, float height,
			boolean fancy) {
		GpuBuffer faces = layer.faces;
		if (faces == null || layer.faceQuads == 0) {
			return;
		}
		if (layer.cloudInfo == null) {
			layer.cloudInfo = new MappableRingBuffer(() -> "Nimbus cloud info", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE,
					CLOUD_INFO_SIZE);
		}
		GpuBuffer info = layer.cloudInfo.currentBuffer();
		try (GpuBuffer.MappedView view = RenderSystem.getDevice().createCommandEncoder().mapBuffer(info, false, true)) {
			Std140Builder.intoBuffer(view.data())
					.putVec4(body[0], body[1], body[2], body[3])
					.putVec3(tx, ty, tz)
					.putVec3(size, height, size);
		}
		GpuBufferSlice transforms = RenderSystem.getDynamicUniforms()
				.writeTransform(RenderSystem.getModelViewMatrix(), new org.joml.Vector4f(1f, 1f, 1f, 1f), new org.joml.Vector3f(), new Matrix4f());
		RenderTarget main = mc.getMainRenderTarget();
		RenderTarget clouds = mc.levelRenderer.getCloudsTarget();
		GpuTextureView color = clouds != null ? clouds.getColorTextureView() : main.getColorTextureView();
		GpuTextureView depth = clouds != null ? clouds.getDepthTextureView() : main.getDepthTextureView();
		RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS);
		GpuBuffer indexBuffer = indices.getBuffer(6 * layer.faceQuads);
		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
				.createRenderPass(() -> "Nimbus clouds (shaderpack)", color, java.util.OptionalInt.empty(), depth, OptionalDouble.empty())) {
			pass.setPipeline(fancy ? RenderPipelines.CLOUDS : RenderPipelines.FLAT_CLOUDS);
			RenderSystem.bindDefaultUniforms(pass);
			pass.setUniform("DynamicTransforms", transforms);
			pass.setIndexBuffer(indexBuffer, indices.type());
			pass.setUniform("CloudInfo", info);
			pass.setUniform("CloudFaces", faces);
			pass.drawIndexed(0, 0, 6 * layer.faceQuads, 1);
		}
		layer.cloudInfo.rotate();
	}

	/**
	 * Body (depth, then colour), then the outline shell (depth, then one or more colour passes).
	 * bodyAt / outlineAt: each tile's uniforms (position, colour, fade); outlineAt empty = no outline.
	 */
	private static void draw(Minecraft mc, List<Tile> tiles, List<GpuBufferSlice> bodyAt, List<GpuBufferSlice> outlineAt, boolean fancy,
			int glowPasses, NimbusPipelines.Passes passes, @Nullable GpuBuffer projection) {
		RenderTarget main = mc.getMainRenderTarget();
		// The overlay draws after the level's frame graph is done: only the main target is still valid then.
		RenderTarget clouds = projection == null ? mc.levelRenderer.getCloudsTarget() : null;
		GpuTextureView color = clouds != null ? clouds.getColorTextureView() : main.getColorTextureView();
		GpuTextureView depth = clouds != null ? clouds.getDepthTextureView() : main.getDepthTextureView();
		RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS);
		int maxQuads = 0;
		for (Tile tile : tiles) {
			maxQuads = Math.max(maxQuads, Math.max(tile.bodyQuads, tile.outlineQuads));
		}
		if (maxQuads == 0) {
			return;
		}
		GpuBuffer indexBuffer = indices.getBuffer(6 * maxQuads);
		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
				.createRenderPass(() -> "Nimbus clouds", color, java.util.OptionalInt.empty(), depth, OptionalDouble.empty())) {
			if (fancy) {
				// Body depth, outline, then body colour: the outline goes onto what was there before this layer
				// (sky, nearer layers), not onto its own clouds behind it, so it is equally bright everywhere;
				// the body depth still hides the shell walls behind the clouds, and no body colours over a line.
				drawTiles(pass, passes.bodyDepth(), tiles, false, bodyAt, projection, indexBuffer, indices);
				drawOutline(pass, passes, tiles, outlineAt, glowPasses, projection, indexBuffer, indices);
				drawTiles(pass, passes.body(), tiles, false, bodyAt, projection, indexBuffer, indices);
			} else {
				drawTiles(pass, passes.flat(), tiles, false, bodyAt, projection, indexBuffer, indices);
				drawOutline(pass, passes, tiles, outlineAt, glowPasses, projection, indexBuffer, indices);
			}
		}
	}

	private static void drawOutline(RenderPass pass, NimbusPipelines.Passes passes, List<Tile> tiles, List<GpuBufferSlice> outlineAt, int glowPasses,
			@Nullable GpuBuffer projection, GpuBuffer indexBuffer, RenderSystem.AutoStorageIndexBuffer indices) {
		if (outlineAt.isEmpty()) return;
		// Depth first (also from the inside), so where two shell walls overlap only the front one
		// is coloured - without it a translucent or glowing line thickens at the corners.
		drawTiles(pass, passes.outlineDepth(), tiles, true, outlineAt, projection, indexBuffer, indices);
		if (glowPasses > 0) {
			for (int i = 0; i < glowPasses; i++) {
				drawTiles(pass, passes.outlineGlow(), tiles, true, outlineAt, projection, indexBuffer, indices);
			}
		} else {
			drawTiles(pass, passes.outline(), tiles, true, outlineAt, projection, indexBuffer, indices);
		}
	}

	private static void drawTiles(RenderPass pass, RenderPipeline pipeline, List<Tile> tiles, boolean outline, List<GpuBufferSlice> at,
			@Nullable GpuBuffer projection, GpuBuffer indexBuffer, RenderSystem.AutoStorageIndexBuffer indices) {
		pass.setPipeline(pipeline);
		RenderSystem.bindDefaultUniforms(pass);
		if (projection != null) {
			pass.setUniform("Projection", projection);
		}
		pass.setIndexBuffer(indexBuffer, indices.type());
		for (int i = 0; i < tiles.size(); i++) {
			Tile tile = tiles.get(i);
			GpuBuffer buffer = outline ? tile.outline : tile.body;
			int quads = outline ? tile.outlineQuads : tile.bodyQuads;
			if (buffer == null || quads == 0) {
				continue;
			}
			pass.setUniform("DynamicTransforms", at.get(i));
			pass.setVertexBuffer(0, buffer);
			pass.drawIndexed(0, 0, 6 * quads, 1);
		}
	}

	/**
	 * Body colour 0..1 (r, g, b, a). Starts from vanilla's cloud colour (day/night/rain already in
	 * it), pulled towards white by skyTintStrength, times the tint, then lifted at night and greyed in rain.
	 */
	private static float[] cloudColor(NimbusConfig config, Vec3 sky, float rain) {
		float[] tint = config.tintRgb();
		float s = Mth.clamp(config.skyTintStrength, 0f, 1f);
		float r = Mth.lerp(s, 1f, (float) sky.x) * tint[0];
		float g = Mth.lerp(s, 1f, (float) sky.y) * tint[1];
		float b = Mth.lerp(s, 1f, (float) sky.z) * tint[2];
		float dark = 1f - Math.max(r, Math.max(g, b));
		float lift = Mth.clamp(config.nightBrightness, 0f, 1f) * dark;
		r = Mth.lerp(lift, r, tint[0]);
		g = Mth.lerp(lift, g, tint[1]);
		b = Mth.lerp(lift, b, tint[2]);
		float grey = 0.299f * r + 0.587f * g + 0.114f * b;
		float desat = Mth.clamp(config.rainDesaturation, 0f, 1f) * rain;
		r = Mth.lerp(desat, r, grey);
		g = Mth.lerp(desat, g, grey);
		b = Mth.lerp(desat, b, grey);
		return new float[] {Mth.clamp(r, 0f, 1f), Mth.clamp(g, 0f, 1f), Mth.clamp(b, 0f, 1f), Mth.clamp(config.alpha, 0f, 1f)};
	}

	/**
	 * Outline colour: the chosen colour, optionally darkening with the sky, then mixed into the body
	 * colour by its strength (1 = full outline colour, 0 = same as the body). In glow mode it's what
	 * each pass adds onto the sky, so strength (up to 3) scales its brightness instead.
	 * The line fades with its body, so thin clouds don't keep a hard line.
	 */
	private static Vector4f outlineColor(NimbusConfig config, Vec3 sky, float[] body, int glowPasses) {
		float[] rgb = config.outlineRgb();
		float s = config.outlineFollowSky ? Mth.clamp(config.skyTintStrength, 0f, 1f) : 0f;
		float r = rgb[0] * Mth.lerp(s, 1f, (float) sky.x);
		float g = rgb[1] * Mth.lerp(s, 1f, (float) sky.y);
		float b = rgb[2] * Mth.lerp(s, 1f, (float) sky.z);
		float alpha = Math.min(1f, body[3] / 0.8f);
		if (glowPasses > 0) {
			float m = Math.max(0f, config.outlineStrength) / glowPasses;
			return new Vector4f(Math.min(1f, r * m), Math.min(1f, g * m), Math.min(1f, b * m), alpha);
		}
		float k = Mth.clamp(config.outlineStrength, 0f, 1f);
		return new Vector4f(Mth.lerp(k, body[0], r), Mth.lerp(k, body[1], g), Mth.lerp(k, body[2], b), alpha);
	}

	/** Everything that shapes a tile's mesh; a record, so it compares for rebuilds. */
	private record Style(int size, float thickness, float verticalShade, float shadeTop, float shadeBottom, float shadeSide,
			boolean outline, float outlineWidth) {
		/** The tallest a cell can be (see Layer#top). */
		float height() {
			return this.thickness;
		}
	}

	/** Cloud Change: steps per full change of pattern (each step flips a few cells, animated). */
	private static final int MORPH_STEPS = 100;
	/** Ticks for one full change at Cloud Change 1 (one Minecraft day). */
	private static final double MORPH_TICKS = 24000.0;
	/** Base noise fields of the Cloud Change chain, shared by the worker threads; a few per layer. */
	private static final java.util.Map<List<Integer>, float[]> MORPH_BASES = java.util.Collections.synchronizedMap(
			new java.util.LinkedHashMap<>(16, 0.75f, true) {
				@Override
				protected boolean removeEldestEntry(java.util.Map.Entry<List<Integer>, float[]> eldest) {
					return this.size() > 16;
				}
			});

	/**
	 * Where this layer is in its Cloud Change chain (whole number = pattern k, fraction = on the way to k+1),
	 * or -1 when Cloud Change is off. Runs on cloud time, so Preview's Speed speeds it up; layers are offset
	 * so they don't change in step.
	 */
	private static double morphPhase(NimbusConfig config, double cloudTicks, int layer) {
		if (config.cloudChange <= 0f) return -1;
		return cloudTicks * config.cloudChange / MORPH_TICKS + layer * 0.37;
	}

	/**
	 * The noise field at a Cloud Change step: pattern k turning into pattern k+1. Mixed with cos/sin so the
	 * in-between keeps the same contrast (a plain average would flatten it). Filling by share afterwards keeps
	 * the covered part of the sky exactly at Coverage, so clouds only move around: some grow, some shrink,
	 * new ones form in empty sky.
	 */
	private static float[] morphField(int scale, int seed, long step) {
		if (step < 0) return NimbusCloudNoise.generateField(PATTERN, PATTERN, scale, seed);
		long k = Math.floorDiv(step, MORPH_STEPS);
		double t = Math.floorMod(step, MORPH_STEPS) / (double) MORPH_STEPS;
		float[] a = morphBase(scale, seed, k);
		float[] b = morphBase(scale, seed, k + 1);
		float ca = (float) Math.cos(t * Math.PI / 2), cb = (float) Math.sin(t * Math.PI / 2);
		float[] f = new float[a.length];
		for (int i = 0; i < f.length; i++) f[i] = a[i] * ca + b[i] * cb;
		return f;
	}

	/** Pattern k of the chain: k = 0 is the seed's own pattern, the rest are derived from it. */
	private static float[] morphBase(int scale, int seed, long k) {
		int variant = k == 0 ? seed : (int) (seed * 31L + k * 0x9E3779B1L ^ (k >>> 32));
		List<Integer> key = List.of(scale, variant);
		float[] f = MORPH_BASES.get(key);
		if (f == null) {
			f = NimbusCloudNoise.generateField(PATTERN, PATTERN, scale, variant);
			MORPH_BASES.put(key, f);
		}
		return f;
	}

	/** Cell grow/shrink animation length in ticks (cloud.vsh ANIM_TICKS must match). */
	private static final int ANIM_TICKS = 10;
	/** Game tick of the frame being drawn (cell animation clock). */
	private static long nowTick;
	/** Game ticks one Cloud Change step lasts: the cells a step changes start at random points across it. */
	private static long morphStepTicks = 1L;

	/** A cell that is growing (mode 1) or shrinking (mode 2): its own box, scaled around its centre in cloud.vsh. */
	private record Anim(int mode, float stamp, float cx, float cy, float cz) {
	}

	/** A 16 x 16 cell piece of a layer's pattern: its own body and outline buffers. */
	private static final class Tile {
		/** The layer's generation this mesh was built for. */
		int generation = -1;
		@Nullable GpuBuffer body;
		int bodyQuads;
		@Nullable GpuBuffer outline;
		int outlineQuads;
		/** Game tick when this tile's last cell animation ends (rebuild then, so the cell merges); 0 = none. */
		long animEnd;
		/** A Cloud Change cell in or next to this tile switched: rebuild. */
		boolean dirty;

		void close() {
			if (this.body != null) {
				this.body.close();
				this.body = null;
			}
			if (this.outline != null) {
				this.outline.close();
				this.outline = null;
			}
			this.bodyQuads = 0;
			this.outlineQuads = 0;
		}
	}

	/** One cloud layer: its noise field, the occupancy at the current coverage, and its mesh tiles. */
	private static final class Layer {
		private float[] field;
		private float[] sortedField;
		private int fieldScale = -1;
		private int fieldSeed;
		private boolean[] filled;
		/** Game tick a cell last appeared or disappeared (only coverage steps of the same pattern count). */
		private final long[] changed = new long[PATTERN * PATTERN];
		/** Where Cloud Change is taking the cells; the pending ones switch at switchAt (see applyDue). */
		private boolean[] target;
		private final long[] switchAt = new long[PATTERN * PATTERN];
		private final it.unimi.dsi.fastutil.ints.IntArrayList pending = new it.unimi.dsi.fastutil.ints.IntArrayList();
		/** Noise value above which a cell is filled at the current coverage. */
		private float cutoff;
		private int filledCoverage = -1;
		/** Tiles in reach of the camera; null = not built (or freed when it left the range). */
		private final Tile[] tiles = new Tile[TILES * TILES];
		/** Goes up whenever the pattern or the style changes: tiles built for an older one are out of date. */
		private int generation;
		private @Nullable Style style;
		/** Noise field being made off the render thread: {field, sorted}. */
		private @Nullable CompletableFuture<float[][]> pendingField;
		private int pendingScale;
		private int pendingSeed;
		private long pendingStep;
		/** Cloud Change step of the current field (-1 = off: the seed's own pattern). */
		private long fieldStep = -1;
		/** The next occupancy is a new sky (no cell animation). */
		private boolean jump = true;
		/** The next occupancy comes from a Cloud Change step: its cells start spread out, not all at once. */
		private boolean stepChange;
		/** Shaderpack path (see buildFaces). */
		private @Nullable GpuBuffer faces;
		private int faceQuads;
		private Object faceKey;
		private @Nullable MappableRingBuffer cloudInfo;

		/** @return false while the layer's first noise field is still being made (nothing to draw yet). */
		boolean prepare(int scale, int seed, float coverage, Style style, double phase) {
			if (!this.refreshPattern(scale, seed, coverage, phase)) {
				return false;
			}
			if (!style.equals(this.style)) {
				this.style = style;
				this.generation++;
			}
			return true;
		}

		/**
		 * Noise field for this scale/seed (and Cloud Change step), and which cells are filled at this coverage.
		 * The field (65k cells x 4 octaves + a sort) is made on a worker thread: on the render thread it was a
		 * long frame on world join. Until a new one is ready the old one stays; false = none yet.
		 */
		boolean refreshPattern(int scale, int seed, float coverage, double phase) {
			long step = phase < 0 ? -1L : (long) Math.floor(phase * MORPH_STEPS);
			if (this.field == null || this.fieldScale != scale || this.fieldSeed != seed || this.fieldStep != step) {
				if (this.pendingField == null || this.pendingScale != scale || this.pendingSeed != seed || this.pendingStep != step) {
					this.pendingScale = scale;
					this.pendingSeed = seed;
					this.pendingStep = step;
					this.pendingField = CompletableFuture.supplyAsync(() -> {
						float[] f = morphField(scale, seed, step);
						float[] sorted = NimbusCloudNoise.sorted(f);
						// Warm up the coverage pass here, so its first run on the render thread isn't cold (join hitch).
						for (int w = 0; w < 20; w++) NimbusCloudNoise.occupancyByShare(f, sorted, w / 20f);
						return new float[][] {f, sorted};
					});
				}
				if (this.pendingField.isDone()) {
					float[][] made = this.pendingField.join();
					this.pendingField = null;
					// A new scale/seed is a different sky: it just appears. A Cloud Change step animates.
					this.jump = this.field == null || this.fieldScale != scale || this.fieldSeed != seed;
					this.stepChange = !this.jump;
					this.field = made[0];
					this.sortedField = made[1];
					this.fieldScale = scale;
					this.fieldSeed = seed;
					this.fieldStep = step;
					this.filledCoverage = -1;
				} else if (this.field == null) {
					return false;
				}
			}
			// Coverage rounded to 1%: slowly rising rain doesn't rebuild the mesh every frame.
			int quantized = Math.round(coverage * 100f);
			if (quantized != this.filledCoverage) {
				boolean[] next = NimbusCloudNoise.occupancyByShare(this.field, this.sortedField, quantized / 100f);
				this.target = next;
				this.pending.clear();
				if (this.jump || this.filled == null) {
					// A new pattern just appears.
					this.filled = next.clone();
					java.util.Arrays.fill(this.changed, Long.MIN_VALUE / 2);
					this.generation++;
				} else if (this.stepChange) {
					// Cloud Change: the sky keeps its shape and each changed cell switches at its own moment across
					// the step (applyDue), so only its own tile is rebuilt and the switch and its animation line up.
					for (int i = 0; i < next.length; i++) {
						if (this.filled[i] != next[i]) {
							this.switchAt[i] = nowTick + Math.floorMod(mix(i, this.fieldStep), morphStepTicks);
							this.pending.add(i);
						}
					}
				} else {
					// Same pattern, new coverage (rain): cells that flipped animate in or out right away.
					for (int i = 0; i < next.length; i++) {
						if (this.filled[i] != next[i]) this.changed[i] = nowTick;
					}
					this.filled = next.clone();
					this.generation++;
				}
				this.jump = false;
				this.stepChange = false;
				this.cutoff = NimbusCloudNoise.cutoff(this.sortedField, quantized / 100f);
				this.filledCoverage = quantized;
				this.faceKey = null;
			}
			this.applyDue();
			return true;
		}

		/** Cloud Change cells whose moment has come switch now; their tile and the tiles touching them rebuild. */
		private void applyDue() {
			boolean any = false;
			for (int k = this.pending.size() - 1; k >= 0; k--) {
				int i = this.pending.getInt(k);
				if (this.switchAt[i] > nowTick) continue;
				this.filled[i] = this.target[i];
				this.changed[i] = nowTick;
				int x = i % PATTERN, z = i / PATTERN;
				// A neighbour's walls and outline depend on this cell too.
				for (int dz = -1; dz <= 1; dz++) {
					for (int dx = -1; dx <= 1; dx++) {
						Tile t = this.tiles[Math.floorMod(x + dx, PATTERN) / TILE + Math.floorMod(z + dz, PATTERN) / TILE * TILES];
						if (t != null) t.dirty = true;
					}
				}
				this.pending.set(k, this.pending.getInt(this.pending.size() - 1));
				this.pending.removeInt(this.pending.size() - 1);
				any = true;
			}
			if (any) this.faceKey = null;
		}

		/**
		 * The tile's mesh. A missing or out-of-date one is (re)built while this frame's budget lasts, otherwise
		 * next frame - so entering a world or flying far spreads the work instead of one long frame.
		 */
		Tile tile(int tx, int tz) {
			int index = tx + tz * TILES;
			Tile tile = this.tiles[index];
			if (tile == null) {
				tile = this.tiles[index] = new Tile();
			}
			boolean animDone = tile.animEnd != 0 && nowTick >= tile.animEnd;
			if ((tile.generation == this.generation && !animDone && !tile.dirty) || System.nanoTime() > buildDeadline) {
				return tile;
			}
			tile.close();
			tile.animEnd = 0;
			tile.dirty = false;
			tile.generation = this.generation;
			Style st = this.style;
			try (ByteBufferBuilder bytes = new ByteBufferBuilder(64 * 1024)) {
				BufferBuilder body = new BufferBuilder(bytes, com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL);
				this.buildBody(body, st, tx * TILE, tz * TILE, tile);
				try (MeshData mesh = body.build()) {
					if (mesh != null) {
						tile.body = RenderSystem.getDevice().createBuffer(() -> "Nimbus cloud tile", VERTEX_USAGE, mesh.vertexBuffer());
						tile.bodyQuads = mesh.drawState().vertexCount() / 4;
					}
				}
				if (st.outline()) {
					BufferBuilder shell = new BufferBuilder(bytes, com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL);
					this.buildOutline(shell, st, tx * TILE, tz * TILE);
					try (MeshData mesh = shell.build()) {
						if (mesh != null) {
							tile.outline = RenderSystem.getDevice().createBuffer(() -> "Nimbus cloud outline", VERTEX_USAGE, mesh.vertexBuffer());
							tile.outlineQuads = mesh.drawState().vertexCount() / 4;
						}
					}
				}
			}
			return tile;
		}

		/** Cheap per-cell, per-step hash, so each step picks other cells to go first. */
		private static long mix(int cell, long step) {
			long h = cell * 0x9E3779B97F4A7C15L + step * 0xC2B2AE3D27D4EB4FL;
			h ^= h >>> 31;
			h *= 0xBF58476D1CE4E5B9L;
			return h ^ (h >>> 29);
		}

		/** Height of a filled cell: every cell is as tall as the layer is thick. */
		float top(int cellX, int cellZ, Style st) {
			return st.thickness();
		}

		/** Growing or shrinking right now (drawn as its own box, see Anim). */
		private boolean animating(int cellX, int cellZ) {
			return nowTick - this.changed[Math.floorMod(cellX, PATTERN) + Math.floorMod(cellZ, PATTERN) * PATTERN] < ANIM_TICKS;
		}

		/** The cell's animation, or null when it is settled. */
		private @Nullable Anim anim(int cellX, int cellZ, float x0, float z0, Style st) {
			if (!this.animating(cellX, cellZ)) return null;
			long at = this.changed[Math.floorMod(cellX, PATTERN) + Math.floorMod(cellZ, PATTERN) * PATTERN];
			float s = st.size();
			return new Anim(this.filled(cellX, cellZ) ? 1 : 2, (at % 24000L) / 24000f, x0 + s / 2f, this.top(cellX, cellZ, st) / 2f, z0 + s / 2f);
		}

		/** Filled and settled: an animating cell doesn't hide its neighbours' walls (no gap while it is small). */
		private boolean solid(int cellX, int cellZ) {
			return this.filled(cellX, cellZ) && !this.animating(cellX, cellZ);
		}

		/** Where a wall towards this neighbour starts: 0 if it is empty, its top if it is lower, -1 = no wall. */
		private float wallBase(int cellX, int cellZ, Style st, float myTop) {
			if (!this.solid(cellX, cellZ)) {
				return 0f;
			}
			float top = this.top(cellX, cellZ, st);
			return top < myTop ? top : -1f;
		}

		void free(int tx, int tz) {
			int index = tx + tz * TILES;
			if (this.tiles[index] != null) {
				this.tiles[index].close();
				this.tiles[index] = null;
			}
		}

		void freeTiles() {
			for (int i = 0; i < this.tiles.length; i++) {
				if (this.tiles[i] != null) {
					this.tiles[i].close();
					this.tiles[i] = null;
				}
			}
		}

		private boolean filled(int cellX, int cellZ) {
			return this.filled[Math.floorMod(cellX, PATTERN) + Math.floorMod(cellZ, PATTERN) * PATTERN];
		}

		/**
		 * Shaderpack path: the cells as vanilla's CloudFaces list (3 bytes a face, see CloudRenderer#encodeFace),
		 * so the shaderpack's cloud program can draw them - Iris builds cloud geometry from that list and
		 * ignores any vertex buffer. Same face choice as vanilla: sides only towards the camera, top/bottom by
		 * where the camera is, inside faces around it; cells ordered near to far.
		 */
		void buildFaces(int anchorX, int anchorZ, int radius, boolean fancy, CameraSide side) {
			Object key = List.of(anchorX, anchorZ, this.fieldScale, this.fieldSeed, this.filledCoverage, radius, fancy, side);
			if (key.equals(this.faceKey)) {
				return;
			}
			this.faceKey = key;
			if (this.faces != null) {
				this.faces.close();
				this.faces = null;
			}
			this.faceQuads = 0;
			// Cell coordinates are stored as 9-bit signed numbers. At most 4 faces a cell (top, bottom, two
			// sides towards the camera) plus 6 inside faces for each of the 9 cells around it.
			int r = Math.min(radius, 255);
			ByteBuffer data = MemoryUtil.memAlloc(((2 * r + 1) * (2 * r + 1) * 4 + 54) * 3);
			try {
				for (int ring = 0; ring <= 2 * r; ring++) {
					for (int dx = -ring; dx <= ring; dx++) {
						int dz = ring - Math.abs(dx);
						if (dz > r || dx * dx + dz * dz > r * r) {
							continue;
						}
						if (dz != 0) {
							this.encodeCell(data, anchorX, anchorZ, dx, -dz, fancy, side);
						}
						this.encodeCell(data, anchorX, anchorZ, dx, dz, fancy, side);
					}
				}
				this.faceQuads = data.position() / 3;
				if (this.faceQuads > 0) {
					data.flip();
					this.faces = RenderSystem.getDevice().createBuffer(() -> "Nimbus cloud faces", GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER, data);
				}
			} finally {
				MemoryUtil.memFree(data);
			}
		}

		private void encodeCell(ByteBuffer data, int anchorX, int anchorZ, int x, int z, boolean fancy, CameraSide side) {
			int cx = anchorX + x;
			int cz = anchorZ + z;
			if (!this.filled(cx, cz)) {
				return;
			}
			if (!fancy) {
				encodeFace(data, x, z, Direction.DOWN, FLAG_USE_TOP_COLOR);
				return;
			}
			if (side != CameraSide.BELOW) {
				encodeFace(data, x, z, Direction.UP, 0);
			}
			if (side != CameraSide.ABOVE) {
				encodeFace(data, x, z, Direction.DOWN, 0);
			}
			if (z > 0 && !this.filled(cx, cz - 1)) {
				encodeFace(data, x, z, Direction.NORTH, 0);
			}
			if (z < 0 && !this.filled(cx, cz + 1)) {
				encodeFace(data, x, z, Direction.SOUTH, 0);
			}
			if (x > 0 && !this.filled(cx - 1, cz)) {
				encodeFace(data, x, z, Direction.WEST, 0);
			}
			if (x < 0 && !this.filled(cx + 1, cz)) {
				encodeFace(data, x, z, Direction.EAST, 0);
			}
			if (Math.abs(x) <= 1 && Math.abs(z) <= 1) {
				for (Direction direction : Direction.values()) {
					encodeFace(data, x, z, direction, FLAG_INSIDE_FACE);
				}
			}
		}

		private static void encodeFace(ByteBuffer data, int x, int z, Direction direction, int flags) {
			int dirAndFlags = direction.get3DDataValue() | flags | (x & 1) << 7 | (z & 1) << 6;
			data.put((byte) (x >> 1)).put((byte) (z >> 1)).put((byte) dirAndFlags);
		}

		/**
		 * Body mesh of one tile, in tile-local blocks (its first cell at the origin). Top and bottom always,
		 * walls only where the neighbour is empty or lower - neighbouring puffs merge without walls between them.
		 * Vertex "colour" = face brightness times the vertical gradient, closeness to the edge, face index (see cloud.vsh).
		 */
		private void buildBody(BufferBuilder builder, Style st, int cellX, int cellZ, Tile tile) {
			float s = st.size();
			for (int dz = 0; dz < TILE; dz++) {
				for (int dx = 0; dx < TILE; dx++) {
					int cx = cellX + dx;
					int cz = cellZ + dz;
					float x0 = dx * s;
					float z0 = dz * s;
					Anim an = this.anim(cx, cz, x0, z0, st);
					if (!this.filled(cx, cz) && an == null) {
						continue;
					}
					if (an != null) {
						tile.animEnd = Math.max(tile.animEnd, nowTick + ANIM_TICKS - (nowTick - this.changed[Math.floorMod(cx, PATTERN) + Math.floorMod(cz, PATTERN) * PATTERN]));
					}
					float x1 = x0 + s;
					float z1 = z0 + s;
					float y1 = this.top(cx, cz, st);
					quad(builder, st.shadeTop(), st, false, 0, 1, 0, an, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
					if (y1 <= 0f) {
						continue;
					}
					quad(builder, st.shadeBottom(), st, false, 0, -1, 0, an, x0, 0f, z0, x1, 0f, z0, x1, 0f, z1, x0, 0f, z1);
					// An animating cell is a box of its own: all four walls.
					float e = an != null ? 0f : this.wallBase(cx + 1, cz, st, y1);
					float w = an != null ? 0f : this.wallBase(cx - 1, cz, st, y1);
					float so = an != null ? 0f : this.wallBase(cx, cz + 1, st, y1);
					float no = an != null ? 0f : this.wallBase(cx, cz - 1, st, y1);
					if (e >= 0f) {
						quad(builder, st.shadeSide(), st, false, 1, 0, 0, an, x1, e, z0, x1, y1, z0, x1, y1, z1, x1, e, z1);
					}
					if (w >= 0f) {
						quad(builder, st.shadeSide(), st, false, -1, 0, 0, an, x0, w, z1, x0, y1, z1, x0, y1, z0, x0, w, z0);
					}
					if (so >= 0f) {
						quad(builder, st.shadeSide(), st, false, 0, 0, 1, an, x1, so, z1, x1, y1, z1, x0, y1, z1, x0, so, z1);
					}
					if (no >= 0f) {
						quad(builder, st.shadeSide(), st, false, 0, 0, -1, an, x0, no, z0, x0, y1, z0, x1, y1, z0, x1, no, z0);
					}
				}
			}
		}

		/**
		 * Outline shell of one tile: each cell grown by the line width on every open side (neighbour empty
		 * or lower). Written inside-out (winding reversed), so back-face culling keeps only the far side of
		 * the shell: what pokes out past the body's silhouette is the outline, outlineWidth blocks wide.
		 */
		private void buildOutline(BufferBuilder builder, Style st, int cellX, int cellZ) {
			float s = st.size();
			float g = Math.max(0.01f, st.outlineWidth());
			for (int dz = 0; dz < TILE; dz++) {
				for (int dx = 0; dx < TILE; dx++) {
					int cx = cellX + dx;
					int cz = cellZ + dz;
					Anim an = this.anim(cx, cz, dx * s, dz * s, st);
					if (!this.filled(cx, cz) && an == null) {
						continue;
					}
					float top = this.top(cx, cz, st);
					float yb = -g;
					float yt = top + g;
					// Wall bases: below the cloud where the neighbour is empty, from its top where it is lower.
					float e = an != null ? 0f : this.wallBase(cx + 1, cz, st, top);
					float w = an != null ? 0f : this.wallBase(cx - 1, cz, st, top);
					float so = an != null ? 0f : this.wallBase(cx, cz + 1, st, top);
					float no = an != null ? 0f : this.wallBase(cx, cz - 1, st, top);
					float x0 = dx * s - (w >= 0f ? g : 0);
					float x1 = (dx + 1) * s + (e >= 0f ? g : 0);
					float z0 = dz * s - (no >= 0f ? g : 0);
					float z1 = (dz + 1) * s + (so >= 0f ? g : 0);
					quad(builder, 1f, null, true, 0, 0, 0, an, x0, yt, z0, x0, yt, z1, x1, yt, z1, x1, yt, z0);
					quad(builder, 1f, null, true, 0, 0, 0, an, x0, yb, z0, x1, yb, z0, x1, yb, z1, x0, yb, z1);
					if (e >= 0f) {
						quad(builder, 1f, null, true, 0, 0, 0, an, x1, e - g, z0, x1, yt, z0, x1, yt, z1, x1, e - g, z1);
					}
					if (w >= 0f) {
						quad(builder, 1f, null, true, 0, 0, 0, an, x0, w - g, z1, x0, yt, z1, x0, yt, z0, x0, w - g, z0);
					}
					if (so >= 0f) {
						quad(builder, 1f, null, true, 0, 0, 0, an, x1, so - g, z1, x1, yt, z1, x0, yt, z1, x0, so - g, z1);
					}
					if (no >= 0f) {
						quad(builder, 1f, null, true, 0, 0, 0, an, x0, no - g, z0, x0, yt, z0, x1, yt, z0, x1, no - g, z0);
					}
				}
			}
		}

		/** Vertices counter-clockwise seen from outside (front face along the normal n); reversed for the shell. */
		private static void quad(BufferBuilder b, float face, @Nullable Style gradient, boolean insideOut, int nx, int ny, int nz, @Nullable Anim an,
				float ax, float ay, float az, float bx, float by, float bz,
				float cx, float cy, float cz, float dx, float dy, float dz) {
			// Face index for cloud.vsh's NORMALS; 6 = no normal (outline).
			int faceIndex = nx > 0 ? 0 : nx < 0 ? 1 : ny > 0 ? 2 : ny < 0 ? 3 : nz > 0 ? 4 : nz < 0 ? 5 : 6;
			float[][] v = insideOut ? new float[][] {{dx, dy, dz}, {cx, cy, cz}, {bx, by, bz}, {ax, ay, az}}
					: new float[][] {{ax, ay, az}, {bx, by, bz}, {cx, cy, cz}, {dx, dy, dz}};
			for (float[] p : v) {
				// Brightness: the face's own, with the vertical gradient - the base darkened by verticalShade,
				// rising quadratically to the top of the tallest cell.
				float bright = face;
				if (gradient != null && gradient.verticalShade() > 0f && gradient.height() > 0f) {
					float t = Mth.clamp(p[1] / gradient.height(), 0f, 1f);
					bright *= Mth.lerp(t * t, 1f - gradient.verticalShade(), 1f);
				}
				// Alpha = height in the cloud, 0 = base, 255 = top of the tallest cell (cloud.vsh's sky blend).
				int up = gradient != null && gradient.height() > 0f ? Math.round(Mth.clamp(p[1] / gradient.height(), 0f, 1f) * 255f) : 255;
				// UV0 = (animation start as GameTime 0..1, mode 0 settled / 1 grow / 2 shrink); Normal = this corner
				// relative to the cell centre / 64 (cloud.vsh pulls it towards the centre while animating).
				b.addVertex(p[0], p[1], p[2]).setUv(an != null ? an.stamp() : 0f, an != null ? an.mode() : 0f)
						.setColor(Mth.clamp(Math.round(bright * 255f), 0, 255), 0, faceIndex, up);
				if (an != null) {
					b.setNormal((p[0] - an.cx()) / 64f, (p[1] - an.cy()) / 64f, (p[2] - an.cz()) / 64f);
				} else {
					b.setNormal(0f, 0f, 0f);
				}
			}
		}
	}
}
