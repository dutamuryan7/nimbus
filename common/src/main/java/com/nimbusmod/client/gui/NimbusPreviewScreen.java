package com.nimbusmod.client.gui;

import java.util.Locale;

import com.nimbusmod.client.NimbusKeybinds;
import com.nimbusmod.client.NimbusPreview;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Preview: the menu hides, leaving one bar (time, rain, speed). Drag to look around, Esc goes back. */
class NimbusPreviewScreen extends Screen {
	private static final int[] SPEEDS = {1, 4, 16};
	private static final int BAR_W = 308;
	private static final int BAR_H = 28;

	private final Screen parent;
	private final float yRot, xRot;
	private final boolean hidHud;
	private boolean looking;
	private int barX, barY;

	NimbusPreviewScreen(Screen parent) {
		super(Component.literal("Nimbus Preview"));
		this.parent = parent;
		var mc = net.minecraft.client.Minecraft.getInstance();
		var player = mc.player;
		this.yRot = player != null ? player.getYRot() : 0f;
		this.xRot = player != null ? player.getXRot() : 0f;
		if (mc.level != null && !NimbusPreview.active) {
			NimbusPreview.timeOfDay = (int) Math.floorMod(mc.level.getDefaultClockTime(), 24000L);
			float realRain = mc.level.getRainLevel(1f);
			NimbusPreview.rain = realRain > 0.5f;
			NimbusPreview.startRain(realRain);
			NimbusPreview.speed = 1;
		}
		NimbusPreview.active = true;
		this.hidHud = !mc.gui.hud.isHidden();
		if (this.hidHud) mc.gui.hud.toggle();
	}

	@Override
	protected void init() {
		NimbusTheme.load();
		NimbusTheme.fade = 1f;
		barX = (width - BAR_W) / 2;
		barY = height - BAR_H - 10;
		int y = barY + 6;
		// Hours 0..24 (tick 0 = 06:00).
		double hour = (NimbusPreview.timeOfDay / 1000.0 + 6.0) % 24.0;
		NimbusSlider time = new NimbusSlider("", 0, 24, hour, 2, v -> NimbusPreview.timeOfDay = (int) Math.floorMod(Math.round((v - 6.0) * 1000.0), 24000L)) {
			@Override
			String format(double v) {
				int minutes = (int) Math.round(v * 60) % (24 * 60);
				return String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60);
			}
		};
		time.setRectangle(124, 16, barX + 36, y);
		addRenderableWidget(time);

		addRenderableWidget(new FlatButton(barX + 196, y - 1, 34, 18, Component.literal(NimbusPreview.rain ? "On" : "Off"), b -> {
			NimbusPreview.rain = !NimbusPreview.rain;
			b.setMessage(Component.literal(NimbusPreview.rain ? "On" : "Off"));
			((FlatButton) b).style(NimbusPreview.rain ? FlatButton.Style.SELECTED : FlatButton.Style.PLAIN);
		}).style(NimbusPreview.rain ? FlatButton.Style.SELECTED : FlatButton.Style.PLAIN));

		addRenderableWidget(new FlatButton(barX + 270, y - 1, 30, 18, Component.literal(NimbusPreview.speed + "x"), b -> {
			int next = SPEEDS[0];
			for (int i = 0; i < SPEEDS.length; i++) {
				if (SPEEDS[i] == NimbusPreview.speed) next = SPEEDS[(i + 1) % SPEEDS.length];
			}
			NimbusPreview.speed = next;
			b.setMessage(Component.literal(next + "x"));
		}));
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) return true;
		looking = !overBar(event.x(), event.y());
		return looking;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (looking && minecraft.player != null) {
			minecraft.player.turn(dx * 4.0, dy * 4.0);
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		looking = false;
		return super.mouseReleased(event);
	}

	private boolean overBar(double x, double y) {
		return x >= barX && x < barX + BAR_W && y >= barY && y < barY + BAR_H;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (NimbusKeybinds.openConfig().matches(event)) {
			minecraft.gui.setScreen(null);
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		NimbusTheme.load();
		NimbusTheme.box(g, barX, barY, barX + BAR_W, barY + BAR_H, NimbusTheme.PANEL, NimbusTheme.LINE);
		int ty = barY + 10;
		g.text(font, "Time", barX + 8, ty, NimbusTheme.TEXT, false);
		g.text(font, "Rain", barX + 170, ty, NimbusTheme.TEXT, false);
		g.text(font, "Speed", barX + 236, ty, NimbusTheme.TEXT, false);
		String hint = "Drag to look around. Esc to go back.";
		g.text(font, hint, (width - font.width(hint)) / 2, barY - 12, 0xFFFFFFFF, true);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void removed() {
		NimbusPreview.active = false;
		var player = minecraft.player;
		if (player != null) {
			player.setYRot(yRot);
			player.setXRot(xRot);
			player.yRotO = yRot;
			player.xRotO = xRot;
		}
		if (hidHud && minecraft.gui.hud.isHidden()) minecraft.gui.hud.toggle();
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}
}
