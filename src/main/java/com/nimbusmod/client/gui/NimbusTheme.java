package com.nimbusmod.client.gui;

import com.nimbusmod.client.NimbusClient;
import com.nimbusmod.client.config.NimbusConfigFile;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

/** GUI colours (light and dark) and drawing helpers. Every colour goes through c() so the menu can fade. */
final class NimbusTheme {
	// panel, rail, plate, line, text, sub, accent, track, onAccent, foot, edge, accentFoot, hover
	private static final int[] LIGHT = {0xFFEEF3F8, 0xFFE4ECF3, 0xFFF7FAFC, 0xFFC9D6E2, 0xFF2F4659, 0xFF6E8396, 0xFF5E9FD3, 0xFFD3DEE8, 0xFFFFFFFF,
			0xFFCBD8E4, 0xFFA9BDD0, 0xFF3F78A8, 0xFFE6F0F9};
	private static final int[] DARK = {0xFF1B2027, 0xFF171C22, 0xFF2A323C, 0xFF313B47, 0xFFC6D2DE, 0xFF8494A4, 0xFF4B86B8, 0xFF2C343E, 0xFFEEF3F8,
			0xFF141920, 0xFF0E1217, 0xFF2C5578, 0xFF33404E};
	/** Reset waiting for its second click. Same in both themes. */
	static final int RED = 0xFFD9605A;
	static final int RED_FOOT = 0xFFA8443F;

	static int PANEL, RAIL, PLATE, LINE, TEXT, SUB, ACCENT, TRACK, ON_ACCENT, FOOT, EDGE, ACCENT_FOOT, HOVER;

	/** 1 = menu fully shown, 0 = hidden (Live preview). */
	static float fade = 1f;
	/** Drawing the Live row: numbers get a shadow. */
	static boolean live;

	private NimbusTheme() {
	}

	static boolean dark() {
		return NimbusConfigFile.get().darkGui;
	}

	/** Called at the start of each frame. */
	static void load() {
		int[] p = dark() ? DARK : LIGHT;
		PANEL = p[0];
		RAIL = p[1];
		PLATE = p[2];
		LINE = p[3];
		TEXT = p[4];
		SUB = p[5];
		ACCENT = p[6];
		TRACK = p[7];
		ON_ACCENT = p[8];
		FOOT = p[9];
		EDGE = p[10];
		ACCENT_FOOT = p[11];
		HOVER = p[12];
	}

	/** Flat 3D button: border, face and a 2 px darker foot. Pressed: the face drops 1 px. */
	static void plate(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int fill, int foot, int edge, boolean pressed) {
		if (hidden()) return;
		g.fill(x0, y0, x1, y1, c(edge));
		int top = y0 + 1 + (pressed ? 1 : 0);
		g.fill(x0 + 1, top, x1 - 1, y1 - 3, c(fill));
		g.fill(x0 + 1, y1 - 3, x1 - 1, y1 - 1, c(foot));
		if (pressed) g.fill(x0 + 1, y1 - 3, x1 - 1, y1 - 2, c(fill));
	}

	/** How far the face drops when pressed. */
	static int dip(boolean pressed) {
		return pressed ? 1 : 0;
	}

	/** Text that never overflows: cut with "…", scrolls while hovered. */
	static void fit(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, String text, int x, int y, int width, int color, boolean moving,
			boolean shadow) {
		if (hidden() || width <= 0) return;
		int w = font.width(text);
		if (w <= width) {
			g.text(font, text, x, y, c(color), shadow);
			return;
		}
		if (moving) {
			int extra = w - width;
			double t = (System.currentTimeMillis() % 4000L) / 4000.0;
			double phase = t < 0.5 ? t * 2 : 2 - t * 2;
			int off = (int) Math.round(Mth.clamp(phase * 1.4 - 0.2, 0, 1) * extra);
			g.enableScissor(x, y - 1, x + width, y + 9);
			g.text(font, text, x - off, y, c(color), shadow);
			g.disableScissor();
			return;
		}
		String cut = font.plainSubstrByWidth(text, width - font.width("…")) + "…";
		g.text(font, cut, x, y, c(color), shadow);
	}

	/** Colour with alpha times {@link #fade}. */
	static int c(int color) {
		return ARGB.color(Mth.floor(ARGB.alpha(color) * fade), color);
	}

	static boolean hidden() {
		return fade < 0.04f;
	}

	static void box(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int fill, int line) {
		if (hidden()) return;
		g.fill(x0, y0, x1, y1, c(line));
		g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, c(fill));
	}

	static Identifier tex(String name) {
		return Identifier.fromNamespaceAndPath(NimbusClient.MOD_ID, "textures/gui/" + name + ".png");
	}

	static void image(GuiGraphicsExtractor g, String name, int x, int y, int w, int h) {
		if (hidden()) return;
		g.blit(RenderPipelines.GUI_TEXTURED, tex(name), x, y, 0, 0, w, h, w, h, ARGB.white(fade));
	}
}
