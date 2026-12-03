package com.nimbusmod.fabric.mixin;

import com.nimbusmod.client.NimbusClient;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** In-cloud fog: the same two spots NeoForge's fog events fire from. */
@Mixin(FogRenderer.class)
public class FogRendererMixin {
	@Inject(method = "computeFogColor", at = @At("RETURN"))
	private void nimbus$fogColor(Camera camera, float partialTicks, ClientLevel level, int renderDistance, float darkenWorldAmount,
			Vector4f dest, CallbackInfo ci) {
		float[] rgb = {dest.x, dest.y, dest.z};
		NimbusClient.applyFogColor(rgb);
		dest.set(rgb[0], rgb[1], rgb[2], dest.w);
	}

	@Inject(method = "setupFog", at = @At("RETURN"))
	private void nimbus$fog(CallbackInfoReturnable<FogData> cir) {
		NimbusClient.applyFog(cir.getReturnValue());
	}
}
