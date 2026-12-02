package com.nimbusmod.client.config;

/** One Nimbus preset: four cloud layers, plus colour, outline, motion and weather shared by all. */
public final class NimbusConfig {
	/** True: Nimbus steps aside and vanilla clouds draw. */
	public boolean useVanillaClouds = false;

	/** Per-layer settings: what shapes the pattern (coverage, clump size, height, seed). Layer 1 is always on. */
	public Layer[] layers = defaultLayers();

	public static final class Layer {
		public boolean enabled;
		/** Layers 2-4: each shape setting can follow Layer 1. Height can't, two layers at one height overlap. */
		public boolean followCoverage;
		public boolean followScale;
		public boolean followSeed;
		public boolean followThickness = true;
		public boolean followCellSize = true;
		/** Cloud thickness in blocks. */
		public float thickness = 4.0f;
		/** Cell width in blocks. */
		public int cellSize = 12;
		/** Share of the sky covered, 0..1 (exact share of filled cells). */
		public float coverage;
		/** Noise frequency: low = few big clumps, high = many small ones. */
		public int scale;
		public float height;
		public int seed;
		/** Opacity multiplier for this layer only. */
		public float opacity = 1.0f;

		/** For Gson: fields missing from the file keep these defaults. */
		private Layer() {}

		Layer(boolean enabled, float coverage, int scale, float height, int seed) {
			this.enabled = enabled;
			this.coverage = coverage;
			this.scale = scale;
			this.height = height;
			this.seed = seed;
		}
	}

	public static Layer[] defaultLayers() {
		return new Layer[] {
				new Layer(true, 0.40f, 16, 192.33f, 12345),
				new Layer(false, 0.30f, 20, 220f, 23456),
				new Layer(false, 0.25f, 24, 250f, 34567),
				new Layer(false, 0.20f, 28, 280f, 45678)};
	}

	/** Built-in starting point of preset i (0..2); Reset Preset goes back to this. */
	public static NimbusConfig preset(int i) {
		NimbusConfig c = new NimbusConfig();
		Layer[] l = c.layers;
		switch (i) {
			case 0 -> { // Nimbus: two thin layers, glowing outline
				l[0] = new Layer(true, 0.10f, 22, 175f, 3234);
				l[0].thickness = 10f;
				l[0].cellSize = 18;
				l[1] = new Layer(true, 0.20f, 20, 205f, 2835);
				l[1].followScale = true;
				c.renderDistance = 57;
				c.flatShading = true;
				c.shadeSide = c.shadeBottom = 1f;
				c.alpha = 0.26f;
				c.verticalShade = 0.26f;
				c.rimLight = 1f;
				c.skyBlend = 1f;
				c.outlineEnabled = true;
				c.outlineStrength = 0.44f;
				c.outlineWidth = 0.98f;
				c.outlineGlow = true;
				c.outlineHideInside = false;
				c.speed = 1.06f;
				c.windDirectionDegrees = 49;
				c.layerSpeedSpread = 1.49f;
				c.cloudChange = 1.9f;
				c.rainDensityBoost = 0.52f;
			}
			case 1 -> { // Thin: flat sheets, big glowing outline
				l[0] = new Layer(true, 0.12f, 31, 192.33f, 0);
				l[0].followThickness = l[0].followCellSize = false;
				l[0].thickness = 0.1f;
				l[0].cellSize = 50;
				l[0].opacity = 0.37f;
				l[1] = new Layer(true, 0.06f, 26, 196.3f, 4119);
				l[1].thickness = 17.1f;
				l[1].cellSize = 47;
				l[1].opacity = 0.23f;
				c.renderDistance = 22;
				c.shadeSide = c.shadeBottom = 1f;
				c.alpha = 1f;
				c.outlineEnabled = true;
				c.outlineWidth = 3f;
				c.outlineGlow = true;
				c.outlineHideInside = false;
				c.speed = 1.54f;
				c.windDirectionDegrees = 45;
				c.layerSpeedSpread = 3f;
				c.rainDensityBoost = 0.75f;
				c.nightBrightness = 0.23f;
				c.rainDesaturation = 1f;
			}
			default -> { // Simple: close to vanilla, two layers, gradient
				l[0] = new Layer(true, 0.25f, 16, 192.33f, 12345);
				l[0].thickness = 6.2f;
				l[1] = new Layer(true, 0.30f, 20, 220f, 23456);
				c.renderDistance = 46;
				c.shadeSide = c.shadeBottom = 1f;
				c.alpha = 1f;
				c.verticalShade = 0.23f;
				c.sunsetTint = 1f;
				c.rimLight = 0f;
				c.skyBlend = 0.25f;
				c.speed = 2f;
				c.layerSpeedSpread = 0.56f;
				c.nightBrightness = 1f;
			}
		}
		return c;
	}

	/** How far clouds draw, in cells (all layers). */
	public int renderDistance = 32;

	// --- Colour ---
	/** Every face equally bright (hides the Top/Sides/Bottom sliders). */
	public boolean flatShading = false;
	public float shadeTop = 1.00f;
	/** Brightness of the four side walls. */
	public float shadeSide = 0.85f;
	public float shadeBottom = 0.70f;
	/** How much vanilla's sky colour (day/night/weather) pulls in. 1 = exactly vanilla. */
	public float skyTintStrength = 1.00f;
	public String tintColor = "#FFFFFF";
	public float alpha = 0.80f;
	/** Vertical gradient: the base darkens by this much, the top stays bright. 0 = flat. */
	public float verticalShade = 0.0f;
	/** Clouds take vanilla's dawn/dusk colour. 0 = off. */
	public float sunsetTint = 0.0f;
	/** Faces towards the sun/moon are brighter, faces away darker. 0 = off. */
	public float sunLight = 0.0f;
	/** Sun Glow: cloud in front of the sun/moon glows, brightest right in front. 0 = off. */
	public float rimLight = 0.5f;
	/** The cloud base fades into the sky colour. 0 = off. */
	public float skyBlend = 0.0f;

	// --- Outline ---
	public boolean outlineEnabled = false;
	public String outlineColor = "#FFFFFF";
	/** Normal (0..1): 1 = full outline colour, lower fades into the body. Glow (0..3): added light, drawn in layers above 1. */
	public float outlineStrength = 1.00f;
	/** Line width in blocks. */
	public float outlineWidth = 0.40f;
	/** The outline darkens at night and in rain, like the cloud. */
	public boolean outlineFollowSky = true;
	/** Glow: the outline is added onto the sky instead of covering it, so dark colours barely show. */
	public boolean outlineGlow = false;
	/** Hide a layer's outline while the camera is inside its clouds. */
	public boolean outlineHideInside = true;

	// --- Shaderpack ---
	public ShaderMode shaderMode = ShaderMode.NIMBUS;

	/** What draws while an Iris shaderpack is on. */
	public enum ShaderMode {
		/** Nimbus style (colours, gradient, outline) drawn over the shaderpack's image. */
		NIMBUS,
		/** Nimbus shapes through the shaderpack's cloud path: shaderpack colours, no outline. */
		SHADERPACK,
		/** Vanilla clouds. */
		VANILLA
	}

	// --- Motion ---
	/** One speed unit = 2.5x vanilla's old speed. */
	public static final float SPEED_UNIT = 2.5f;
	/** 0..5, default 2. Vanilla is about 0.4. */
	public float speed = 2.00f;
	public int windDirectionDegrees = 0;
	/** Layer n moves (1 + n * value) times the base speed: higher decks sweep faster. */
	public float layerSpeedSpread = 0.0f;
	/** Wind direction offset of each layer from the one below, in degrees. */
	public float layerDirectionSpread = 0.0f;
	/** Cloud Change: the pattern reshapes itself, coverage stays. 1 = one full change per Minecraft day, 0 = off. */
	public float cloudChange = 1.0f;

	// --- Weather ---
	public float rainDensityBoost = 0.0f;
	public float nightBrightness = 0.0f;
	public float rainDesaturation = 0.0f;

	// --- Old settings: only read from old files, converted in sanitize() ---
	private Float shadeEastWest;
	private Float shadeNorthSouth;
	private Float outlineBrightness;
	private Float outlineAlpha;
	private String outlineHide;
	private Boolean disableWhenShaderActive;
	private Boolean nimbusLookWithShader;

	private void convertOld() {
		if (shadeEastWest != null) shadeSide = shadeNorthSouth != null ? (shadeEastWest + shadeNorthSouth) / 2f : shadeEastWest;
		// Used to be two sliders (brightness x strength); brightness only mattered in glow mode.
		if (outlineAlpha != null) outlineStrength = outlineAlpha * (outlineGlow && outlineBrightness != null ? outlineBrightness : 1f);
		if (outlineHide != null) outlineHideInside = !outlineHide.equals("NEVER");
		if (disableWhenShaderActive != null || nimbusLookWithShader != null) {
			shaderMode = Boolean.TRUE.equals(disableWhenShaderActive) ? ShaderMode.VANILLA
					: Boolean.FALSE.equals(nimbusLookWithShader) ? ShaderMode.SHADERPACK : ShaderMode.NIMBUS;
		}
		shadeEastWest = shadeNorthSouth = outlineBrightness = outlineAlpha = null;
		outlineHide = null;
		disableWhenShaderActive = nimbusLookWithShader = null;
	}

	/** Old files: convert the old speed to the new unit (see SPEED_UNIT). */
	void convertSpeed() {
		speed /= SPEED_UNIT;
	}

	/** Fills in missing values and keeps everything in range (old files, hand edits). */
	void sanitize() {
		if (tintColor == null) tintColor = "#FFFFFF";
		if (outlineColor == null) outlineColor = "#FFFFFF";
		convertOld();
		if (shaderMode == null) shaderMode = ShaderMode.NIMBUS;
		// Max 112 cells: past that a second repeat of the pattern (256 cells) could come into reach.
		renderDistance = Math.max(1, Math.min(renderDistance, 112));
		speed = Math.max(0f, Math.min(speed, 5f));
		cloudChange = Math.max(0f, Math.min(cloudChange, 20f));
		Layer[] defaults = defaultLayers();
		if (layers == null || layers.length != 4) {
			Layer[] fixed = defaultLayers();
			for (int i = 0; layers != null && i < Math.min(4, layers.length); i++) if (layers[i] != null) fixed[i] = layers[i];
			layers = fixed;
		}
		for (int i = 0; i < 4; i++) {
			if (layers[i] == null) layers[i] = defaults[i];
			layers[i].scale = Math.max(1, layers[i].scale);
			layers[i].thickness = Math.max(0f, layers[i].thickness);
			layers[i].cellSize = Math.max(1, layers[i].cellSize);
			layers[i].coverage = Math.max(0f, Math.min(1f, layers[i].coverage));
			layers[i].opacity = Math.max(0.1f, Math.min(1f, layers[i].opacity));
		}
		layers[0].enabled = true;
	}

	/** tintColor as r, g, b 0..1; white if the format is wrong. */
	public float[] tintRgb() {
		return rgb(tintColor);
	}

	public float[] outlineRgb() {
		return rgb(outlineColor);
	}

	private static float[] rgb(String hex) {
		try {
			int rgb = Integer.parseInt(hex.replace("#", ""), 16);
			return new float[] {((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f};
		} catch (NumberFormatException e) {
			return new float[] {1f, 1f, 1f};
		}
	}
}
