package com.nimbusmod.client.render;

import net.minecraft.util.Mth;

/**
 * Procedural cloud pattern. generateField() is the slow part (65k cells x 4 octaves) and only reruns
 * when scale or seed change; occupancyByShare() is cheap and reruns when the weather changes.
 */
public final class NimbusCloudNoise {
	private static final int OCTAVES = 4;

	private NimbusCloudNoise() {
	}

	/** Noise 0..1 per cell, indexed x + y * width. Higher scale = smaller, more clumps. */
	public static float[] generateField(final int width, final int height, final int scale, final int seed) {
		final float[] field = new float[width * height];
		final int baseFrequency = Math.max(1, scale);

		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				float total = 0.0F;
				float amplitude = 1.0F;
				float normalization = 0.0F;
				int frequency = baseFrequency;

				for (int octave = 0; octave < OCTAVES; octave++) {
					final float nx = (float) x / width * frequency;
					final float ny = (float) y / height * frequency;
					total += valueNoise(nx, ny, frequency, seed + octave * 1013) * amplitude;
					normalization += amplitude;
					amplitude *= 0.5F;
					frequency *= 2;
				}

				field[x + y * width] = total / normalization;
			}
		}

		return field;
	}

	/**
	 * Fills exactly {@code coverage} of the cells. The threshold comes from the field's percentile,
	 * not 1 - coverage: noise bunches up in the middle, so a fixed threshold left the slider dead at the ends.
	 */
	public static boolean[] occupancyByShare(final float[] field, final float[] sorted, final float coverage) {
		final boolean[] filled = new boolean[field.length];
		if (coverage <= 0.0F) return filled;
		final float cutoff = cutoff(sorted, coverage);
		for (int i = 0; i < filled.length; i++) {
			filled[i] = field[i] > cutoff;
		}
		return filled;
	}

	/** Noise threshold for this coverage: cells above it are filled. */
	public static float cutoff(final float[] sorted, final float coverage) {
		final int keep = Math.round(Mth.clamp(coverage, 0.0F, 1.0F) * sorted.length);
		return keep >= sorted.length ? Float.NEGATIVE_INFINITY : sorted[sorted.length - keep - 1];
	}

	public static float[] sorted(final float[] field) {
		final float[] copy = field.clone();
		java.util.Arrays.sort(copy);
		return copy;
	}

	/** Value noise with smoothstep. The lattice wraps at the octave's period, so the pattern tiles without a seam. */
	private static float valueNoise(final float x, final float y, final int period, final int seed) {
		final int x0 = Mth.floor(x);
		final int y0 = Mth.floor(y);
		final float fx = x - x0;
		final float fy = y - y0;
		final float u = fx * fx * (3.0F - 2.0F * fx);
		final float v = fy * fy * (3.0F - 2.0F * fy);

		final float topLeft = hash(x0, y0, period, seed);
		final float topRight = hash(x0 + 1, y0, period, seed);
		final float bottomLeft = hash(x0, y0 + 1, period, seed);
		final float bottomRight = hash(x0 + 1, y0 + 1, period, seed);

		return Mth.lerp(v, Mth.lerp(u, topLeft, topRight), Mth.lerp(u, bottomLeft, bottomRight));
	}

	private static float hash(final int x, final int y, final int period, final int seed) {
		final int wrappedX = Math.floorMod(x, period);
		final int wrappedY = Math.floorMod(y, period);
		int h = wrappedX * 374761393 + wrappedY * 668265263 + seed * 1274126177;
		h = (h ^ (h >>> 13)) * 1274126177;
		h ^= h >>> 16;
		return (h & 0x7FFFFFFF) / (float) 0x7FFFFFFF;
	}
}
