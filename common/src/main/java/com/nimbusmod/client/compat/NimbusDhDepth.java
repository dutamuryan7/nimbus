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
 * Shaderpack + Distant Horizons: Iris keeps DH's far terrain depth in a texture of its own, so the main depth
 * buffer the Nimbus overlay tests against still says "sky" where a far mountain is, and the clouds were drawn
 * over it. Before the overlay clouds, this copies that depth into the main depth buffer (converted to the
 * overlay's projection; only where it is nearer), so the clouds hide behind far terrain like near terrain.
 * Touches Iris internals: every failure just skips the merge (clouds as before).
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
	 * @param main       main render target (Iris' final image + scene depth, vanilla reversed depth)
	 * @param projection the overlay clouds' projection (reversed depth, see NimbusClouds#toReverseZ)
	 */
	public static void mergeInto(RenderTarget main, Matrix4f projection) {
		int id = irisDhDepthTex();
		if (id < 0 || main.getDepthTextureView() == null) return;
		Matrix4f dhInverse;
		float near, far;
		int mode;
		try {
			dhInverse = net.irisshaders.iris.compat.dh.DHCompat.getProjection().invert();
			near = net.irisshaders.iris.compat.dh.DHCompat.getNearPlane();
			far = net.irisshaders.iris.compat.dh.DHCompat.getFarPlane();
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
					.putVec4(near, far, 0f, 0f);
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
			NimbusClient.LOGGER.info("Nimbus: Distant Horizons depth merged under the clouds (Iris texture {}, depth mode {}, near {}, far {})", id,
					mode, near, far);
		}
	}

	/** Iris' texture lent to a render pass: never deleted from here (Iris owns it). */
	private static final class Borrowed extends GlTexture {
		Borrowed(int id, int width, int height) {
			super(GpuTexture.USAGE_TEXTURE_BINDING, "Iris DH depth", GpuFormat.D32_FLOAT, width, height, 1, 1, id, null);
		}

		@Override
		public void close() {
			this.closed = true;
		}
	}
}
