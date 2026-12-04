package com.nimbusmod.client.compat;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.nimbusmod.client.NimbusClient;
import com.nimbusmod.client.render.NimbusPipelines;
import net.minecraft.client.renderer.MappableRingBuffer;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Distant Horizons keeps its far terrain depth in a texture of its own (Iris' under a shaderpack, DH's own
 * without one), so the depth buffer the clouds test against still says "sky" where a far mountain is, and the
 * clouds were drawn over it. Before the clouds, this copies that depth into the clouds' depth buffer (converted
 * to the clouds' projection; only where it is nearer), so they hide behind far terrain like near terrain.
 * Touches Iris and DH internals: every failure just skips the merge (clouds as before).
 */
public final class NimbusDhDepth {
	private static @Nullable MappableRingBuffer ubo;
	private static @Nullable GpuTextureView view;
	private static int viewId = -1, viewW, viewH;
	private static boolean loggedOk, loggedFail;

	private NimbusDhDepth() {
	}

	/** Iris' DH depth texture id this frame, or -1 (no DH, pack without DH support, Iris changed). */
	private static int irisDhDepthTex() {
		try {
			if (!net.irisshaders.iris.compat.dh.DHCompat.hasRenderingEnabled()) return -1;
			Object pipeline = net.irisshaders.iris.Iris.getPipelineManager().getPipelineNullable();
			if (!(pipeline instanceof net.irisshaders.iris.pipeline.IrisRenderingPipeline iris)) return -1;
			net.irisshaders.iris.compat.dh.DHCompat dh = iris.getDHCompat();
			if (dh == null || net.irisshaders.iris.compat.dh.DHCompat.lastPackIncompatible()) return -1;
			int id = dh.getDepthTex();
			return id > 0 ? id : -1;
		} catch (LinkageError | RuntimeException e) {
			if (!loggedFail) {
				loggedFail = true;
				NimbusClient.LOGGER.warn("Nimbus: can't read Distant Horizons depth from Iris ({}); clouds may show over far terrain", e.toString());
			}
			return -1;
		}
	}

	/**
	 * Shaderpack overlay.
	 * @param main       main render target (Iris' final image + scene depth, vanilla reversed depth)
	 * @param projection the overlay clouds' projection (reversed depth, see NimbusClouds#toReverseZ)
	 */
	public static void mergeInto(RenderTarget main, Matrix4f projection) {
		int id = irisDhDepthTex();
		if (id < 0 || main.getDepthTextureView() == null) return;
		Matrix4f dhInverse;
		float near, far;
		try {
			dhInverse = net.irisshaders.iris.compat.dh.DHCompat.getProjection().invert();
			near = net.irisshaders.iris.compat.dh.DHCompat.getNearPlane();
			far = net.irisshaders.iris.compat.dh.DHCompat.getFarPlane();
		} catch (LinkageError | RuntimeException e) {
			return;
		}
		merge(main, id, dhInverse, near, far, false, projection, "Iris");
	}

	private static final boolean DH_LOADED = com.nimbusmod.client.NimbusPlatform.modLoaded.test("distanthorizons");
	private static boolean listening, listenFailed;
	/** No shaderpack: this frame's DH projection, planes and Minecraft projection, from DH's render event. */
	private static @Nullable Matrix4f nativeDhProjection, nativeMcProjection;
	private static float nativeNear, nativeFar;
	private static long nativeFrame = -1;

	/**
	 * No shaderpack: DH's own depth texture, before the clouds draw into target (the clouds target or the main one).
	 * Only when DH drew this frame (its render event fired since the last call).
	 */
	public static void mergeNative(RenderTarget target, long frame) {
		if (!DH_LOADED || !listen() || nativeDhProjection == null || nativeFrame != frame) return;
		if (target.getDepthTextureView() == null) return;
		int id;
		try {
			var result = com.seibel.distanthorizons.api.DhApi.Delayed.renderProxy.getDhDepthTextureGlId();
			if (!result.success || result.payload == null) return;
			id = result.payload;
		} catch (LinkageError | RuntimeException e) {
			return;
		}
		if (id <= 0) return;
		Matrix4f mc = nativeMcProjection;
		// DH may hand over Minecraft's projection with forward depth; the clouds' buffer is reversed (26.2).
		Matrix4f clouds = mc.m32() < 0f ? com.nimbusmod.client.render.NimbusClouds.toReverseZ(mc) : mc;
		// Unprojected with DH's own matrix: its real near plane can differ from the event's (height-based override).
		merge(target, id, new Matrix4f(nativeDhProjection).invert(), nativeNear, nativeFar, true, clouds, "Distant Horizons");
	}

	/** Frame counter the render event is stamped with (see mergeNative). */
	public static long frame;

	/** Binds DH's before-render event once; false if DH's API isn't there. */
	private static boolean listen() {
		if (listening) return true;
		if (listenFailed) return false;
		try {
			com.seibel.distanthorizons.api.DhApi.events.bind(com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeRenderEvent.class,
					new com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeRenderEvent() {
						@Override
						public void beforeRender(
								com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiCancelableEventParam<com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiRenderParam> event) {
							var param = event.value;
							nativeDhProjection = com.seibel.distanthorizons.core.util.math.DhMat4f.createJomlMatrix(param.dhProjectionMatrix);
							nativeMcProjection = com.seibel.distanthorizons.core.util.math.DhMat4f.createJomlMatrix(param.mcProjectionMatrix);
							nativeNear = param.nearClipPlane;
							nativeFar = param.farClipPlane;
							nativeFrame = frame;
						}
					});
			listening = true;
		} catch (LinkageError | RuntimeException e) {
			if (!loggedFail) {
				loggedFail = true;
				NimbusClient.LOGGER.warn("Nimbus: can't listen to Distant Horizons rendering ({}); clouds may show over far terrain", e.toString());
			}
			listenFailed = true;
		}
		return listening;
	}

	private static void merge(RenderTarget main, int id, Matrix4f dhInverse, float near, float far, boolean exact, Matrix4f projection, String source) {
		int mode;
		try {
			var proxy = com.seibel.distanthorizons.api.DhApi.Delayed.renderProxy;
			boolean reverse = proxy.getDepthDirection() == com.seibel.distanthorizons.api.enums.config.EDhApiDepthDirection.REVERSE_Z;
			boolean zeroToOne = proxy.getDepthRange() == com.seibel.distanthorizons.api.enums.config.EDhApiDepthRange.ZERO_TO_POS_ONE;
			mode = reverse ? (zeroToOne ? 2 : 3) : (zeroToOne ? 1 : 0);
		} catch (LinkageError | RuntimeException e) {
			return;
		}
		if (!(far > near && near > 0f)) return;
		int w = main.width, h = main.height;
		if (view == null || id != viewId || w != viewW || h != viewH) {
			if (view != null) view.close();
			view = RenderSystem.getDevice().createTextureView(new Borrowed(id, w, h));
			viewId = id;
			viewW = w;
			viewH = h;
		}
		if (ubo == null) {
			ubo = new MappableRingBuffer(() -> "Nimbus DH depth", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE,
					new Std140SizeCalculator().putMat4f().putMat4f().putVec4().putVec4().get());
		}
		boolean zeroToOne = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();
		GpuBuffer buffer = ubo.currentBuffer();
		try (GpuBufferSlice.MappedView mapped = buffer.map(false, true)) {
			Std140Builder.intoBuffer(mapped.data()).putMat4f(dhInverse).putMat4f(projection).putVec4(zeroToOne ? 1f : 0f, mode, w, h)
					.putVec4(near, far, exact ? 1f : 0f, 0f);
		}
		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
				.createRenderPass(() -> "Nimbus DH depth", main.getColorTextureView(), Optional.empty(), main.getDepthTextureView(), OptionalDouble.empty())) {
			pass.setPipeline(NimbusPipelines.DH_DEPTH);
			pass.bindTexture("DhDepth", view, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
			pass.setUniform("NimbusDh", buffer);
			pass.draw(3, 1, 0, 0);
		}
		ubo.rotate();
		if (!loggedOk) {
			loggedOk = true;
			NimbusClient.LOGGER.info("Nimbus: Distant Horizons depth merged under the clouds ({} texture {}, depth mode {}, near {}, far {})", source,
					id, mode, near, far);
		}
	}

	/** Iris' or DH's texture lent to a render pass: never deleted from here (its owner does that). */
	private static final class Borrowed extends GlTexture {
		Borrowed(int id, int width, int height) {
			super(GpuTexture.USAGE_TEXTURE_BINDING, "DH depth", GpuFormat.D32_FLOAT, width, height, 1, 1, id, null);
		}

		@Override
		public void close() {
			this.closed = true;
		}
	}
}
