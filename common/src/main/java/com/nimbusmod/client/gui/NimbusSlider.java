package com.nimbusmod.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.Locale;
import java.util.function.DoubleConsumer;

import org.jspecify.annotations.Nullable;

/** Slider over a setting's real range. Right-click to type a number. */
class NimbusSlider extends AbstractSliderButton {
	/** Text before the value; empty = value only. */
	private final String label;
	private final double min;
	private final double max;
	private final int decimals;
	private final DoubleConsumer onChange;
	private Runnable onRightClick = () -> {
	};
	/** The slider being dragged (Live preview fades everything else). */
	static @Nullable NimbusSlider dragged;

	NimbusSlider(String label, double min, double max, double initial, int decimals, DoubleConsumer onChange) {
		super(0, 0, 100, 20, Component.empty(), Mth.clamp((initial - min) / (max - min), 0.0, 1.0));
		this.label = label;
		this.min = min;
		this.max = max;
		this.decimals = decimals;
		this.onChange = onChange;
		this.updateMessage();
	}

	void onRightClick(Runnable listener) {
		this.onRightClick = listener;
	}

	/** Typed value: move the handle and save. */
	void set(double v) {
		this.value = Mth.clamp((v - this.min) / (this.max - this.min), 0.0, 1.0);
		this.updateMessage();
		this.onChange.accept(v);
	}

	double current() {
		double scale = Math.pow(10, this.decimals);
		return Math.round(Mth.lerp(this.value, this.min, this.max) * scale) / scale;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (this.active && event.button() == 1 && this.isMouseOver(event.x(), event.y())) {
			this.onRightClick.run();
			return true;
		}
		if (!this.active && this.visible && event.button() == 0 && this.isHovered()) { // locked (follows Layer 1)
			NimbusSounds.refuse();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		super.onClick(event, doubleClick);
		if (this.active) dragged = this;
	}

	@Override
	public void onRelease(MouseButtonEvent event) {
		super.onRelease(event);
		if (dragged == this) dragged = null;
	}

	/** Flat: optional label, thin track, value on the right. */
	@Override
	public void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		if (NimbusTheme.hidden()) return;
		var font = Minecraft.getInstance().font;
		int x0 = this.getX(), y0 = this.getY(), x1 = x0 + this.width, cy = y0 + this.height / 2;
		boolean hover = this.active && (this.isHovered() || dragged == this);
		String number = this.format(this.current());
		int textX = x0;
		if (!this.label.isEmpty()) {
			g.text(font, this.label, x0, cy - 4, NimbusTheme.c(NimbusTheme.TEXT), false);
			textX = x0 + 40;
		}
		int numW = Math.max(font.width(number), 24);
		int t0 = textX, t1 = x1 - numW - 6;
		int fill = t0 + (int) Math.round(this.value * (t1 - t0));
		g.fill(t0, cy - 2, t1, cy + 2, NimbusTheme.c(NimbusTheme.TRACK));
		g.fill(t0, cy - 2, fill, cy + 2, NimbusTheme.c(this.active ? NimbusTheme.ACCENT : NimbusTheme.LINE));
		if (hover) {
			int k = Math.min(Math.max(fill, t0 + 2), t1 - 2);
			g.fill(k - 2, cy - 5, k + 2, cy + 5, NimbusTheme.c(NimbusTheme.ACCENT));
		}
		if (NimbusTheme.live) {
			g.text(font, number, x1 - font.width(number), cy - 4, 0xFFFFFFFF, true);
		} else {
			g.text(font, number, x1 - font.width(number), cy - 4, NimbusTheme.c(this.active ? NimbusTheme.SUB : NimbusTheme.LINE), false);
		}
		this.handleCursor(g);
	}

	@Override
	protected void updateMessage() {
		this.setMessage(Component.literal((this.label.isEmpty() ? "" : this.label + ": ") + this.format(this.current())));
	}

	@Override
	protected void applyValue() {
		this.onChange.accept(this.current());
	}

	String format(double v) {
		return String.format(Locale.ROOT, "%." + this.decimals + "f", v);
	}

	/** Whole numbers only: the text box refuses a decimal point. */
	boolean whole() {
		return this.decimals == 0;
	}

	boolean inRange(double v) {
		return v >= Math.min(this.min, this.max) && v <= Math.max(this.min, this.max);
	}
}
