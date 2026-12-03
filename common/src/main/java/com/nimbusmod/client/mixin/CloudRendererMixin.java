package com.nimbusmod.client.mixin;

import com.nimbusmod.client.render.NimbusClouds;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.renderer.CloudRenderer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Nimbus draws the clouds instead, unless vanilla clouds are chosen. */
@Mixin(CloudRenderer.class)
public class CloudRendererMixin {
	@Inject(method = "render", at = @At("HEAD"), cancellable = true)
	private void nimbus$render(int color, CloudStatus cloudStatus, float bottomY, int range, Vec3 cameraPosition, long gameTime,
			float partialTicks, CallbackInfo ci) {
		if (NimbusClouds.render(color, cloudStatus, cameraPosition, gameTime, partialTicks)) {
			ci.cancel();
		}
	}
}
