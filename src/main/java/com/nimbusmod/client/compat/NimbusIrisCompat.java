package com.nimbusmod.client.compat;

import net.irisshaders.iris.api.v0.IrisApi;
import com.nimbusmod.client.NimbusPlatform;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.jspecify.annotations.Nullable;

/** The only place that touches Iris classes. Every call is guarded by IRIS_LOADED. */
public final class NimbusIrisCompat {
	private static final boolean IRIS_LOADED = NimbusPlatform.modLoaded.test("iris");

	private NimbusIrisCompat() {
	}

	/** Iris' level projection this frame, or null. Internal Iris class, so any failure just falls back. */
	public static @Nullable Matrix4f levelProjection() {
		if (!IRIS_LOADED) return null;
		try {
			Matrix4fc m = net.irisshaders.iris.uniforms.CapturedRenderingState.INSTANCE.getGbufferProjection();
			return m == null ? null : new Matrix4f(m);
		} catch (LinkageError | RuntimeException e) {
			return null;
		}
	}

	public static boolean isShaderPackInUse() {
		return IRIS_LOADED && IrisApi.getInstance().isShaderPackInUse();
	}
}
