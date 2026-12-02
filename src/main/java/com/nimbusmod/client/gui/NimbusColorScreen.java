package com.nimbusmod.client.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** Simple colour picker: RGB sliders, hex box and a swatch. */
class NimbusColorScreen extends Screen {
	private final Screen parent;
	private final Consumer<String> onDone;
	private int r;
	private int g;
	private int b;
	private EditBox hex;
	private boolean syncing;

	NimbusColorScreen(Screen parent, String initial, Consumer<String> onDone) {
		super(Component.literal("Pick a Color"));
		this.parent = parent;
		this.onDone = onDone;
		int rgb = parse(initial);
		this.r = (rgb >> 16) & 0xFF;
		this.g = (rgb >> 8) & 0xFF;
		this.b = rgb & 0xFF;
	}

	@Override
	protected void init() {
		NimbusTheme.load();
		NimbusTheme.fade = 1f;
		int x = this.width / 2 - 100;
		int y = this.height / 2 - 60;
		this.addRenderableWidget(this.slider("Red", this.r, v -> this.r = v)).setPosition(x, y);
		this.addRenderableWidget(this.slider("Green", this.g, v -> this.g = v)).setPosition(x, y + 24);
		this.addRenderableWidget(this.slider("Blue", this.b, v -> this.b = v)).setPosition(x, y + 48);
		this.hex = new EditBox(this.font, x, y + 76, 120, 20, Component.literal("Hex"));
		this.hex.setMaxLength(7);
		this.hex.setValue(this.hexString());
		this.hex.setResponder(text -> {
			if (this.syncing) {
				return;
			}
			String t = text.startsWith("#") ? text.substring(1) : text;
			if (t.length() != 6) {
				return;
			}
			try {
				int rgb = Integer.parseInt(t, 16);
				this.r = (rgb >> 16) & 0xFF;
				this.g = (rgb >> 8) & 0xFF;
				this.b = rgb & 0xFF;
				this.rebuildWidgets();
			} catch (NumberFormatException ignored) {
			}
		});
		this.addRenderableWidget(this.hex);
		this.addRenderableWidget(new FlatButton(x, y + 108, 98, 18, Component.literal("Done"), btn -> {
			this.onDone.accept(this.hexString());
			this.minecraft.gui.setScreen(this.parent);
		}).style(FlatButton.Style.SELECTED));
		this.addRenderableWidget(new FlatButton(x + 102, y + 108, 98, 18, Component.literal("Cancel"),
				btn -> this.minecraft.gui.setScreen(this.parent)));
	}

	private NimbusSlider slider(String label, int value, IntConsumer set) {
		NimbusSlider s = new NimbusSlider(label, 0, 255, value, 0, v -> {
			set.accept((int) v);
			if (this.hex != null) {
				this.syncing = true;
				this.hex.setValue(this.hexString());
				this.syncing = false;
			}
		});
		s.setRectangle(200, 16, 0, 0);
		return s;
	}

	private String hexString() {
		return String.format(Locale.ROOT, "#%02X%02X%02X", this.r, this.g, this.b);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		NimbusTheme.load();
		int cx = this.width / 2, cy = this.height / 2;
		NimbusTheme.box(graphics, cx - 112, cy - 96, cx + 112, cy + 78, NimbusTheme.PANEL, NimbusTheme.LINE);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		super.extractRenderState(graphics, mouseX, mouseY, a);
		graphics.text(this.font, this.title, this.width / 2 - 100, this.height / 2 - 84, NimbusTheme.TEXT, false);
		int x = this.width / 2 + 28;
		int y = this.height / 2 + 16;
		NimbusTheme.box(graphics, x - 1, y - 1, x + 73, y + 21, 0xFF000000 | (this.r << 16) | (this.g << 8) | this.b, NimbusTheme.LINE);
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(this.parent);
	}

	private static int parse(String hex) {
		try {
			return Integer.parseInt(hex.replace("#", ""), 16);
		} catch (NumberFormatException e) {
			return 0xFFFFFF;
		}
	}
}
