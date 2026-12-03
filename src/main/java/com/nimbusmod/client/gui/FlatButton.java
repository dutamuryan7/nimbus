package com.nimbusmod.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Nimbus button. Its help text shows in the right column on hover, instead of a tooltip. */
class FlatButton extends Button {
	enum Style {
		/** Normal. */
		PLAIN,
		/** Selected / on: accent fill, white text. */
		SELECTED,
		/** Waiting for a second click (reset): red. */
		DANGER,
		/** Icon only, plate on hover. */
		ICON
	}

	Style style = Style.PLAIN;
	@Nullable String icon;
	int iconW = 12;
	int iconH = 12;
	/** Colour swatch left of the text (RGB), -1 = none. */
	int swatch = -1;
	/** Faded text (a layer that is off). */
	boolean dim;
	String helpTitle = "";
	String helpText = "";

	FlatButton(int x, int y, int w, int h, Component label, OnPress onPress) {
		super(x, y, w, h, label, onPress, DEFAULT_NARRATION);
	}

	static FlatButton of(String label, OnPress onPress) {
		return new FlatButton(0, 0, 60, 18, Component.literal(label), onPress);
	}

	FlatButton style(Style style) {
		this.style = style;
		return this;
	}

	FlatButton icon(String icon, int w, int h) {
		this.icon = icon;
		this.iconW = w;
		this.iconH = h;
		return this;
	}

	FlatButton help(String title, String text) {
		this.helpTitle = title;
		this.helpText = text;
		return this;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (!active && visible && event.button() == 0 && isHovered()) {
			NimbusSounds.refuse();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		if (NimbusTheme.hidden()) return;
		Minecraft mc = Minecraft.getInstance();
		int x0 = getX(), y0 = getY(), x1 = x0 + width, y1 = y0 + height;
		boolean hover = isHovered() && active;
		if (hover) NimbusSounds.hover(x0, y0);
		boolean pressed = hover && mc.mouseHandler.isLeftPressed();
		int text;
		switch (style) {
			case SELECTED -> {
				NimbusTheme.plate(g, x0, y0, x1, y1, NimbusTheme.ACCENT, NimbusTheme.ACCENT_FOOT, NimbusTheme.ACCENT_FOOT, pressed);
				text = NimbusTheme.ON_ACCENT;
			}
			case DANGER -> {
				NimbusTheme.plate(g, x0, y0, x1, y1, NimbusTheme.RED, NimbusTheme.RED_FOOT, NimbusTheme.RED_FOOT, pressed);
				text = 0xFFFFFFFF;
			}
			case ICON -> {
				if (hover) NimbusTheme.plate(g, x0, y0, x1, y1, NimbusTheme.HOVER, NimbusTheme.FOOT, NimbusTheme.EDGE, pressed);
				text = NimbusTheme.TEXT;
			}
			default -> {
				NimbusTheme.plate(g, x0, y0, x1, y1, hover ? NimbusTheme.HOVER : NimbusTheme.PLATE, NimbusTheme.FOOT,
						hover ? NimbusTheme.ACCENT : NimbusTheme.EDGE, pressed);
				text = active && !dim ? NimbusTheme.TEXT : NimbusTheme.SUB;
			}
		}
		Font font = mc.font;
		String msg = getMessage().getString();
		int faceTop = y0 + 1 + NimbusTheme.dip(pressed);
		int faceH = height - 4;
		int iw = icon != null ? iconW : swatch >= 0 ? 8 : 0;
		int gap = iw > 0 && !msg.isEmpty() ? 4 : 0;
		int room = width - 8 - iw - gap;
		int tw = Math.min(font.width(msg), Math.max(room, 0));
		int left = x0 + (width - iw - gap - tw) / 2;
		if (icon != null) {
			NimbusTheme.image(g, icon, left, faceTop + (faceH - iconH) / 2, iconW, iconH);
		} else if (swatch >= 0) {
			int sy = faceTop + (faceH - 8) / 2;
			NimbusTheme.box(g, left, sy, left + 8, sy + 8, 0xFF000000 | swatch, NimbusTheme.EDGE);
		}
		if (!msg.isEmpty()) {
			// Minecraft text has 1 px of empty space under the letters.
			NimbusTheme.fit(g, font, msg, left + iw + gap, faceTop + (faceH - 8) / 2 + 1, room, text, hover, false);
		}
	}
}
