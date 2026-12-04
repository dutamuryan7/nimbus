package com.nimbusmod.client.render;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

import java.util.Optional;

/**
 * Nimbus' own shader (nimbus:core/cloud). Passes:
 * <ul>
 * <li>body depth, then colour only on the depth just written, so only the front surface of a translucent cloud shows;</li>
 * <li>outline shell built inside-out, so back-face culling drops the side facing the camera; drawn between the body
 * depth and the body colour (see NimbusClouds#draw); its own depth pass,
 * then colour normally or added onto the sky (glow).</li>
 * </ul>
 * Depth in 26.1.2 is forward (smaller = nearer) everywhere.
 */
public final class NimbusPipelines {
	private static final ColorTargetState NO_COLOR = new ColorTargetState(Optional.empty(), ColorTargetState.WRITE_NONE);

	/** One full set of passes; see Passes#create. */
	public record Passes(RenderPipeline bodyDepth, RenderPipeline body, RenderPipeline flat, RenderPipeline outlineDepth,
			RenderPipeline outline, RenderPipeline outlineGlow) {
		/**
		 * @param suffix   pipeline name suffix
		 * @param forwardZ depth compare for a forward-Z depth buffer (smaller = nearer) instead of 26.2's reversed one
		 */
		static Passes create(String suffix, boolean forwardZ) {
			CompareOp test = forwardZ ? CompareOp.LESS_THAN_OR_EQUAL : CompareOp.GREATER_THAN_OR_EQUAL;
			DepthStencilState write = new DepthStencilState(test, true);
			DepthStencilState keep = new DepthStencilState(test, false);
			return new Passes(
					// Fancy clouds: depth only (front faces), then colour only where that left the front-most surface.
					base("body_depth" + suffix).withColorTargetState(NO_COLOR).withDepthStencilState(write).withCull(true).build(),
					base("body" + suffix).withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
							.withDepthStencilState(keep).withCull(true).build(),
					// Fast clouds: one flat sheet, seen from above and below.
					base("flat" + suffix).withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
							.withDepthStencilState(write).withCull(false).build(),
					// Outline shell (inside-out): depth, so overlapping shell walls are coloured once.
					base("outline_depth" + suffix).withColorTargetState(NO_COLOR).withDepthStencilState(write).withCull(true).build(),
					base("outline" + suffix).withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
							.withDepthStencilState(keep).withCull(true).build(),
					// Glow: the outline is added onto the sky behind it, so it can be brighter than a white cloud.
					base("outline_glow" + suffix).withColorTargetState(new ColorTargetState(BlendFunction.LIGHTNING))
							.withDepthStencilState(keep).withCull(true).build());
		}
	}

	private static RenderPipeline.Builder base(String name) {
		return RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET, RenderPipelines.MATRICES_PROJECTION_SNIPPET)
				.withLocation(Identifier.fromNamespaceAndPath("nimbus", "pipeline/" + name))
				.withVertexShader(Identifier.fromNamespaceAndPath("nimbus", "core/cloud"))
				.withFragmentShader(Identifier.fromNamespaceAndPath("nimbus", "core/cloud"))
				.withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL, VertexFormat.Mode.QUADS);
	}

	/** Normal drawing, inside the level pass (26.2 reversed depth). */
	public static final Passes LEVEL = Passes.create("", true);
	/**
	 * Shaderpack overlay: drawn after Iris' final pass onto the finished image, against the scene depth
	 * Iris left in the main depth buffer - that is vanilla's reversed depth again by then.
	 */
	public static final Passes OVERLAY = Passes.create("_overlay", true);

	/**
	 * Shaderpack + Distant Horizons: copies DH's far terrain depth into the main depth buffer before the overlay
	 * clouds (NimbusDhDepth), only where nearer (reversed depth). No colour.
	 */
	public static final RenderPipeline DH_DEPTH = RenderPipeline.builder()
			.withLocation(Identifier.fromNamespaceAndPath("nimbus", "pipeline/dh_depth"))
			.withVertexShader("core/screenquad")
			.withFragmentShader(Identifier.fromNamespaceAndPath("nimbus", "core/dh_depth"))
			.withSampler("DhDepth").withUniform("NimbusDh", UniformType.UNIFORM_BUFFER)
			.withColorTargetState(NO_COLOR)
			.withDepthStencilState(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, true))
			.withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES)
			.build();

	private NimbusPipelines() {
	}

	/** Compiles every Nimbus pipeline now (see ShaderManagerMixin); a failure only means it compiles on first use. */
	public static void precompile() {
		java.util.List<RenderPipeline> all = new java.util.ArrayList<>();
		for (Passes p : new Passes[] {LEVEL, OVERLAY}) {
			all.addAll(java.util.List.of(p.bodyDepth(), p.body(), p.flat(), p.outlineDepth(), p.outline(), p.outlineGlow()));
		}
		all.add(DH_DEPTH);
		for (RenderPipeline pipeline : all) {
			try {
				com.mojang.blaze3d.systems.RenderSystem.getDevice().precompilePipeline(pipeline);
			} catch (RuntimeException e) {
				com.nimbusmod.client.NimbusClient.LOGGER.warn("Nimbus: couldn't precompile {}: {}", pipeline.getLocation(), e.toString());
			}
		}
	}
}
