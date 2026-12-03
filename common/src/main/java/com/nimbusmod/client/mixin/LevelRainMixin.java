package com.nimbusmod.client.mixin;

import com.nimbusmod.client.NimbusPreview;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Preview: fake rain, on the client level only. */
@Mixin(Level.class)
public class LevelRainMixin {
	@Inject(method = "getRainLevel", at = @At("HEAD"), cancellable = true)
	private void nimbus$previewRain(float a, CallbackInfoReturnable<Float> cir) {
		if (NimbusPreview.active && (Object) this instanceof ClientLevel) {
			cir.setReturnValue(NimbusPreview.rainLevel());
		}
	}
}
