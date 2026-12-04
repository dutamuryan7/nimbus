package com.nimbusmod.client.mixin;

import com.nimbusmod.client.compat.NimbusIrisCompat;
import com.nimbusmod.client.config.NimbusConfig;
import com.nimbusmod.client.config.NimbusConfigFile;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Keep the cloud pass even when clouds are OFF (option or shaderpack), so Nimbus can still draw. */
@Mixin(LevelRenderer.class)
public class LevelRendererCloudsMixin {
	@ModifyVariable(method = "renderLevel", at = @At("STORE"), ordinal = 0)
	private CloudStatus nimbus$keepCloudPass(CloudStatus status) {
		if (status != CloudStatus.OFF) {
			return status;
		}
		NimbusConfig config = NimbusConfigFile.active();
		// Under a shaderpack only the Nimbus-style overlay draws without vanilla's cloud program.
		boolean nimbusDraws = !config.useVanillaClouds
				&& !(NimbusIrisCompat.isShaderPackInUse() && config.shaderMode != NimbusConfig.ShaderMode.NIMBUS);
		return nimbusDraws ? CloudStatus.FANCY : status;
	}
}
