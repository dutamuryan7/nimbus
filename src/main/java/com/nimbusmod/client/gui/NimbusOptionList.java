package com.nimbusmod.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Middle column: section headers and option rows. Reset only shows when a value differs from its default. */
class NimbusOptionList extends ContainerObjectSelectionList<NimbusOptionList.Row> {
	private static final int RESET_WIDTH = 14;
	private static final int LEFT_WIDTH = 14;
	private static final int ROW_H = 16;
	private static final int ERROR_COLOR = 0xFFE05555;
	private final int rowWidth;
	/** Name column width. */
	final int labelWidth;
	/** Some row has a "1" button: every row keeps room for it so the sliders line up. */
	private boolean leftColumn;

	NimbusOptionList(Minecraft minecraft, int rowWidth, int height, int y) {
		super(minecraft, rowWidth + 8, height, y, 20);
		this.rowWidth = rowWidth;
		this.labelWidth = Math.max(70, Math.min(96, rowWidth * 2 / 5));
	}

	void addLabel(String label) {
		this.addEntry(new LabelRow(label));
	}

	void addOption(String label, String help, @Nullable AbstractWidget left, AbstractWidget widget, BooleanSupplier changed, Runnable onReset) {
		this.leftColumn |= left != null;
		this.addEntry(new OptionRow(this, label, help, left, widget, changed, onReset));
	}

	/** {title, help} of the row under the mouse, or null. */
	String @Nullable [] helpAt(double mouseX, double mouseY) {
		if (!this.isMouseOver(mouseX, mouseY)) return null;
		if (this.getEntryAtPosition(mouseX, mouseY) instanceof OptionRow row) {
			if (row.left instanceof FlatButton b && b.isMouseOver(mouseX, mouseY)) return new String[] {b.helpTitle, b.helpText};
			if (row.reset.visible && row.reset.isMouseOver(mouseX, mouseY)) return new String[] {"Reset", "Put " + row.label.getString() + " back to its default value."};
			String help = row.help;
			if (row.widget instanceof NimbusSlider && row.widget.active) help += "\n\nRight-click the slider to type a value.";
			return new String[] {row.label.getString(), help};
		}
		return null;
	}

	@Override
	protected void extractScrollbar(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		if (!this.scrollable() || NimbusTheme.hidden()) return;
		int x = this.scrollBarX() + 2;
		graphics.fill(x, this.getY(), x + 2, this.getBottom(), NimbusTheme.c(NimbusTheme.TRACK));
		int y = this.scrollBarY();
		graphics.fill(x, y, x + 2, y + this.scrollerHeight(), NimbusTheme.c(NimbusTheme.ACCENT));
	}

	/** Right-click on a slider opens the number box (called by the screen; the list doesn't pass right clicks on). */
	boolean rightClick(double mouseX, double mouseY) {
		for (Row row : this.children()) {
			if (row instanceof OptionRow option && option.widget instanceof NimbusSlider slider && slider.active
					&& slider.isMouseOver(mouseX, mouseY) && option.editBox == null) {
				option.startEdit(slider);
				return true;
			}
		}
		return false;
	}

	/** True while the number box is open. */
	boolean isEditing() {
		for (Row row : this.children()) {
			if (row instanceof OptionRow option && option.editBox != null) {
				return true;
			}
		}
		return false;
	}

	@Override
	public int getRowWidth() {
		return this.rowWidth;
	}

	@Override
	public int getRowLeft() {
		return this.getX();
	}

	@Override
	protected int scrollBarX() {
		return this.getX() + this.rowWidth + 2;
	}

	@Override
	protected void extractListBackground(GuiGraphicsExtractor graphics) {
	}

	@Override
	protected void extractListSeparators(GuiGraphicsExtractor graphics) {
	}

	abstract static class Row extends ContainerObjectSelectionList.Entry<Row> {
	}

	private static final class LabelRow extends Row {
		private final Component text;

		LabelRow(String text) {
			this.text = Component.literal(text);
		}

		@Override
		public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float a) {
			if (NimbusTheme.hidden()) return;
			var font = Minecraft.getInstance().font;
			int y = this.getY() + 8;
			graphics.text(font, this.text, this.getX(), y, NimbusTheme.c(NimbusTheme.SUB), false);
			int lx = this.getX() + font.width(this.text) + 6;
			graphics.fill(lx, y + 4, this.getX() + this.getWidth(), y + 5, NimbusTheme.c(NimbusTheme.LINE));
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return List.of();
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return List.of();
		}
	}

	private static final class OptionRow extends Row {
		private final NimbusOptionList list;
		private final Component label;
		private final String help;
		private final @Nullable AbstractWidget left;
		private final AbstractWidget widget;
		private final BooleanSupplier changed;
		private final FlatButton reset;
		/** Number box that stands in for the slider while typing. */
		private @Nullable EditBox editBox;
		private boolean editValid;

		OptionRow(NimbusOptionList list, String label, String help, @Nullable AbstractWidget left, AbstractWidget widget, BooleanSupplier changed,
				Runnable onReset) {
			this.list = list;
			this.label = Component.literal(label);
			this.help = help;
			this.left = left;
			this.widget = widget;
			this.changed = changed;
			this.reset = new FlatButton(0, 0, RESET_WIDTH, ROW_H, Component.empty(), b -> onReset.run())
					.style(FlatButton.Style.ICON).icon("ico_reset", 12, 11);
			if (widget instanceof NimbusSlider slider) {
				slider.onRightClick(() -> this.startEdit(slider));
			}
		}

		private void startEdit(NimbusSlider slider) {
			Minecraft mc = Minecraft.getInstance();
			EditBox box = new EditBox(mc.font, this.widget.getWidth() - 2, ROW_H - 2, this.label);
			box.setMaxLength(10);
			box.setValue(slider.format(slider.current()));
			String pattern = slider.whole() ? "-?[0-9]*" : "-?[0-9]*\\.?[0-9]*";
			String[] lastGood = {box.getValue()};
			this.editValid = true;
			box.setResponder(text -> {
				if (!text.matches(pattern)) {
					// not a number: put back the last valid text
					box.setValue(lastGood[0]);
					return;
				}
				lastGood[0] = text;
				double typed;
				try {
					typed = Double.parseDouble(text);
				} catch (NumberFormatException e) {
					typed = Double.NaN;
				}
				this.editValid = slider.inRange(typed);
				box.setTextColor(this.editValid ? 0xFFE0E0E0 : ERROR_COLOR);
			});
			this.editBox = box;
			this.list.setFocused(this);
			this.setFocused(box);
			box.setFocused(true);
		}

		/** Save the typed number (if valid) and bring the slider back. */
		private void finishEdit(boolean commit) {
			EditBox box = this.editBox;
			if (box == null) return;
			this.editBox = null;
			if (commit && this.editValid && this.widget instanceof NimbusSlider slider) {
				try {
					slider.set(Double.parseDouble(box.getValue()));
				} catch (NumberFormatException ignored) {
				}
			}
			this.setFocused(null);
		}

		@Override
		public boolean keyPressed(KeyEvent event) {
			if (this.editBox != null) {
				if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
					this.finishEdit(true);
					return true;
				}
				if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
					this.finishEdit(false);
					return true;
				}
			}
			return super.keyPressed(event);
		}

		@Override
		public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
			if (this.editBox != null && !this.editBox.isMouseOver(event.x(), event.y())) {
				this.finishEdit(true);
			}
			return super.mouseClicked(event, doubleClick);
		}

		@Override
		public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float a) {
			if (this.editBox != null && !this.editBox.isFocused()) {
				// focus moved away (Tab, another row): done typing
				this.finishEdit(true);
			}
			// Live preview: only the dragged slider stays visible.
			boolean solid = NimbusSlider.dragged != null && NimbusSlider.dragged == this.widget;
			float fade = NimbusTheme.fade;
			int top = this.getY();
			NimbusTheme.fit(graphics, Minecraft.getInstance().font, this.label.getString(), this.getX(), top + 4, this.list.labelWidth - 6,
					NimbusTheme.TEXT, hovered, false);
			int x = this.getX() + this.list.labelWidth;
			if (this.left != null) {
				this.left.setRectangle(LEFT_WIDTH, ROW_H, x, top);
				this.left.extractRenderState(graphics, mouseX, mouseY, a);
			}
			if (this.list.leftColumn) {
				x += LEFT_WIDTH + 4;
			}
			int w = this.getX() + this.list.rowWidth - RESET_WIDTH - 4 - x;
			if (this.editBox != null) {
				// EditBox draws its border 1 px outside.
				this.editBox.setWidth(w - 2);
				this.editBox.setPosition(x + 1, top + 1);
				this.editBox.extractRenderState(graphics, mouseX, mouseY, a);
			} else {
				this.widget.setRectangle(w, ROW_H, x, top);
				if (solid) {
					NimbusTheme.fade = 1f;
					NimbusTheme.live = fade < 0.5f;
				}
				this.widget.extractRenderState(graphics, mouseX, mouseY, a);
				NimbusTheme.fade = fade;
				NimbusTheme.live = false;
			}
			this.reset.visible = this.changed.getAsBoolean();
			this.reset.setPosition(this.getX() + this.list.rowWidth - RESET_WIDTH, top);
			this.reset.extractRenderState(graphics, mouseX, mouseY, a);
			NimbusTheme.fade = fade;
		}

		private List<AbstractWidget> current() {
			List<AbstractWidget> all = new ArrayList<>(3);
			if (this.left != null) {
				all.add(this.left);
			}
			all.add(this.editBox != null ? this.editBox : this.widget);
			all.add(this.reset);
			return all;
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return this.current();
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return this.current();
		}
	}
}
