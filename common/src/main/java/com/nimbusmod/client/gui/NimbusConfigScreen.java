package com.nimbusmod.client.gui;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.Supplier;

import com.nimbusmod.client.NimbusKeybinds;
import com.nimbusmod.client.config.NimbusConfig;
import com.nimbusmod.client.config.NimbusConfigFile;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/**
 * Nimbus settings screen: icon rail (theme, presets), categories, the option list and a help column.
 * Reset Page / Reset Preset ask for a second click. Every change applies right away (the world keeps running).
 */
public class NimbusConfigScreen extends Screen {
	private static final NimbusConfig[] DEFAULTS = {NimbusConfig.preset(0), NimbusConfig.preset(1), NimbusConfig.preset(2)};

	/** Defaults of the active preset (the row reset buttons go back to these). */
	private static NimbusConfig d() {
		return DEFAULTS[NimbusConfigFile.activeIndex()];
	}
	private static final String[] CATEGORIES = {"Clouds", "Look", "Outline", "Motion", "System"};
	private static final String[] CATEGORY_HELP = {
			"Shape and size of each cloud layer. Pick a layer with the tabs at the top.",
			"Cloud color, light and shading.",
			"A line around the edges of the clouds.",
			"Wind speed and direction, and what clouds do when it rains.",
			"Render distance, shader packs and vanilla clouds."};
	private static final int RAIL = 22;
	private static final int CAT = 92;

	private static int category;
	/** Reset waiting for its second click: 0 = none, 1 = Page, 2 = Preset. */
	private static int armed;
	/** Layer being edited in Clouds (0..3). */
	private static int selectedLayer;

	private final @Nullable Screen parent;
	private @Nullable NimbusOptionList list;
	private int px, py, pw, ph, catX, midX, infoX;
	private @Nullable FlatButton resetPage, resetPreset;

	public NimbusConfigScreen(@Nullable Screen parent) {
		super(Component.literal("Nimbus"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		NimbusTheme.load();
		NimbusSlider.dragged = null;
		NimbusConfig c = NimbusConfigFile.active();
		double scroll = list != null ? list.scrollAmount() : 0;

		pw = Math.min(width - 16, 480);
		ph = Math.min(height - 16, 270);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		catX = px + RAIL;
		midX = catX + CAT;
		int info = Math.max(110, Math.min(140, pw / 4));
		infoX = px + pw - info;

		// Middle column: Layer 1-4 tabs (Clouds only), then the settings.
		int listTop = py + 8 + (category == 0 ? 22 : 0);
		list = new NimbusOptionList(minecraft, infoX - midX - 24, py + ph - 8 - listTop, listTop);
		list.setX(midX + 8);
		switch (category) {
			case 0 -> cloudsPage(c);
			case 1 -> lookPage(c);
			case 2 -> outlinePage(c);
			case 3 -> motionPage(c);
			default -> systemPage(c);
		}
		addRenderableWidget(list);
		list.setScrollAmount(scroll);

		if (category == 0) {
			for (int i = 0; i < 4; i++) {
				int index = i;
				boolean on = i == 0 || c.layers[i].enabled;
				FlatButton tab = addRenderableWidget(new FlatButton(midX + 8 + i * 28, py + 6, 24, 18, Component.literal(String.valueOf(i + 1)), b -> {
					selectedLayer = index;
					rebuildWidgets();
				}).style(i == selectedLayer ? FlatButton.Style.SELECTED : FlatButton.Style.PLAIN)
						.help("Layer " + (i + 1), "Cloud layer " + (i + 1) + (on ? " is on." : " is off.") + " Click to edit it."));
				tab.dim = !on;
			}
		}

		// Left rail
		boolean dark = NimbusTheme.dark();
		addRenderableWidget(new FlatButton(px + 3, py + 5, 16, 16, Component.empty(), b -> {
			NimbusConfigFile.get().darkGui = !dark;
			NimbusConfigFile.save();
			rebuildWidgets();
		}).style(FlatButton.Style.ICON).icon(dark ? "ico_moon" : "ico_sun", 12, 12)
				.help(dark ? "Dark Mode" : "Light Mode", "Click to switch the menu to " + (dark ? "light" : "dark") + " colors."));
		int active = NimbusConfigFile.activeIndex();
		for (int i = 0; i < NimbusConfigFile.PRESET_COUNT; i++) {
			int index = i;
			boolean on = i == active;
			addRenderableWidget(new FlatButton(px + 3, py + 30 + i * 22, 16, 18, Component.empty(), b -> {
				if (index == NimbusConfigFile.activeIndex()) return;
				NimbusConfigFile.select(index);
				rebuildWidgets();
			}).style(on ? FlatButton.Style.SELECTED : FlatButton.Style.PLAIN).icon("ico_preset" + (i + 1) + (on ? "_on" : ""), 12, 12)
					.help("Preset " + (i + 1), (on ? "You're using this preset. " : "Click to switch to this preset. ")
							+ "Every change is saved to the preset you're using, and the other presets stay as they are."));
		}

		// Categories
		for (int i = 0; i < CATEGORIES.length; i++) {
			int index = i;
			addRenderableWidget(new FlatButton(catX + 6, py + 30 + i * 22, CAT - 12, 18, Component.literal(CATEGORIES[i]), b -> {
				if (category == index) return;
				category = index;
				list = null;
				rebuildWidgets();
			}).style(i == category ? FlatButton.Style.SELECTED : FlatButton.Style.PLAIN).help(CATEGORIES[i], CATEGORY_HELP[i]));
		}
		addRenderableWidget(new FlatButton(catX + 6, py + ph - 26, CAT - 12, 18, Component.literal("Preview"),
				b -> minecraft.gui.setScreen(new NimbusPreviewScreen(this)))
				.icon("ico_preview", 12, 12)
				.help("Preview", "Hides the menu so you can look around. You can change the time, rain and cloud speed there "
						+ "without changing your world."));

		int bw = (px + pw - infoX - 20) / 2;
		resetPage = addRenderableWidget(new FlatButton(infoX + 8, py + ph - 50, bw, 18, Component.literal("Reset Page"), b -> {
			if (armed != 1) {
				arm(1);
				return;
			}
			armed = 0;
			resetPage(NimbusConfigFile.active());
			NimbusConfigFile.save();
			rebuildWidgets();
		}).help("Reset Page", pageResetHelp()));
		resetPreset = addRenderableWidget(new FlatButton(infoX + 12 + bw, py + ph - 50, bw, 18, Component.literal("Reset Preset"), b -> {
			if (armed != 2) {
				arm(2);
				return;
			}
			armed = 0;
			NimbusConfigFile.resetActive();
			rebuildWidgets();
		}).help("Reset Preset", "Puts every setting in preset " + (active + 1) + " back to default. The other presets stay as they are."));
		arm(armed);
		addRenderableWidget(new FlatButton(infoX + 8, py + ph - 26, px + pw - infoX - 16, 18, Component.literal("Done"), b -> onClose())
				.style(FlatButton.Style.SELECTED).help("Done", "Closes the menu. Your changes are already saved."));
	}

	// ---- reset ----

	private void arm(int which) {
		armed = which;
		if (resetPage != null) resetPage.style(armed == 1 ? FlatButton.Style.DANGER : FlatButton.Style.PLAIN);
		if (resetPreset != null) resetPreset.style(armed == 2 ? FlatButton.Style.DANGER : FlatButton.Style.PLAIN);
	}

	private String pageResetHelp() {
		return category == 0 ? "Puts every setting of layer " + (selectedLayer + 1) + " back to default."
				: "Puts every setting on the " + CATEGORIES[category] + " page back to default.";
	}

	/** Help text while a reset is red. */
	private String @Nullable [] confirmHelp() {
		if (armed == 1) return new String[] {"Click Again to Reset", pageResetHelp() + "\n\nClick Reset Page again to confirm, or click anywhere else to cancel."};
		if (armed == 2) return new String[] {"Click Again to Reset", "Every setting in preset " + (NimbusConfigFile.activeIndex() + 1)
				+ " goes back to default.\n\nClick Reset Preset again to confirm, or click anywhere else to cancel."};
		return null;
	}

	/** Reset Page: only this category; in Clouds only the selected layer. */
	private static void resetPage(NimbusConfig c) {
		NimbusConfig d = d();
		switch (category) {
			case 0 -> c.layers[selectedLayer] = NimbusConfig.preset(NimbusConfigFile.activeIndex()).layers[selectedLayer];
			case 1 -> {
				c.tintColor = d.tintColor;
				c.alpha = d.alpha;
				c.skyTintStrength = d.skyTintStrength;
				c.nightBrightness = d.nightBrightness;
				c.sunsetTint = d.sunsetTint;
				c.flatShading = d.flatShading;
				c.sunLight = d.sunLight;
				c.rimLight = d.rimLight;
				c.shadeTop = d.shadeTop;
				c.shadeSide = d.shadeSide;
				c.shadeBottom = d.shadeBottom;
				c.verticalShade = d.verticalShade;
				c.skyBlend = d.skyBlend;
			}
			case 2 -> {
				c.outlineEnabled = d.outlineEnabled;
				c.outlineColor = d.outlineColor;
				c.outlineWidth = d.outlineWidth;
				c.outlineGlow = d.outlineGlow;
				c.outlineStrength = d.outlineStrength;
				c.outlineFollowSky = d.outlineFollowSky;
				c.outlineHideInside = d.outlineHideInside;
			}
			case 3 -> {
				c.speed = d.speed;
				c.windDirectionDegrees = d.windDirectionDegrees;
				c.layerSpeedSpread = d.layerSpeedSpread;
				c.layerDirectionSpread = d.layerDirectionSpread;
				c.cloudChange = d.cloudChange;
				c.rainDensityBoost = d.rainDensityBoost;
				c.rainDesaturation = d.rainDesaturation;
			}
			default -> {
				c.renderDistance = d.renderDistance;
				c.shaderMode = d.shaderMode;
				c.useVanillaClouds = d.useVanillaClouds;
			}
		}
	}

	// ---- categories ----

	/** Clouds: shape and size of the selected layer. */
	private void cloudsPage(NimbusConfig c) {
		NimbusConfig.Layer layer = c.layers[selectedLayer];
		NimbusConfig.Layer def = d().layers[selectedLayer];
		boolean others = selectedLayer > 0;
		if (others) {
			toggle("Enabled", layer.enabled, def.enabled, v -> {
				layer.enabled = v;
				rebuildWidgets();
			}, "Shows this cloud layer.");
			if (!layer.enabled) return;
		}
		NimbusConfig.Layer first = c.layers[0];
		linked(others, layer.followCoverage, v -> layer.followCoverage = v,
				"Coverage", 0, 1, others && layer.followCoverage ? first.coverage : layer.coverage, def.coverage, 2, v -> layer.coverage = (float) v,
				"How much of the sky this layer covers. 0.40 means 40% of the sky has clouds.");
		linked(others, layer.followScale, v -> layer.followScale = v,
				"Pattern Size", 4, 48, others && layer.followScale ? first.scale : layer.scale, def.scale, 0, v -> layer.scale = (int) v,
				"Low values make a few big clouds. High values make many small ones.");
		boolean seedFollows = others && layer.followSeed;
		FlatButton seed = FlatButton.of(String.valueOf(seedFollows ? first.seed : layer.seed), b -> {
			layer.seed = (int) (Math.random() * 10000);
			NimbusConfigFile.save();
			rebuildWidgets();
		}).icon("ico_dice", 11, 10);
		seed.active = !seedFollows;
		option("Seed", "Click for a new random cloud pattern. Coverage and size stay the same.",
				others ? link(layer.followSeed, v -> layer.followSeed = v) : null, seed,
				() -> !seedFollows && layer.seed != def.seed, () -> layer.seed = def.seed);
		linked(others, layer.followThickness, v -> layer.followThickness = v,
				"Thickness", 0, 32, others && layer.followThickness ? first.thickness : layer.thickness, def.thickness, 1, v -> layer.thickness = (float) v,
				"How thick the clouds are, in blocks. Vanilla is 4.");
		linked(others, layer.followCellSize, v -> layer.followCellSize = v,
				"Cell Size", 4, 64, others && layer.followCellSize ? first.cellSize : layer.cellSize, def.cellSize, 0, v -> layer.cellSize = (int) v,
				"Width of one cloud cell, in blocks. Vanilla is 12.");
		slider("Height", 64, 320, layer.height, def.height, 1, v -> layer.height = (float) v,
				"Base height of this layer. Vanilla clouds sit at 192.33.");
		slider("Layer Opacity", 0.1, 1, layer.opacity, 1, 2, v -> layer.opacity = (float) v,
				"Opacity of this layer only. 1 matches Opacity in Look, lower values make the layer fainter.");
	}

	private void lookPage(NimbusConfig c) {
		colour("Cloud Color", c.tintColor, d().tintColor, hex -> c.tintColor = hex, () -> c.tintColor, "The color the clouds are tinted with.");
		slider("Opacity", 0.1, 1, c.alpha, d().alpha, 2, v -> c.alpha = (float) v, "1 is fully solid. Vanilla is 0.8.");
		slider("Follow Sky", 0, 1, c.skyTintStrength, d().skyTintStrength, 2, v -> c.skyTintStrength = (float) v,
				"At 1 the clouds darken and change color with the sky, like vanilla. At 0 they keep their own color.");
		slider("Night Brightness", 0, 1, c.nightBrightness, d().nightBrightness, 2, v -> c.nightBrightness = (float) v,
				"Makes clouds brighter at night.");
		slider("Sunset Color", 0, 1, c.sunsetTint, d().sunsetTint, 2, v -> c.sunsetTint = (float) v,
				"Clouds turn orange and red at sunrise and sunset. 0 is off.");
		list.addLabel("Shading");
		toggle("Flat Shading", c.flatShading, d().flatShading, v -> {
			c.flatShading = v;
			rebuildWidgets();
		}, "Every side of the clouds gets the same brightness. Turn it off to set Top, Sides and Bottom yourself.");
		slider("Sunlight", 0, 1, c.sunLight, d().sunLight, 2, v -> c.sunLight = (float) v,
				"The side facing the sun (or the moon at night) gets brighter and the other side darker. It follows the time of day. 0 is off.");
		slider("Sun Glow", 0, 1, c.rimLight, d().rimLight, 2, v -> c.rimLight = (float) v,
				"Clouds in front of the sun or moon light up. The part right in front is brightest and the glow fades out from there. "
				+ "Only in Nimbus Style. 0 is off.");
		if (!c.flatShading) {
			slider("Top", 0, 1, c.shadeTop, d().shadeTop, 2, v -> c.shadeTop = (float) v, "Brightness of the top of the clouds.");
			slider("Sides", 0, 1, c.shadeSide, d().shadeSide, 2, v -> c.shadeSide = (float) v, "Brightness of the four sides.");
			slider("Bottom", 0, 1, c.shadeBottom, d().shadeBottom, 2, v -> c.shadeBottom = (float) v, "Brightness of the bottom of the clouds.");
		}
		slider("Gradient", 0, 1, c.verticalShade, d().verticalShade, 2, v -> c.verticalShade = (float) v,
				"Darkens the cloud base and gets lighter toward the top, as if lit from above. 0 is flat.");
		slider("Sky Blend", 0, 1, c.skyBlend, d().skyBlend, 2, v -> c.skyBlend = (float) v,
				"The cloud base fades into the sky color. Only in Nimbus Style. 0 is off.");
	}

	private void outlinePage(NimbusConfig c) {
		toggle("Outline", c.outlineEnabled, d().outlineEnabled, v -> {
			c.outlineEnabled = v;
			rebuildWidgets();
		}, "Draws a line around the edges of the clouds. Needs Fancy clouds.");
		if (!c.outlineEnabled) return;
		colour("Color", c.outlineColor, d().outlineColor, hex -> c.outlineColor = hex, () -> c.outlineColor, "Color of the outline.");
		slider("Width", 0.1, 3, c.outlineWidth, d().outlineWidth, 2, v -> c.outlineWidth = (float) v, "Outline width, in blocks.");
		toggle("Glow", c.outlineGlow, d().outlineGlow, v -> {
			c.outlineGlow = v;
			if (!v) c.outlineStrength = Math.min(1f, c.outlineStrength);
			rebuildWidgets();
		}, "Adds the outline on top of the sky, so it can be brighter than the clouds. Dark colors don't show in this mode.");
		int maxStrength = c.outlineGlow ? 3 : 1;
		slider("Strength", 0, maxStrength, Math.min(maxStrength, c.outlineStrength), d().outlineStrength, 2, v -> c.outlineStrength = (float) v,
				c.outlineGlow ? "How much glow is added. 0 hides it, above 1 gets brighter."
						: "1 is the full outline color. Lower values fade it into the cloud color.");
		toggle("Darken at Night", c.outlineFollowSky, d().outlineFollowSky, v -> c.outlineFollowSky = v,
				"The outline gets darker at night and in rain, like the clouds.");
		toggle("Hide Inside Clouds", c.outlineHideInside, d().outlineHideInside, v -> c.outlineHideInside = v,
				"Hides the outline while you're inside a cloud. When off, the screen fills with the outline color as you touch a cloud.");
	}

	private void motionPage(NimbusConfig c) {
		slider("Speed", 0, 5, c.speed, d().speed, 2, v -> c.speed = (float) v, "How fast the clouds move. Vanilla clouds are about 0.4.");
		slider("Wind Direction", 0, 359, c.windDirectionDegrees, d().windDirectionDegrees, 0, v -> c.windDirectionDegrees = (int) v,
				"The direction clouds move in, in degrees.");
		slider("Cloud Change", 0, 20, c.cloudChange, d().cloudChange, 1, v -> c.cloudChange = (float) v,
				"Clouds slowly change shape on their own: some grow, some shrink and new ones form in empty sky. "
				+ "The amount of cloud always stays at Coverage. At 1 the whole sky changes about once a Minecraft day (20 minutes), "
				+ "at 20 about once a minute. Preview's Speed speeds it up too. 0 is off.");
		// Per-layer differences only matter with more than one layer on.
		if (c.layers[1].enabled || c.layers[2].enabled || c.layers[3].enabled) {
			slider("Speed Spread", 0, 3, c.layerSpeedSpread, d().layerSpeedSpread, 2, v -> c.layerSpeedSpread = (float) v,
					"Higher layers move faster. Layer n moves (1 + n × value) times as fast. 0 keeps them all the same.");
			slider("Direction Spread", -90, 90, c.layerDirectionSpread, d().layerDirectionSpread, 0, v -> c.layerDirectionSpread = (float) v,
					"Each layer turns this many degrees away from the layer below it.");
		}
		list.addLabel("When It Rains");
		slider("More Clouds", 0, 1, c.rainDensityBoost, d().rainDensityBoost, 2, v -> c.rainDensityBoost = (float) v,
				"Every layer gets more coverage in rain, so the clouds grow and merge.");
		slider("Gray Out", 0, 1, c.rainDesaturation, d().rainDesaturation, 2, v -> c.rainDesaturation = (float) v,
				"Cloud color fades to gray in rain.");
	}

	private void systemPage(NimbusConfig c) {
		slider("Render Distance", 8, 96, c.renderDistance, d().renderDistance, 0, v -> c.renderDistance = (int) v,
				"How far away clouds are drawn, in cells. Higher values cost more performance.");
		NimbusConfig.ShaderMode[] modes = NimbusConfig.ShaderMode.values();
		FlatButton mode = FlatButton.of(modeName(c.shaderMode), b -> {
			c.shaderMode = modes[(c.shaderMode.ordinal() + 1) % modes.length];
			NimbusConfigFile.save();
			b.setMessage(Component.literal(modeName(c.shaderMode)));
		});
		option("With Shaders", "What Nimbus does while a shader pack is on. Nimbus Style keeps the Nimbus colors, gradient and outline, "
				+ "but the shader's lighting and fog don't reach the clouds. Shader Colors keeps the Nimbus shape and takes the colors "
				+ "from the shader pack, without the outline. Vanilla Clouds turns Nimbus off.",
				null, mode, () -> c.shaderMode != d().shaderMode, () -> c.shaderMode = d().shaderMode);
		toggle("Vanilla Clouds", c.useVanillaClouds, d().useVanillaClouds, v -> c.useVanillaClouds = v,
				"Turns Nimbus off and shows the normal Minecraft clouds. Your Nimbus settings are kept. "
				+ "While Nimbus is on, Distant Horizons clouds are hidden so the sky doesn't get two sets of clouds.");
		toggle("Hover Sounds", NimbusConfigFile.get().hoverSounds, true, v -> NimbusConfigFile.get().hoverSounds = v,
				"A soft tick when the mouse moves onto a button in this menu. Clicks always make a sound. For every preset.");
	}

	private static String modeName(NimbusConfig.ShaderMode mode) {
		return switch (mode) {
			case NIMBUS -> "Nimbus Style";
			case SHADERPACK -> "Shader Colors";
			case VANILLA -> "Vanilla Clouds";
		};
	}

	// ---- row builders ----

	private void slider(String label, double min, double max, double value, double def, int decimals, DoubleConsumer set, String help) {
		linked(false, false, v -> {
		}, label, min, max, value, def, decimals, set, help);
	}

	/** Slider; on layers 2-4 with a "1" button: on = follow Layer 1 (the slider shows its value, locked). */
	private void linked(boolean show, boolean follows, Consumer<Boolean> setFollows, String label, double min, double max,
			double value, double def, int decimals, DoubleConsumer set, String help) {
		NimbusSlider s = new NimbusSlider("", min, max, value, decimals, v -> {
			set.accept(v);
			NimbusConfigFile.save();
		});
		s.active = !(show && follows);
		option(label, help, show ? link(follows, setFollows) : null, s, () -> s.active && Math.abs(s.current() - def) > 1e-4, () -> set.accept(def));
	}

	/** The "1" button: this setting follows Layer 1. */
	private FlatButton link(boolean follows, Consumer<Boolean> setFollows) {
		return FlatButton.of("1", b -> {
			setFollows.accept(!follows);
			NimbusConfigFile.save();
			rebuildWidgets();
		}).style(follows ? FlatButton.Style.SELECTED : FlatButton.Style.PLAIN)
				.help("Follow Layer 1", follows ? "This value follows Layer 1. Click to set it yourself." : "Click to use the value from Layer 1.");
	}

	private void toggle(String label, boolean value, boolean def, Consumer<Boolean> set, String help) {
		boolean[] on = {value};
		FlatButton button = FlatButton.of(value ? "On" : "Off", b -> {
			on[0] = !on[0];
			set.accept(on[0]);
			NimbusConfigFile.save();
			b.setMessage(Component.literal(on[0] ? "On" : "Off"));
			((FlatButton) b).style(on[0] ? FlatButton.Style.SELECTED : FlatButton.Style.PLAIN);
		}).style(value ? FlatButton.Style.SELECTED : FlatButton.Style.PLAIN);
		option(label, help, null, button, () -> on[0] != def, () -> set.accept(def));
	}

	private void colour(String label, String value, String def, Consumer<String> set, Supplier<String> current, String help) {
		int rgb;
		try {
			rgb = Integer.parseInt(value.replace("#", ""), 16);
		} catch (NumberFormatException e) {
			rgb = 0xFFFFFF;
		}
		FlatButton button = new FlatButton(0, 0, 60, 18, Component.literal(value),
				b -> minecraft.gui.setScreen(new NimbusColorScreen(this, current.get(), hex -> {
					set.accept(hex);
					NimbusConfigFile.save();
				})));
		button.swatch = rgb & 0xFFFFFF;
		option(label, help, null, button, () -> !Objects.equals(current.get(), def), () -> set.accept(def));
	}

	private void option(String label, String help, @Nullable AbstractWidget left, AbstractWidget widget, BooleanSupplier changed, Runnable reset) {
		list.addOption(label, help, left, widget, changed, () -> {
			reset.run();
			NimbusConfigFile.save();
			rebuildWidgets();
		});
	}

	// ---- input ----

	@Override
	public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
		// Any click other than on the red reset itself cancels it.
		FlatButton armedButton = armed == 1 ? resetPage : armed == 2 ? resetPreset : null;
		if (armedButton != null && !armedButton.isMouseOver(event.x(), event.y())) arm(0);
		if (event.button() == 1 && list != null && list.rightClick(event.x(), event.y())) return true;
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (list != null && list.isEditing()) {
			// Enter/Esc/digits go to the number box, not the screen (Esc doesn't close it).
			return list.keyPressed(event) || super.keyPressed(event);
		}
		if (NimbusKeybinds.openConfig().matches(event)) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	// ---- drawing ----

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		NimbusTheme.load();
		// Live preview: the menu fades while a slider is dragged.
		float target = NimbusSlider.dragged != null ? 0f : 1f;
		NimbusTheme.fade += (target - NimbusTheme.fade) * 0.35f;
		if (Math.abs(target - NimbusTheme.fade) < 0.02f) NimbusTheme.fade = target;
		if (NimbusTheme.hidden()) return;
		NimbusTheme.box(g, px, py, px + pw, py + ph, NimbusTheme.PANEL, NimbusTheme.LINE);
		g.fill(px + 1, py + 1, catX, py + ph - 1, NimbusTheme.c(NimbusTheme.RAIL));
		for (int x : new int[] {catX, midX, infoX}) {
			g.fill(x, py + 1, x + 1, py + ph - 1, NimbusTheme.c(NimbusTheme.LINE));
		}
		g.fill(px + 4, py + 25, catX - 4, py + 26, NimbusTheme.c(NimbusTheme.LINE));
		NimbusTheme.image(g, NimbusTheme.dark() ? "logo_wide_dark" : "logo_wide", catX + (CAT - 71) / 2, py + 7, 71, 15);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		super.extractRenderState(g, mouseX, mouseY, a);
		if (NimbusTheme.hidden()) return;
		// Right column: help for the hovered item, or the open category.
		String[] help = confirmHelp();
		if (help == null && list != null) help = list.helpAt(mouseX, mouseY);
		if (help == null) {
			for (GuiEventListener child : children()) {
				if (child instanceof FlatButton b && b.visible && b.isMouseOver(mouseX, mouseY) && !b.helpTitle.isEmpty()) {
					help = new String[] {b.helpTitle, b.helpText};
				}
			}
		}
		if (help == null) help = new String[] {CATEGORIES[category], CATEGORY_HELP[category]};
		int x = infoX + 8, w = px + pw - infoX - 16, y = py + 10;
		int titleColor = armed != 0 ? NimbusTheme.RED : NimbusTheme.TEXT;
		for (FormattedCharSequence line : font.split(Component.literal(help[0]).withStyle(s -> s.withBold(true)), w)) {
			g.text(font, line, x, y, NimbusTheme.c(titleColor), false);
			y += 10;
		}
		y += 4;
		for (String para : help[1].split("\n")) {
			if (para.isEmpty()) {
				y += 5;
				continue;
			}
			for (FormattedCharSequence line : font.split(Component.literal(para), w)) {
				if (y > py + ph - 64) return;
				g.text(font, line, x, y, NimbusTheme.c(NimbusTheme.SUB), false);
				y += 10;
			}
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void removed() {
		NimbusSlider.dragged = null;
		NimbusTheme.fade = 1f;
		armed = 0;
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}
}
