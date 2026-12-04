package com.nimbusmod.fabric.mixin;

import com.nimbusmod.client.render.NimbusClouds;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Shaderpack overlay: right after the level is drawn (and Iris' final pass), before the hand. NeoForge's AfterLevel spot. */
@Mixin(GameRenderer.class)
public class GameRendererMixin {
	@Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel", shift = At.Shift.AFTER))
	private void nimbus$afterLevel(CallbackInfo ci) {
		NimbusClouds.renderOverlay();
	}
}
