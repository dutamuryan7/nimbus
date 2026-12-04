package com.nimbusmod.fabric.mixin;

import com.nimbusmod.client.render.NimbusClouds;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** VulkanMod draws clouds with its own renderer instead of vanilla's CloudRenderer: let Nimbus draw there. */
@Pseudo
@Mixin(targets = "net.vulkanmod.render.sky.CloudRenderer", remap = false)
public class VulkanModCloudsMixin {
	@Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true, require = 0)
	private void nimbus$render(float cloudHeight, int color, double x, double y, double z, long gameTime, float partialTicks, CallbackInfo ci) {
		CloudStatus status = Minecraft.getInstance().options.cloudStatus().get();
		// LevelRendererCloudsMixin keeps the cloud pass when clouds are OFF in the options; Nimbus then draws fancy.
		if (NimbusClouds.render(color, status == CloudStatus.OFF ? CloudStatus.FANCY : status, new Vec3(x, y, z), gameTime, partialTicks)) {
			ci.cancel();
		}
	}
}
